"""
问诊检索链路结构化追踪工具

@author xiaoqi
@date 2026-12-17
"""

import json
from typing import Any

from app.core.logging import get_logger, mask_sensitive_text
from app.graph.state import ConsultGraphState

# 检索追踪模块日志记录器
logger = get_logger(__name__)


def _brief_chunk(chunk: dict[str, Any], rank: int | None = None) -> dict[str, Any]:
    """
    提取检索片段用于监控追踪的脱敏摘要（不包含正文与患者信息）

    @param chunk 检索片段字典
    @param rank 候选排名（可空）
    @return 精简追踪信息字典
    @author xiaoqi
    @date 2026-12-17
    """
    return {
        "rank": rank,
        "chunkId": str(chunk.get("chunk_id") or ""),
        "docId": int(chunk.get("doc_id") or 0),
        "title": str(chunk.get("title") or ""),
        "category": str(chunk.get("category") or ""),
        "section": str(chunk.get("section") or ""),
        "score": round(float(chunk.get("score") or 0.0), 6),
    }


def build_rag_trace(state: ConsultGraphState | dict[str, Any]) -> dict[str, Any]:
    """
    组装一次问诊的检索与引用追踪摘要，供日志监控与离线评测复用

    @param state 问诊图终态或中间状态字典
    @return 可 JSON 序列化的追踪摘要
    @author xiaoqi
    @date 2026-12-17
    """
    candidates = [
        item for item in (state.get("retrieval_candidates") or []) if isinstance(item, dict)
    ]
    rank_by_chunk = {
        str(item.get("chunk_id") or ""): item.get("rank") for item in candidates
    }
    kept = [item for item in (state.get("retrieved_chunks") or []) if isinstance(item, dict)]
    summary_card = state.get("summary_card") if isinstance(state.get("summary_card"), dict) else {}
    references = [
        {
            "sourceType": item.get("source_type") or item.get("sourceType") or "",
            "sourceId": item.get("source_id") or item.get("sourceId"),
            "title": str(item.get("title") or ""),
        }
        for item in (summary_card.get("references") or [])
        if isinstance(item, dict)
    ]
    return {
        "replyType": str(state.get("reply_type") or ""),
        "evidenceSufficient": bool(state.get("evidence_sufficient", False)),
        "isUrgent": bool(state.get("is_urgent", False)),
        "urgentReason": str(state.get("urgent_reason") or ""),
        "rewrittenQuery": mask_sensitive_text(str(state.get("rewritten_query") or ""), max_len=24),
        "retrievalAttempts": int(state.get("retrieval_attempts") or 0),
        "cragAction": str(state.get("crag_action") or ""),
        "cragSubQueriesCount": len(state.get("crag_sub_queries") or []),
        "cragThought": mask_sensitive_text(str(state.get("crag_thought") or ""), max_len=48),
        "toolCalls": list(state.get("tool_trace") or []),
        "candidates": [
            _brief_chunk(item, item.get("rank") if isinstance(item.get("rank"), int) else rank)
            for rank, item in enumerate(candidates, start=1)
        ],
        "kept": [
            _brief_chunk(item, rank_by_chunk.get(str(item.get("chunk_id") or "")))
            for item in kept
        ],
        "references": references,
        "provider": str(state.get("provider") or ""),
        "degraded": bool(state.get("degraded", False)),
        "errorDegraded": bool(state.get("error_degraded", False)),
    }


def log_rag_trace(state: ConsultGraphState | dict[str, Any]) -> None:
    """
    以单行结构化日志输出检索追踪摘要，便于后续采集检索指标

    @param state 问诊图终态字典
    @return None
    @author xiaoqi
    @date 2026-12-17
    """
    if not state:
        return
    trace = build_rag_trace(state)
    logger.info("RAG_TRACE %s", json.dumps(trace, ensure_ascii=False))
