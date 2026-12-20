"""
Milvus 混合检索节点，召回医学科普与指南高相关片段

@author xiaoqi
@date 2026-12-04
"""

import asyncio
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


def _resolve_queries(state: ConsultGraphState) -> list[str]:
    """
    解析本次检索要执行的查询列表（二轮优先使用反思节点产出的多子查询）

    @param state 当前问诊图状态字典
    @return 去重清洗后的待检查询列表（最多 2 条）
    @author xiaoqi
    @date 2026-12-20
    """
    if int(state.get("retrieval_attempts") or 0) >= 1:
        raw_sub = list(state.get("crag_sub_queries") or [])
        cleaned: list[str] = []
        seen: set[str] = set()
        for item in raw_sub:
            text = str(item or "").strip()
            key = text.lower()
            if text and key not in seen:
                seen.add(key)
                cleaned.append(text)
            if len(cleaned) >= 2:
                break
        if cleaned:
            return cleaned

    single = str(state.get("rewritten_query") or state.get("question") or "").strip()
    return [single] if single else []


def _fuse_hits_rrf(result_lists: list[list[Any]], top_k: int, rrf_k: int = 60) -> list[dict[str, Any]]:
    """
    对多子查询并行召回结果执行轻量 RRF 倒排秩融合去重

    @param result_lists 各子查询返回的检索结果列表
    @param top_k 融合后返回的结果数量上限
    @param rrf_k RRF 平滑常数
    @return 按融合得分降序排列的去重片段字典列表
    @author xiaoqi
    @date 2026-12-20
    """
    fused_scores: dict[str, float] = {}
    items_by_id: dict[str, dict[str, Any]] = {}
    fallback_idx = 0

    for hits in result_lists:
        for rank, hit in enumerate(hits, start=1):
            payload = asdict(hit)
            cid = str(payload.get("chunk_id") or "")
            if not cid:
                fallback_idx += 1
                cid = f"__anon_{fallback_idx}"
            if cid not in items_by_id:
                items_by_id[cid] = payload
            fused_scores[cid] = fused_scores.get(cid, 0.0) + (1.0 / (rrf_k + rank))

    ordered_ids = sorted(fused_scores.keys(), key=lambda cid: fused_scores[cid], reverse=True)
    fused: list[dict[str, Any]] = []
    for cid in ordered_ids[:top_k]:
        item = dict(items_by_id[cid])
        item["rrf_score"] = round(fused_scores[cid], 6)
        fused.append(item)
    return fused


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
        next_attempt = int(state.get("retrieval_attempts") or 0) + 1
        if embedding_service is None or milvus_store is None:
            return {
                "retrieved_chunks": [],
                "retrieval_candidates": [],
                "error_degraded": False,
                "retrieval_attempts": next_attempt,
            }

        # 1、确定本次待检索查询列表（首轮单查询，二轮可并行执行最多 2 条子查询）与召回条数
        queries = _resolve_queries(state)
        if not queries:
            return {
                "retrieved_chunks": [],
                "retrieval_candidates": [],
                "error_degraded": False,
                "retrieval_attempts": next_attempt,
            }

        top_k = settings.rag_top_k if settings is not None else 10
        emit_stage(state, "retrieving")
        try:
            # 2、单查询保持原链路零额外开销；多子查询并行召回后按 RRF 融合去重
            if len(queries) == 1:
                query_text = queries[0]
                query_vector = await embedding_service.embed_query(query_text)
                hits = await milvus_store.hybrid_search(
                    query_text=query_text,
                    query_vector=query_vector,
                    top_k=top_k,
                )
                merged_chunks = [asdict(hit) for hit in hits]
            else:
                per_query_k = max(4, (top_k + len(queries) - 1) // len(queries))

                async def _search_one(text: str) -> list[Any]:
                    vec = await embedding_service.embed_query(text)
                    return await milvus_store.hybrid_search(
                        query_text=text,
                        query_vector=vec,
                        top_k=per_query_k,
                    )

                outcomes = await asyncio.gather(
                    *(_search_one(q) for q in queries),
                    return_exceptions=True,
                )
                succeeded: list[list[Any]] = []
                errors: list[BaseException] = []
                for outcome in outcomes:
                    if isinstance(outcome, BaseException):
                        errors.append(outcome)
                    else:
                        succeeded.append(outcome)
                if not succeeded:
                    raise errors[0]
                if errors:
                    logger.warning("多子查询并行检索部分失败，沿用成功分支融合: %s", errors[0])
                merged_chunks = _fuse_hits_rrf(succeeded, top_k=top_k)

            candidates = [
                {**chunk, "rank": rank}
                for rank, chunk in enumerate(merged_chunks, start=1)
            ]
            return {
                "retrieved_chunks": merged_chunks,
                "retrieval_candidates": candidates,
                "error_degraded": False,
                "retrieval_attempts": next_attempt,
            }
        except Exception as exc:
            # 3、检索异常时标记降级交由下游保守提示兜底
            logger.warning("混合检索节点执行异常，触发降级安全兜底: %s", exc)
            return {
                "retrieved_chunks": [],
                "retrieval_candidates": [],
                "error_degraded": True,
                "retrieval_attempts": next_attempt,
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
