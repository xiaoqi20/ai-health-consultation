"""
检索片段相关性评估与证据充足性判定节点

@author xiaoqi
@date 2026-12-04
"""

from collections.abc import Awaitable, Callable
from dataclasses import asdict
import re
from typing import Any

from app.core.config import Settings
from app.core.logging import get_logger
from app.graph.state import ConsultGraphState
from app.services.embeddings import tokenize_medical_text
from app.services.milvus_store import MilvusStore
from app.services.reranker import RerankerService

# 相关性评估节点模块日志记录器
logger = get_logger(__name__)

# 常见口语与泛化高频非医学词集合，评估实质医学相关性时予以剔除避免误匹配
_STOP_CHUNKS = {
    "请问", "怎么", "什么", "哪些", "如何", "可以", "能否", "应该", "需要",
    "平时", "最近", "一般", "一下", "有点", "比较", "或者", "以及", "注意",
    "是否", "有没有", "怎么回事", "为什么", "吃什么", "怎么办", "问题",
    "可能", "情况", "时候", "不能", "能不", "基本", "医学", "医生", "医院",
    "就医", "建议", "检查", "处理", "怎么样", "常见", "主要", "进行", "出现",
}

# 中文高频助词与虚字匹配正则，避免切分出跨词伪二元组
_PARTICLE_RE = re.compile(r"[的了是吗呢吧啊呀和与也都就还]")

# 连续中文词段匹配正则（至少两字）
_CHINESE_RUN_RE = re.compile(r"[\u4e00-\u9fff]{2,}")

# 英文或数字医学标识符匹配正则
_ASCII_TOKEN_RE = re.compile(r"[a-zA-Z0-9_.-]{2,}")

# 送入生成节点的检索片段总上限
_MAX_KEPT_CHUNKS = 8

# 主匹配文档最多保留切片数，覆盖完整指南并为主文档外保留至少 2 个辅助切片席位
_MAX_PRIMARY_DOC_CHUNKS = 6

# 其他辅助匹配文档最多保留切片数，防止跨文档噪声稀释上下文
_MAX_SECONDARY_DOC_CHUNKS = 2


def _extract_salient_terms(text: str) -> set[str]:
    """
    提取剔除常见口语停用词与助词后的医学实质检索词元集合

    @param text 待分析文本
    @return 实质医学词元集合
    @author xiaoqi
    @date 2026-12-04
    """
    if not text:
        return set()
    # 1、剔除口语高频虚词与常见助词，防止跨边界拼出伪二元组
    cleaned = text.strip()
    for stop in _STOP_CHUNKS:
        cleaned = cleaned.replace(stop, " ")
    cleaned = _PARTICLE_RE.sub(" ", cleaned)

    # 2、抽取连续中文二元组及有效英文/数字医学标识符（跳过纯年份数字）
    terms: set[str] = set()
    for seg in _CHINESE_RUN_RE.findall(cleaned):
        if len(seg) >= 2:
            for i in range(len(seg) - 1):
                bigram = seg[i : i + 2]
                if bigram not in _STOP_CHUNKS:
                    terms.add(bigram)
    for tok in _ASCII_TOKEN_RE.findall(cleaned.lower()):
        if tok.isdigit() and len(tok) == 4 and tok.startswith(("19", "20")):
            continue
        terms.add(tok)

    if not terms:
        terms.update(tok for tok in tokenize_medical_text(text) if len(tok) >= 2)
    return terms


# 未配置时默认的语义重排直接锚定阈值
_DEFAULT_RERANK_THRESHOLD = 0.35

# 送入重排模型的单切片文本长度上限
_MAX_RERANK_DOC_CHARS = 800


def _analyze_with_bigram(
    raw_chunks: list[dict[str, Any]],
    question_text: str,
    rewritten_text: str,
) -> tuple[list[tuple[int, dict[str, Any], int, bool]], int]:
    """
    使用中文二元组与英文医学标识符重叠规则评估候选切片锚定资格

    @param raw_chunks 原始检索候选切片列表
    @param question_text 用户提问正文
    @param rewritten_text 改写后的检索查询文本
    @return (分析结果列表, 主匹配文档标识) 元组
    @author xiaoqi
    @date 2026-12-20
    """
    query_terms = _extract_salient_terms(f"{question_text} {rewritten_text}")
    analyzed: list[tuple[int, dict[str, Any], int, bool]] = []
    primary_doc_id = 0
    for idx, chunk in enumerate(raw_chunks):
        chunk_text = " ".join(
            str(chunk.get(k) or "") for k in ("title", "category", "section", "content")
        )
        title_text = " ".join(str(chunk.get(k) or "") for k in ("title", "section"))
        chunk_terms = _extract_salient_terms(chunk_text)
        title_terms = _extract_salient_terms(title_text)
        overlap = query_terms & chunk_terms
        title_overlap = query_terms & title_terms
        overlap_ratio = len(overlap) / max(1, len(query_terms))
        is_anchor = (
            len(overlap) >= 2
            or (len(query_terms) < 4 and len(overlap) >= 1)
            or (len(overlap) >= 1 and overlap_ratio >= 0.18)
            or len(title_overlap) >= 1
        )
        doc_id = int(chunk.get("doc_id") or 0)
        if is_anchor and doc_id > 0 and primary_doc_id == 0:
            primary_doc_id = doc_id
        analyzed.append((idx, chunk, doc_id, is_anchor))
    return analyzed, primary_doc_id


