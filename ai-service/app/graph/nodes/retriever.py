"""
Milvus 混合检索节点，召回医学科普与指南高相关片段

@author xiaoqi
@date 2026-12-04
"""

from collections.abc import Awaitable, Callable
from dataclasses import asdict
from typing import Any

from app.core.config import Settings
from app.core.logging import get_logger
from app.graph.state import ConsultGraphState
from app.graph.streaming import emit_stage
from app.services.embeddings import EmbeddingService
from app.services.milvus_store import MilvusStore

# 检索节点模块日志记录器
logger = get_logger(__name__)


def make_retriever_node(
    embedding_service: EmbeddingService | None = None,
    milvus_store: MilvusStore | None = None,
    settings: Settings | None = None,
) -> Callable[[ConsultGraphState], Awaitable[dict[str, Any]]]:
    """
    构造绑定向量编码与存储服务的混合检索节点函数

    @param embedding_service 文本向量化服务实例
    @param milvus_store 向量存储与混合检索服务实例
    @param settings 全局运行时配置实例
    @return 异步状态图检索节点函数
    @author xiaoqi
    @date 2026-12-04
    """

    async def _node(state: ConsultGraphState) -> dict[str, Any]:
        """
        执行混合检索节点逻辑，将召回片段序列化为纯 JSON 状态列表

        @param state 当前问诊图状态字典
        @return 包含召回片段列表与降级标记的状态增量字典
        @author xiaoqi
        @date 2026-12-04
        """
        if embedding_service is None or milvus_store is None:
            return {"retrieved_chunks": [], "retrieval_candidates": [], "error_degraded": False}

        # 1、确定检索查询文本与压缩召回条数
        query_text = str(state.get("rewritten_query") or state.get("question") or "").strip()
        if not query_text:
            return {"retrieved_chunks": [], "retrieval_candidates": [], "error_degraded": False}

        top_k = settings.rag_top_k if settings is not None else 10
        emit_stage(state, "retrieving")
        try:
            # 2、生成查询向量并执行稠密 + BM25 混合检索
            query_vector = await embedding_service.embed_query(query_text)
            hits = await milvus_store.hybrid_search(
                query_text=query_text,
                query_vector=query_vector,
                top_k=top_k,
            )
            candidates = [
                {**asdict(hit), "rank": rank}
                for rank, hit in enumerate(hits, start=1)
            ]
            return {
                "retrieved_chunks": [asdict(hit) for hit in hits],
                "retrieval_candidates": candidates,
                "error_degraded": False,
            }
        except Exception as exc:
            # 3、检索异常时标记降级交由下游保守提示兜底
            logger.warning("混合检索节点执行异常，触发降级安全兜底: %s", exc)
            return {
                "retrieved_chunks": [],
                "retrieval_candidates": [],
                "error_degraded": True,
            }

    return _node


async def retriever_node(state: ConsultGraphState) -> dict[str, Any]:
    """
    默认无参检索节点，供独立单元测试或静态编译骨架调用

    @param state 当前问诊图状态字典
    @return 包含召回片段列表与降级标记的状态增量字典
    @author xiaoqi
    @date 2026-12-04
    """
    return await make_retriever_node()(state)
