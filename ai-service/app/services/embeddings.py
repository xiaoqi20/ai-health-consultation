"""
文本向量化 Embedding 客户端服务，支持 OpenAI 兼容模型与离线确定性降级

@author xiaoqi
@date 2026-12-04
"""

import hashlib
import math
import re
import struct

from langchain_openai import OpenAIEmbeddings

from app.core.config import Settings
from app.core.logging import get_logger

# Embedding 服务模块日志记录器
logger = get_logger(__name__)

# 中英文及数字医学词元切分正则
_TOKEN_RE = re.compile(r"[a-zA-Z0-9_.-]+|[\u4e00-\u9fff]+")


def tokenize_medical_text(text: str) -> list[str]:
    """
    切分中文字符单字/双字组与英文数字词元，兼顾向量哈希与 BM25 关键词检索

    @param text 原始中文或中英混排文本
    @return 词元列表
    @author xiaoqi
    @date 2026-12-04
    """
    if not text:
        return []
    tokens: list[str] = []
    for segment in _TOKEN_RE.findall(text.lower()):
        if re.fullmatch(r"[\u4e00-\u9fff]+", segment):
            chars = list(segment)
            tokens.extend(chars)
            if len(chars) >= 2:
                tokens.extend("".join(chars[i : i + 2]) for i in range(len(chars) - 1))
        else:
            tokens.append(segment)
    return tokens


class EmbeddingService:
    """
    文本向量编码服务，自动在外部 Embedding 模型与离线哈希向量之间切换

    @author xiaoqi
    @date 2026-12-04
    """

    def __init__(self, settings: Settings) -> None:
        """
        构造文本向量编码服务实例

        @param settings 全局运行时配置
        @author xiaoqi
        @date 2026-12-04
        """
        self._settings = settings
        self._client: OpenAIEmbeddings | None = None
        self._use_mock = True

    @property
    def is_mock(self) -> bool:
        """
        当前是否运行在离线确定性向量模式

        @return 离线确定性模式返回 True，远程模式返回 False
        @author xiaoqi
        @date 2026-12-04
        """
        return self._use_mock

    @property
    def dimension(self) -> int:
        """
        返回配置的稠密向量维度

        @return 稠密向量维度整数
        @author xiaoqi
        @date 2026-12-04
        """
        return self._settings.embedding_dim

    async def initialize(self) -> None:
        """
        根据配置初始化远程 Embedding 客户端，未配置凭证时保持离线确定性模式

        @return None
        @author xiaoqi
        @date 2026-12-04
        """
        # 1、校验是否存在可用的外部 Embedding 访问凭证
        if self._settings.has_embedding_credentials:
            # 百炼兼容接口要求纯文本入参，且单次最多 10 条文本
            self._client = OpenAIEmbeddings(
                model=self._settings.embedding_model,
                api_key=self._settings.embedding_api_key,
                base_url=self._settings.embedding_base_url,
                timeout=self._settings.llm_timeout_seconds,
                chunk_size=10,
                check_embedding_ctx_length=False,
            )
            self._use_mock = False
            logger.info(
                "Embedding 客户端初始化完成: model=%s dim=%d",
                self._settings.embedding_model,
                self._settings.embedding_dim,
            )
        else:
            # 2、无凭证或 mock 模式下切换为本地确定性向量编码器
            self._client = None
            self._use_mock = True
            logger.info(
                "Embedding 服务启用离线确定性向量模式: dim=%d",
                self._settings.embedding_dim,
            )

    async def embed_documents(self, texts: list[str]) -> list[list[float]]:
        """
        批量将知识库切片文本编码为稠密向量

        @param texts 待编码的知识库文本切片列表
        @return 等长稠密向量二维列表
        @author xiaoqi
        @date 2026-12-04
        """
        if not texts:
            return []
        if not self._use_mock and self._client is not None:
            try:
                vectors = await self._client.aembed_documents(texts)
                if vectors and len(vectors[0]) == self._settings.embedding_dim:
                    return vectors
                logger.warning(
                    "远程 Embedding 维度(%s)与配置(%d)不一致，回退离线确定性向量",
                    len(vectors[0]) if vectors else 0,
                    self._settings.embedding_dim,
                )
            except Exception as exc:
                logger.warning("调用远程 Embedding 批量编码失败，回退离线模式: %s", exc)
        return [self._encode_local_deterministic(item) for item in texts]

    async def embed_query(self, text: str) -> list[float]:
        """
        将检索查询文本编码为稠密向量

        @param text 检索查询文本
        @return 单位归一化稠密向量
        @author xiaoqi
        @date 2026-12-04
        """
        if not self._use_mock and self._client is not None:
            try:
                vector = await self._client.aembed_query(text)
                if len(vector) == self._settings.embedding_dim:
                    return vector
                logger.warning(
                    "远程查询向量维度(%d)与配置(%d)不一致，回退离线确定性向量",
                    len(vector),
                    self._settings.embedding_dim,
                )
            except Exception as exc:
                logger.warning("调用远程 Embedding 查询编码失败，回退离线模式: %s", exc)
        return self._encode_local_deterministic(text)

    async def close(self) -> None:
        """
        释放 Embedding 客户端引用

        @return None
        @author xiaoqi
        @date 2026-12-04
        """
        self._client = None

    def _encode_local_deterministic(self, text: str) -> list[float]:
        """
        基于中文词元与带符号哈希生成 L2 单位归一化向量，确保离线余弦检索稳定可用

        @param text 待编码原始文本
        @return L2 单位归一化浮点向量
        @author xiaoqi
        @date 2026-12-04
        """
        # 1、提取中文单/双字及英文词元
        dim = self._settings.embedding_dim
        vec = [0.0] * dim
        tokens = tokenize_medical_text(text)
        if not tokens:
            vec[0] = 1.0
            return vec

        # 2、通过带符号哈希投影累加特征权重（多字词元赋予更高权重）
        for token in tokens:
            digest = hashlib.blake2b(token.encode("utf-8"), digest_size=8).digest()
            raw_int = struct.unpack("<Q", digest)[0]
            bucket = raw_int % dim
            sign = 1.0 if ((raw_int >> 63) & 1) == 0 else -1.0
            weight = 1.5 if len(token) >= 2 else 1.0
            vec[bucket] += sign * weight

        # 3、执行 L2 单位归一化以适配 COSINE 相似度度量
        norm = math.sqrt(sum(v * v for v in vec))
        if norm <= 1e-12:
            vec[0] = 1.0
            return vec
        return [v / norm for v in vec]