def make_grader_node(
    milvus_store: MilvusStore | None = None,
    reranker: RerankerService | None = None,
    settings: Settings | None = None,
) -> Callable[[ConsultGraphState], Awaitable[dict[str, Any]]]:
    """
    构造绑定向量存储与可选轻量重排服务的检索片段相关性评估与同源切片补全节点

    @param milvus_store 向量存储与同源切片查询服务实例（可选）
    @param reranker 轻量语义重排服务实例（可选，未启用或失败时自动回退 bigram）
    @param settings 全局运行时配置实例（可选，用于读取重排得分阈值）
    @return 异步状态图相关性评估节点函数
    @author xiaoqi
    @date 2026-12-17
    """
    threshold = (
        settings.rerank_score_threshold
        if settings is not None
        else _DEFAULT_RERANK_THRESHOLD
    )

    async def _node(state: ConsultGraphState) -> dict[str, Any]:
        """
        过滤低相关性噪声片段并补全主文档同源上下文；资料不足时明确标记为不足，严禁强行编造医学结论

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

        # 1、优先尝试语义重排（若已启用）；调用失败或返回空时自动回退二元组字面规则
        question_text = str(state.get("question") or "")
        rewritten_text = str(state.get("rewritten_query") or "")
        query_text = (rewritten_text or question_text).strip()
        analyzed: list[tuple[int, dict[str, Any], int, bool]] | None = None
        primary_doc_id = 0

        if reranker is not None and reranker.is_ready and query_text:
            doc_texts = [
                " ".join(str(chunk.get(k) or "") for k in ("title", "section", "content"))[
                    :_MAX_RERANK_DOC_CHARS
                ]
                for chunk in raw_chunks
            ]
            try:
                rerank_results = await reranker.rerank(
                    query=query_text,
                    documents=doc_texts,
                    top_n=len(raw_chunks),
                )
            except Exception as exc:
                logger.warning("语义重排节点调用异常，回退字面重叠评估: %s", exc)
                rerank_results = None

            if rerank_results is not None:
                analyzed = []
                for rank_idx, item in enumerate(rerank_results):
                    enriched = dict(raw_chunks[item.index])
                    enriched["rerank_score"] = round(float(item.score), 6)
                    doc_id = int(enriched.get("doc_id") or 0)
                    is_anchor = float(item.score) >= threshold
                    if is_anchor and doc_id > 0 and primary_doc_id == 0:
                        primary_doc_id = doc_id
                    analyzed.append((rank_idx, enriched, doc_id, is_anchor))

        if analyzed is None:
            analyzed, primary_doc_id = _analyze_with_bigram(
                raw_chunks, question_text, rewritten_text
            )

        # 3、放行主匹配文档同源伴随章节及其他直接锚定片段，保持混合检索原始相对排序
        eligible = [
            (idx, chunk, doc_id)
            for idx, chunk, doc_id, is_anchor in analyzed
            if is_anchor or (primary_doc_id > 0 and doc_id == primary_doc_id)
        ]
        if not eligible:
            return {
                "retrieved_chunks": [],
                "evidence_sufficient": False,
                "insufficient_reason": "检索结果与当前健康咨询主题关联度不足",
            }

        # 4、优先收录主文档已召回切片，并在不足配额时从存储补齐同文档遗漏章节
        kept: list[dict[str, Any]] = []
        per_doc_count: dict[int, int] = {}
        seen_chunk_ids: set[str] = set()

        if primary_doc_id > 0:
            for _, chunk, doc_id in eligible:
                if doc_id != primary_doc_id:
                    continue
                if per_doc_count.get(doc_id, 0) >= _MAX_PRIMARY_DOC_CHUNKS:
                    break
                cid = str(chunk.get("chunk_id") or "")
                if cid:
                    seen_chunk_ids.add(cid)
                per_doc_count[doc_id] = per_doc_count.get(doc_id, 0) + 1
                kept.append(chunk)
                if len(kept) >= _MAX_KEPT_CHUNKS:
                    break

            if milvus_store is not None and per_doc_count.get(primary_doc_id, 0) < _MAX_PRIMARY_DOC_CHUNKS:
                try:
                    siblings = await milvus_store.get_chunks_by_doc_id(
                        primary_doc_id,
                        limit=_MAX_PRIMARY_DOC_CHUNKS + 2,
                    )
                    for item in siblings:
                        if per_doc_count.get(primary_doc_id, 0) >= _MAX_PRIMARY_DOC_CHUNKS:
                            break
                        if len(kept) >= _MAX_KEPT_CHUNKS:
                            break
                        if item.chunk_id and item.chunk_id in seen_chunk_ids:
                            continue
                        if item.chunk_id:
                            seen_chunk_ids.add(item.chunk_id)
                        per_doc_count[primary_doc_id] = per_doc_count.get(primary_doc_id, 0) + 1
                        kept.append(asdict(item))
                except Exception as exc:
                    logger.warning("主文档同源切片补全异常，沿用已召回切片: doc_id=%s err=%s", primary_doc_id, exc)

        # 5、按混合检索原始顺序追加其他直接锚定文档片段，防止无关噪声挤占上下文
        for _, chunk, doc_id in eligible:
            if len(kept) >= _MAX_KEPT_CHUNKS:
                break
            if primary_doc_id > 0 and doc_id == primary_doc_id:
                continue
            if per_doc_count.get(doc_id, 0) >= _MAX_SECONDARY_DOC_CHUNKS:
                continue
            per_doc_count[doc_id] = per_doc_count.get(doc_id, 0) + 1
            kept.append(chunk)

        # 6、无合格片段时显式标记证据不足交由生成节点输出保守安全提示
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

    return _node


async def grader_node(state: ConsultGraphState) -> dict[str, Any]:
    """
    默认无参相关性评估节点，供独立单元测试或静态编译骨架调用

    @param state 当前问诊图状态字典
    @return 过滤后的高相关片段与证据充足性判定结果
    @author xiaoqi
    @date 2026-12-04
    """
    return await make_grader_node()(state)
