"""
轻量语义重排 Reranker 客户端封装（复用 httpx 支持 dashscope / openai_compatible，异常自动回退）

@author xiaoqi
@date 2026-12-20
"""

from dataclasses import dataclass
from typing import Any

import httpx

from app.core.config import Settings
from app.core.logging import get_logger

# 重排服务模块日志记录器
logger = get_logger(__name__)


@dataclass(slots=True)
class RerankResult:
    """
    单条候选片段的重排得分结果

    @param index 候选片段在原始输入列表中的下标
    @param score 语义重排相关性得分（0.0 ~ 1.0）
    @author xiaoqi
    @date 2026-12-20
    """

    index: int
    score: float


class RerankerService:
    """
    基于 httpx 的轻量跨编码器重排服务，支持阿里云百炼 DashScope 与 OpenAI 兼容重排端点

    @author xiaoqi
    @date 2026-12-20
    """

    def __init__(self, settings: Settings) -> None:
        """
        构造语义重排服务实例

        @param settings 全局运行时配置
        @author xiaoqi
        @date 2026-12-20
        """
        self._settings = settings
        self._client: httpx.AsyncClient | None = None
        self._provider = settings.rerank_provider.strip().lower()

    @property
    def is_ready(self) -> bool:
        """
        当前是否已初始化可用的远端重排客户端

        @return 客户端就绪且具备凭证时返回 True，否则返回 False
        @author xiaoqi
        @date 2026-12-20
        """
        return self._client is not None

    async def initialize(self) -> None:
        """
        按配置初始化异步 HTTP 客户端，未配置凭证或显式关闭时保持禁用状态

        @return None
        @author xiaoqi
        @date 2026-12-20
        """
        if not self._settings.has_rerank_credentials:
            self._client = None
            logger.info("Reranker 服务未启用（provider=%s）", self._provider or "none")
            return

        self._client = httpx.AsyncClient(
            timeout=self._settings.rerank_timeout_seconds,
            headers={
                "Authorization": f"Bearer {self._settings.rerank_api_key.strip()}",
                "Content-Type": "application/json",
            },
        )
        logger.info(
            "Reranker 客户端初始化完成: provider=%s model=%s",
            self._provider,
            self._settings.rerank_model,
        )

    async def close(self) -> None:
        """
        优雅释放底层异步 HTTP 连接池

        @return None
        @author xiaoqi
        @date 2026-12-20
        """
        if self._client is not None:
            await self._client.aclose()
            self._client = None

    async def rerank(
        self,
        query: str,
        documents: list[str],
        top_n: int | None = None,
    ) -> list[RerankResult] | None:
        """
        调用远端重排模型对候选医学片段重新打分并按相关性降序返回

        @param query 检索查询文本
        @param documents 待重排的候选文档文本列表
        @param top_n 返回的最大结果条数（默认全部）
        @return 按得分降序排列的重排结果列表；未启用或调用失败时返回 None 以触发回退
        @author xiaoqi
        @date 2026-12-20
        """
        if self._client is None or not query.strip() or not documents:
            return None

        limit = len(documents) if top_n is None else max(1, min(top_n, len(documents)))
        url = self._settings.rerank_base_url.strip()

        # 1、按提供方协议构造请求体
        if self._provider == "dashscope":
            payload: dict[str, Any] = {
                "model": self._settings.rerank_model,
                "input": {
                    "query": query,
                    "documents": documents,
                },
                "parameters": {
                    "top_n": limit,
                    "return_documents": False,
                },
            }
        else:
            payload = {
                "model": self._settings.rerank_model,
                "query": query,
                "documents": documents,
                "top_n": limit,
            }

        try:
            # 2、发起异步 HTTP 重排请求并解析结果列表
            resp = await self._client.post(url, json=payload)
            resp.raise_for_status()
            data = resp.json()
            raw_results = (
                (data.get("output") or {}).get("results")
                if self._provider == "dashscope"
                else data.get("results")
            )
            if not isinstance(raw_results, list):
                logger.warning("Reranker 响应缺少有效 results 列表，回退字面评分")
                return None

            parsed: list[RerankResult] = []
            for item in raw_results:
                if not isinstance(item, dict):
                    continue
                idx = item.get("index")
                raw_score = item.get("relevance_score", item.get("score"))
                if not isinstance(idx, int) or isinstance(idx, bool):
                    continue
                if idx < 0 or idx >= len(documents):
                    continue
                try:
                    score = float(raw_score)
                except (TypeError, ValueError):
                    continue
                parsed.append(RerankResult(index=idx, score=score))

            parsed.sort(key=lambda entry: entry.score, reverse=True)
            return parsed[:limit]
        except Exception as exc:
            # 3、任何网络抖动、超时或协议异常均安全降级为字面评估，绝不阻断问诊
            logger.warning("Reranker 调用失败，自动回退字面重叠评估: %s", exc)
            return None
