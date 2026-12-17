"""
Milvus Standalone 向量库存储与混合检索封装（含离线内存混合检索降级）

@author xiaoqi
@date 2026-12-04
"""

from collections import Counter
from dataclasses import dataclass
import math
from typing import Any

from pymilvus import (
    AnnSearchRequest,
    AsyncMilvusClient,
    DataType,
    Function,
    FunctionType,
    RRFRanker,
)

from app.core.config import Settings
from app.core.logging import get_logger
from app.services.document_parser import ParsedChunk
from app.services.embeddings import tokenize_medical_text

# 向量存储模块日志记录器
logger = get_logger(__name__)


@dataclass(slots=True)
class RetrievedChunk:
    """
    检索召回的医学知识片段及融合得分

    @param chunk_id 切片全局唯一主键
    @param doc_id 所属知识库文档标识
    @param title 文档标题
    @param category 医学分类标签
    @param section 所属章节或页码标识
    @param content 切片正文文本
    @param score 混合检索 RRF 融合得分
    @author xiaoqi
    @date 2026-12-04
    """

    chunk_id: str
    doc_id: int
    title: str
    category: str
    section: str
    content: str
    score: float = 0.0


class MilvusStore:
    """
    基于现代异步客户端的知识库混合检索存储，支持无 Milvus 时平滑切换离线内存混合检索

    @author xiaoqi
    @date 2026-12-04
    """

    def __init__(self, settings: Settings) -> None:
        """
        构造向量存储服务实例

        @param settings 全局运行时配置
        @author xiaoqi
        @date 2026-12-04
        """
        self._settings = settings
        self._client: AsyncMilvusClient | None = None
        self._mode: str = "memory"
        self._memory_chunks: dict[str, tuple[ParsedChunk, list[float]]] = {}

    @property
    def backend_mode(self) -> str:
        """
        返回当前实际生效的检索引擎模式（milvus 或 memory）

        @return 检索引擎模式标识
        @author xiaoqi
        @date 2026-12-04
        """
        return self._mode

    def count_chunks(self) -> int:
        """
        返回内存缓存模式下的当前切片总数，便于启动预热与单测校验

        @return 内存中已缓存的知识切片数量
        @author xiaoqi
        @date 2026-12-04
        """
        return len(self._memory_chunks)

    async def initialize(self) -> None:
        """
        按配置连接 Milvus Standalone 并初始化集合，不可达时自动降级为离线内存混合检索

        @return None
        @author xiaoqi
        @date 2026-12-04
        """
        # 1、未启用远端 Milvus 时直接使用内存混合检索模式
        if not self._settings.use_milvus:
            self._mode = "memory"
            self._client = None
            logger.info("Milvus 存储以离线内存混合检索模式运行")
            return

        # 2、尝试连接远端 Milvus 向量库并初始化集合 Schema
        try:
            self._client = AsyncMilvusClient(
                uri=self._settings.milvus_uri,
                token=self._settings.milvus_token.strip(),
                timeout=self._settings.milvus_timeout_seconds,
            )
            await self.ensure_collection()
            self._mode = "milvus"
            logger.info(
                "Milvus 向量库连接与集合就绪: uri=%s collection=%s",
                self._settings.milvus_uri,
                self._settings.milvus_collection_name,
            )
        except Exception as exc:
            # 3、连接超时或异常时关闭句柄并自动降级为内存模式，保障服务高可用
            logger.warning(
                "连接或初始化 Milvus 失败（%s），自动降级为离线内存混合检索模式",
                exc,
            )
            if self._client is not None:
                try:
                    await self._client.close()
                except Exception:
                    pass
            self._client = None
            self._mode = "memory"

    async def ensure_collection(self) -> None:
        """
        按医学知识库规范 Schema 创建集合与稠密/BM25 稀疏索引

        @return None
        @author xiaoqi
        @date 2026-12-04
        """
        if self._client is None:
            return

        # 1、若集合已存在则跳过建表
        collection_name = self._settings.milvus_collection_name
        exists = await self._client.has_collection(collection_name=collection_name)
        if exists:
            return

        # 2、定义标量元数据、中文分析器文本与双向量字段 Schema
        schema = self._client.create_schema(auto_id=False, enable_dynamic_field=False)
        schema.add_field("id", DataType.VARCHAR, max_length=128, is_primary=True)
        schema.add_field("doc_id", DataType.INT64)
        schema.add_field("title", DataType.VARCHAR, max_length=256)
        schema.add_field("category", DataType.VARCHAR, max_length=64)
        schema.add_field("section", DataType.VARCHAR, max_length=128)
        schema.add_field("updated_at", DataType.VARCHAR, max_length=64)
        schema.add_field(
            "content",
            DataType.VARCHAR,
            max_length=4096,
            enable_analyzer=True,
            analyzer_params={"type": "chinese"},
        )
        schema.add_field("dense_vector", DataType.FLOAT_VECTOR, dim=self._settings.embedding_dim)
        schema.add_field("sparse_vector", DataType.SPARSE_FLOAT_VECTOR)

        # 3、绑定服务端内置 BM25 自动生成稀疏向量函数并配置索引
        bm25_fn = Function(
            name="content_bm25",
            function_type=FunctionType.BM25,
            input_field_names=["content"],
            output_field_names=["sparse_vector"],
        )
        schema.add_function(bm25_fn)

        index_params = self._client.prepare_index_params()
        index_params.add_index(
            field_name="dense_vector",
            index_type="AUTOINDEX",
            metric_type="COSINE",
        )
        index_params.add_index(
            field_name="sparse_vector",
            index_type="AUTOINDEX",
            metric_type="BM25",
        )

        # 4、创建并自动加载向量集合
        await self._client.create_collection(
            collection_name=collection_name,
            schema=schema,
            index_params=index_params,
        )

    async def upsert_chunks(self, chunks: list[ParsedChunk], vectors: list[list[float]]) -> int:
        """
        将医学切片文本及稠密向量写入知识库索引

        @param chunks 解析切分后的医学切片列表
        @param vectors 与切片一一对应的稠密向量列表
        @return 成功写入的切片条数
        @author xiaoqi
        @date 2026-12-04
        """
        if not chunks:
            return 0
        if len(chunks) != len(vectors):
            raise ValueError("切片数量与向量数量不一致，拒绝写入索引")

        if self._mode == "milvus" and self._client is not None:
            # 稀疏向量由 Milvus 内置 BM25 函数自动生成，写入行时不得显式传入
            rows = [
                {
                    "id": chunk.chunk_id,
                    "doc_id": chunk.doc_id,
                    "title": chunk.title,
                    "category": chunk.category,
                    "section": chunk.section,
                    "updated_at": chunk.updated_at,
                    "content": chunk.content,
                    "dense_vector": vector,
                }
                for chunk, vector in zip(chunks, vectors, strict=True)
            ]
            await self._client.upsert(
                collection_name=self._settings.milvus_collection_name,
                data=rows,
            )
            return len(rows)

        for chunk, vector in zip(chunks, vectors, strict=True):
            self._memory_chunks[chunk.chunk_id] = (chunk, list(vector))
        return len(chunks)

    async def delete_by_doc_id(self, doc_id: int) -> int:
        """
        按知识文档标识精准删除已有向量切片以支持重建索引

        @param doc_id 知识库文档唯一标识
        @return 实际清理的向量切片条数
        @author xiaoqi
        @date 2026-12-04
        """
        if self._mode == "milvus" and self._client is not None:
            collection_name = self._settings.milvus_collection_name
            filter_expr = f"doc_id == {int(doc_id)}"
            existing = await self._client.query(
                collection_name=collection_name,
                filter=filter_expr,
                output_fields=["id"],
                limit=2000,
            )
            existing_count = len(existing)
            if existing_count > 0:
                await self._client.delete(
                    collection_name=collection_name,
                    filter=filter_expr,
                )
            return existing_count

        target_ids = [
            cid for cid, (chunk, _) in self._memory_chunks.items() if chunk.doc_id == doc_id
        ]
        for cid in target_ids:
            self._memory_chunks.pop(cid, None)
        return len(target_ids)

    @staticmethod
    def _chunk_sort_key(chunk_id: str) -> tuple[int, str]:
        """
        按切片标识末尾序号生成自然排序键，确保同文档补全切片维持原文章节顺序

        @param chunk_id 切片全局唯一标识
        @return 由切片序号与原标识组成的排序元组
        @author xiaoqi
        @date 2026-12-17
        """
        _, sep, tail = chunk_id.rpartition("_")
        if sep and tail.isdigit():
            return (int(tail), chunk_id)
        return (10**9, chunk_id)

    async def get_chunks_by_doc_id(self, doc_id: int, limit: int = 8) -> list[RetrievedChunk]:
        """
        按知识文档标识查询同源切片并按自然顺序返回，用于补齐主文档遗漏章节

        @param doc_id 知识库文档唯一标识
        @param limit 最大返回切片数量
        @return 按原文顺序排列的同源知识切片列表
        @author xiaoqi
        @date 2026-12-17
        """
        if doc_id <= 0 or limit <= 0:
            return []

        # 1、远端向量库模式下查询同文档切片，多取部分后按自然序号排序截断
        if self._mode == "milvus" and self._client is not None:
            try:
                rows = await self._client.query(
                    collection_name=self._settings.milvus_collection_name,
                    filter=f"doc_id == {int(doc_id)}",
                    output_fields=["id", "doc_id", "title", "category", "section", "content"],
                    limit=max(limit, 16),
                )
                chunks = [
                    RetrievedChunk(
                        chunk_id=str(row.get("id") or ""),
                        doc_id=int(row.get("doc_id", doc_id)),
                        title=str(row.get("title") or ""),
                        category=str(row.get("category") or ""),
                        section=str(row.get("section") or ""),
                        content=str(row.get("content") or ""),
                        score=0.0,
                    )
                    for row in rows
                    if isinstance(row, dict)
                ]
                chunks.sort(key=lambda item: self._chunk_sort_key(item.chunk_id))
                return chunks[:limit]
            except Exception as exc:
                logger.warning("按文档标识补全同源切片失败，跳过补全: doc_id=%s err=%s", doc_id, exc)
                return []

        # 2、离线内存模式下过滤并按自然序号返回同文档切片
        matched = [
            RetrievedChunk(
                chunk_id=chunk.chunk_id,
                doc_id=chunk.doc_id,
                title=chunk.title,
                category=chunk.category,
                section=chunk.section,
                content=chunk.content,
                score=0.0,
            )
            for chunk, _ in self._memory_chunks.values()
            if chunk.doc_id == doc_id
        ]
        matched.sort(key=lambda item: self._chunk_sort_key(item.chunk_id))
        return matched[:limit]

    async def hybrid_search(
        self,
        query_text: str,
        query_vector: list[float],
        top_k: int = 5,
    ) -> list[RetrievedChunk]:
        """
        执行稠密向量 + BM25 稀疏关键词 RRF 混合检索并返回压缩后的高相关片段

        @param query_text 改写后的中文医学检索查询文本
        @param query_vector 查询文本对应的稠密向量
        @param top_k 压缩召回的最大片段数量
        @return 按 RRF 融合得分降序排列的知识片段列表
        @author xiaoqi
        @date 2026-12-04
        """
        effective_top_k = max(1, min(top_k, 10))
        if self._mode == "milvus" and self._client is not None:
            try:
                return await self._milvus_hybrid_search(query_text, query_vector, effective_top_k)
            except Exception as exc:
                logger.warning("Milvus 混合检索失败，回退内存检索结果: %s", exc)
        return self._memory_hybrid_search(query_text, query_vector, effective_top_k)

    async def _milvus_hybrid_search(
        self,
        query_text: str,
        query_vector: list[float],
        top_k: int,
    ) -> list[RetrievedChunk]:
        """
        执行 Milvus 原生稠密向量 + BM25 + RRF 混合检索

        @param query_text 检索查询文本
        @param query_vector 查询稠密向量
        @param top_k 返回条数上限
        @return 召回的知识片段列表
        @author xiaoqi
        @date 2026-12-04
        """
        assert self._client is not None
        # 1、构建语义稠密与 BM25 稀疏两路召回请求（放大候选集供 RRF 重排）
        candidate_limit = max(top_k * 3, 12)
        dense_req = AnnSearchRequest(
            data=[query_vector],
            anns_field="dense_vector",
            param={"metric_type": "COSINE"},
            limit=candidate_limit,
        )
        sparse_req = AnnSearchRequest(
            data=[query_text],
            anns_field="sparse_vector",
            param={"metric_type": "BM25"},
            limit=candidate_limit,
        )

        # 2、调用服务端 RRF 倒数排名融合并映射为结构化片段
        raw_results = await self._client.hybrid_search(
            collection_name=self._settings.milvus_collection_name,
            reqs=[dense_req, sparse_req],
            ranker=RRFRanker(k=60),
            limit=top_k,
            output_fields=["id", "doc_id", "title", "category", "section", "content"],
        )

        hits = raw_results[0] if raw_results else []
        results: list[RetrievedChunk] = []
        for hit in hits:
            entity: dict[str, Any] = hit.get("entity", {}) if isinstance(hit, dict) else {}
            chunk_id = str(entity.get("id") or hit.get("id", ""))
            results.append(
                RetrievedChunk(
                    chunk_id=chunk_id,
                    doc_id=int(entity.get("doc_id", 0)),
                    title=str(entity.get("title", "")),
                    category=str(entity.get("category", "")),
                    section=str(entity.get("section", "")),
                    content=str(entity.get("content", "")),
                    score=float(hit.get("distance", 0.0)),
                )
            )
        return results

    def _memory_hybrid_search(
        self,
        query_text: str,
        query_vector: list[float],
        top_k: int,
    ) -> list[RetrievedChunk]:
        """
        在本地内存模式下执行余弦相似度 + BM25 + RRF 融合排序，保证离线与单测结果可靠

        @param query_text 检索查询文本
        @param query_vector 查询稠密向量
        @param top_k 返回条数上限
        @return 按融合得分降序排列的知识片段列表
        @author xiaoqi
        @date 2026-12-04
        """
        if not self._memory_chunks:
            return []

        # 1、分别计算全量切片的稠密余弦得分与 BM25 词频逆文档频率得分
        items = list(self._memory_chunks.values())
        dense_scores: dict[str, float] = {}
        for chunk, vec in items:
            dense_scores[chunk.chunk_id] = self._cosine_similarity(query_vector, vec)

        bm25_scores = self._compute_bm25_scores(query_text, [chunk for chunk, _ in items])

        # 2、各自按得分降序生成排名并执行 RRF 融合（k=60）
        dense_ranked = sorted(
            (chunk.chunk_id for chunk, _ in items),
            key=lambda cid: dense_scores[cid],
            reverse=True,
        )
        bm25_ranked = sorted(
            (chunk.chunk_id for chunk, _ in items),
            key=lambda cid: bm25_scores[cid],
            reverse=True,
        )

        rrf_k = 60
        fused_scores: dict[str, float] = {chunk.chunk_id: 0.0 for chunk, _ in items}
        for rank, cid in enumerate(dense_ranked, start=1):
            fused_scores[cid] += 1.0 / (rrf_k + rank)
        for rank, cid in enumerate(bm25_ranked, start=1):
            if bm25_scores[cid] > 0.0:
                fused_scores[cid] += 1.0 / (rrf_k + rank)

        # 3、截取 Top K 片段并构造结构化返回对象
        ordered = sorted(
            items,
            key=lambda pair: fused_scores[pair[0].chunk_id],
            reverse=True,
        )[:top_k]

        return [
            RetrievedChunk(
                chunk_id=chunk.chunk_id,
                doc_id=chunk.doc_id,
                title=chunk.title,
                category=chunk.category,
                section=chunk.section,
                content=chunk.content,
                score=round(fused_scores[chunk.chunk_id], 6),
            )
            for chunk, _ in ordered
        ]

    @staticmethod
    def _cosine_similarity(vec_a: list[float], vec_b: list[float]) -> float:
        """
        计算两个同维稠密向量的余弦相似度

        @param vec_a 向量 A
        @param vec_b 向量 B
        @return 余弦相似度浮点值
        @author xiaoqi
        @date 2026-12-04
        """
        if not vec_a or len(vec_a) != len(vec_b):
            return 0.0
        dot = sum(a * b for a, b in zip(vec_a, vec_b))
        norm_a = math.sqrt(sum(a * a for a in vec_a))
        norm_b = math.sqrt(sum(b * b for b in vec_b))
        if norm_a <= 1e-12 or norm_b <= 1e-12:
            return 0.0
        return dot / (norm_a * norm_b)

    @staticmethod
    def _compute_bm25_scores(query_text: str, chunks: list[ParsedChunk]) -> dict[str, float]:
        """
        在内存语料上计算中文医学词元的 BM25 相关性得分

        @param query_text 检索查询文本
        @param chunks 候选知识切片列表
        @return 切片标识到 BM25 得分的映射字典
        @author xiaoqi
        @date 2026-12-04
        """
        query_tokens = tokenize_medical_text(query_text)
        if not query_tokens or not chunks:
            return {chunk.chunk_id: 0.0 for chunk in chunks}

        # 1、统计每篇切片词频与语料库文档频率
        doc_tokens_map: dict[str, Counter[str]] = {}
        doc_lengths: dict[str, int] = {}
        df: Counter[str] = Counter()

        for chunk in chunks:
            full_text = f"{chunk.title} {chunk.category} {chunk.section} {chunk.content}"
            tokens = tokenize_medical_text(full_text)
            counts = Counter(tokens)
            doc_tokens_map[chunk.chunk_id] = counts
            doc_lengths[chunk.chunk_id] = max(1, len(tokens))
            for tok in counts.keys():
                df[tok] += 1

        # 2、按标准 Okapi BM25 公式累计查询词元相关性得分
        n_docs = len(chunks)
        avg_dl = sum(doc_lengths.values()) / max(1, n_docs)
        k1 = 1.5
        b = 0.75
        unique_query_tokens = set(query_tokens)

        scores: dict[str, float] = {}
        for chunk in chunks:
            cid = chunk.chunk_id
            counts = doc_tokens_map[cid]
            dl = doc_lengths[cid]
            score = 0.0
            for term in unique_query_tokens:
                tf = counts.get(term, 0)
                if tf == 0:
                    continue
                term_df = df.get(term, 0)
                idf = math.log(1.0 + (n_docs - term_df + 0.5) / (term_df + 0.5))
                denom = tf + k1 * (1.0 - b + b * (dl / avg_dl))
                score += idf * ((tf * (k1 + 1.0)) / max(denom, 1e-9))
            scores[cid] = score
        return scores

    async def close(self) -> None:
        """
        释放 Milvus 客户端连接与本地缓存

        @return None
        @author xiaoqi
        @date 2026-12-04
        """
        if self._client is not None:
            try:
                await self._client.close()
            except Exception:
                pass
            self._client = None
        self._memory_chunks.clear()
