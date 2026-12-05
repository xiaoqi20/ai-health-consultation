"""
检索片段相关性评估与证据充足性判定节点

@author xiaoqi
@date 2026-12-04
"""

import re
from typing import Any

from app.graph.state import ConsultGraphState
from app.services.embeddings import tokenize_medical_text

# 常见口语高频虚词集合，评估实质医学相关性时予以剔除避免误匹配
_STOP_CHUNKS = {
    "请问", "怎么", "什么", "哪些", "如何", "可以", "能否", "应该", "需要",
    "平时", "最近", "一般", "一下", "有点", "比较", "或者", "以及", "注意",
    "是否", "有没有", "怎么回事", "为什么", "吃什么", "怎么办", "问题",
}

# 连续中文词段匹配正则（至少两字）
_CHINESE_RUN_RE = re.compile(r"[\u4e00-\u9fff]{2,}")

# 英文或数字医学标识符匹配正则
_ASCII_TOKEN_RE = re.compile(r"[a-zA-Z0-9_.-]{2,}")


def _extract_salient_terms(text: str) -> set[str]:
    """
    提取剔除常见口语停用词后的医学实质检索词元集合

    @param text 待分析文本
    @return 实质医学词元集合
    @author xiaoqi
    @date 2026-12-04
    """
    if not text:
        return set()
    cleaned = text.strip()
    for stop in _STOP_CHUNKS:
        cleaned = cleaned.replace(stop, " ")

    terms: set[str] = set()
    for seg in _CHINESE_RUN_RE.findall(cleaned):
        if len(seg) >= 2:
            for i in range(len(seg) - 1):
                bigram = seg[i : i + 2]
                if bigram not in _STOP_CHUNKS:
                    terms.add(bigram)
    for tok in _ASCII_TOKEN_RE.findall(cleaned.lower()):
        terms.add(tok)

    if not terms:
        terms.update(tok for tok in tokenize_medical_text(text) if len(tok) >= 2)
    return terms


async def grader_node(state: ConsultGraphState) -> dict[str, Any]:
    """
    过滤低相关性噪声片段；资料不足时明确标记为不足，严禁强行编造医学结论

    @param state 当前问诊图状态字典
    @return 过滤后的高相关片段与证据充足性判定结果
    @author xiaoqi
    @date 2026-12-04
    """
    raw_chunks = list(state.get("retrieved_chunks") or [])
    if not raw_chunks:
        return {
            "retrieved_chunks": [],
            "evidence_sufficient": False,
            "insufficient_reason": "知识库中暂未检索到与当前问题直接匹配的医学参考片段",
        }

    # 1、提取提问与改写查询的实质医学关键词集合
    question_text = str(state.get("question") or "")
    rewritten_text = str(state.get("rewritten_query") or "")
    query_terms = _extract_salient_terms(f"{question_text} {rewritten_text}")

    # 2、逐条评估召回片段与查询关键词的实质重合度并剔除噪声
    scored: list[tuple[float, dict[str, Any]]] = []
    for chunk in raw_chunks:
        chunk_text = " ".join(
            str(chunk.get(k) or "") for k in ("title", "category", "section", "content")
        )
        chunk_terms = _extract_salient_terms(chunk_text)
        overlap = query_terms & chunk_terms
        overlap_ratio = len(overlap) / max(1, len(query_terms))
        base_score = float(chunk.get("score") or 0.0)

        if len(overlap) == 0:
            continue
        if len(query_terms) >= 4 and len(overlap) < 2 and overlap_ratio < 0.18:
            continue

        combined_rank = overlap_ratio * 2.0 + base_score
        scored.append((combined_rank, chunk))

    scored.sort(key=lambda pair: pair[0], reverse=True)

    # 3、压缩至最多 4 条片段，且同一知识文档最多保留 2 条切片避免单一出处占满上下文
    kept: list[dict[str, Any]] = []
    per_doc_count: dict[int, int] = {}
    for _, chunk in scored:
        doc_id = int(chunk.get("doc_id") or 0)
        if per_doc_count.get(doc_id, 0) >= 2:
            continue
        per_doc_count[doc_id] = per_doc_count.get(doc_id, 0) + 1
        kept.append(chunk)
        if len(kept) >= 4:
            break

    # 4、无合格片段时显式标记证据不足交由生成节点输出保守安全提示
    if not kept:
        return {
            "retrieved_chunks": [],
            "evidence_sufficient": False,
            "insufficient_reason": "检索结果与当前健康咨询主题关联度不足",
        }

    return {
        "retrieved_chunks": kept,
        "evidence_sufficient": True,
        "insufficient_reason": "",
    }
