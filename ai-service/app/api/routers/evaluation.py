"""
AI 检索与生成离线评测内部路由（仅限内部令牌访问）

@author xiaoqi
@date 2026-12-17
"""

import time
from dataclasses import asdict
from typing import Annotated, Any

from fastapi import APIRouter, Depends, HTTPException
from langgraph.graph.state import CompiledStateGraph
from pydantic import BaseModel, Field

from app.api.deps import (
    get_consult_graph,
    get_embedding_service,
    get_llm_client,
    get_milvus_store,
    get_reranker_service,
    get_settings_dep,
    require_internal_token,
)
from app.core.config import Settings
from app.core.logging import get_logger
from app.graph.nodes.grader import make_grader_node
from app.schemas.common import CamelModel
from app.schemas.consult import ConsultSummaryCard
from app.services.embeddings import EmbeddingService
from app.services.llm_client import LlmClientService
from app.services.milvus_store import MilvusStore
from app.services.reranker import RerankerService

# 离线评测模块日志记录器
logger = get_logger(__name__)

# 内部评测路由分组（强制校验内部共享令牌）
router = APIRouter(
    prefix="/internal/ai/eval",
    tags=["AI 离线评测内部接口"],
    dependencies=[Depends(require_internal_token)],
)


class ChunkTrace(CamelModel):
    """
    评测返回的单条检索片段追踪信息

    @param rank 候选排名
    @param chunk_id 切片唯一标识
    @param doc_id 所属知识库文档标识
    @param title 文档标题
    @param category 医学分类标签
    @param section 章节或页码标识
    @param score 混合检索融合得分
    @param content 切片正文（仅生成评测时返回）
    @author xiaoqi
    @date 2026-12-17
    """

    rank: int | None = Field(default=None, description="候选排名（未进入原始候选时为空）")
    chunk_id: str = Field(default="", description="切片唯一标识")
    doc_id: int = Field(default=0, description="所属知识库文档标识")
    title: str = Field(default="", description="文档标题")
    category: str = Field(default="", description="医学分类标签")
    section: str = Field(default="", description="章节或页码标识")
    score: float = Field(default=0.0, description="混合检索融合得分")
    content: str = Field(default="", description="切片正文（仅生成评测返回）")


class EvalRetrieveRequest(CamelModel):
    """
    离线检索评测请求

    @param question 待评测问题文本
    @param top_k 检索返回片段数量上限
    @author xiaoqi
    @date 2026-12-17
    """

    question: str = Field(..., min_length=1, max_length=4000, description="待评测问题")
    top_k: int = Field(default=10, ge=1, le=10, description="检索返回片段数量上限")


class EvalRetrieveResponse(CamelModel):
    """
    离线检索评测响应

    @param candidates 原始混合检索候选片段列表
    @param kept 经过相关性筛选后保留的片段列表
    @param evidence_sufficient 证据是否充足
    @param insufficient_reason 证据不足原因
    @param error_degraded 检索是否异常降级
    @param latency_ms 检索耗时（毫秒）
    @author xiaoqi
    @date 2026-12-17
    """

    candidates: list[ChunkTrace] = Field(default_factory=list, description="原始检索候选片段")
    kept: list[ChunkTrace] = Field(default_factory=list, description="筛选后保留片段")
    evidence_sufficient: bool = Field(default=False, description="证据是否充足")
    insufficient_reason: str = Field(default="", description="证据不足原因")
    error_degraded: bool = Field(default=False, description="是否发生检索异常降级")
    latency_ms: int = Field(default=0, description="检索耗时（毫秒）")


class EvalConsultRequest(CamelModel):
    """
    离线生成评测请求

    @param question 待评测问题文本
    @author xiaoqi
    @date 2026-12-17
    """

    question: str = Field(..., min_length=1, max_length=4000, description="待评测问题")


class EvalConsultResponse(CamelModel):
    """
    离线生成评测响应（在问诊结果基础上补充检索上下文用于裁判评估）

    @param reply_type 回复类型
    @param answer_text 健康参考正文
    @param summary_card 结构化健康参考卡片
    @param urgent_notice 急危重症提示文案
    @param disclaimer 医疗安全免责声明
    @param provider 实际执行提供方标识
    @param degraded 是否触发安全降级兜底
    @param evidence_sufficient 证据是否充足
    @param is_urgent 是否触发急危重症护栏
    @param insufficient_reason 证据不足原因
    @param rewritten_query 改写后的检索查询词
    @param candidates 原始检索候选片段
    @param kept 筛选后保留并注入上下文的片段
    @param latency_ms 全链路耗时（毫秒）
    @author xiaoqi
    @date 2026-12-17
    """

    reply_type: str = Field(default="TEXT", description="回复类型")
    answer_text: str = Field(default="", description="健康参考正文")
    summary_card: dict[str, Any] | None = Field(default=None, description="结构化健康参考卡片")
    urgent_notice: str = Field(default="", description="急危重症提示文案")
    disclaimer: str = Field(default="", description="医疗安全免责声明")
    provider: str = Field(default="", description="执行提供方标识")
    degraded: bool = Field(default=False, description="是否安全降级")
    evidence_sufficient: bool = Field(default=False, description="证据是否充足")
    is_urgent: bool = Field(default=False, description="是否触发急危重症护栏")
    insufficient_reason: str = Field(default="", description="证据不足原因")
    rewritten_query: str = Field(default="", description="改写后的检索查询词")
    candidates: list[ChunkTrace] = Field(default_factory=list, description="原始检索候选片段")
    kept: list[ChunkTrace] = Field(default_factory=list, description="注入上下文的片段")
    latency_ms: int = Field(default=0, description="全链路耗时（毫秒）")


class EvalJudgeContext(CamelModel):
    """
    裁判评估使用的单条检索证据

    @param title 证据所属文档标题
    @param content 证据正文内容
    @author xiaoqi
    @date 2026-12-17
    """

    title: str = Field(default="", description="证据所属文档标题")
    content: str = Field(..., description="证据正文内容")


class EvalJudgeRequest(CamelModel):
    """
    生成忠实度裁判评估请求

    @param question 用户问题
    @param answer 待评估回答正文
    @param contexts 注入大模型的检索证据列表
    @author xiaoqi
    @date 2026-12-17
    """

    question: str = Field(..., min_length=1, max_length=4000, description="用户问题")
    answer: str = Field(..., description="待评估回答正文")
    contexts: list[EvalJudgeContext] = Field(default_factory=list, description="检索证据列表")


class EvalJudgeOutput(BaseModel):
    """
    裁判模型结构化输出模型（字段名保持蛇形以兼容 JSON 回退解析）

    @param claims_total 回答中抽取的原子事实声明总数
    @param claims_supported 能被检索证据直接支持的声明数
    @param unsupported_claims 缺乏证据支持的声明摘要列表
    @param answers_question 回答是否正面回应了用户问题
    @param notes 裁判补充说明（可为空）
    @author xiaoqi
    @date 2026-12-17
    """

    claims_total: int = Field(default=0, ge=0, description="原子事实声明总数")
    claims_supported: int = Field(default=0, ge=0, description="被证据支持的声明数")
    unsupported_claims: list[str] = Field(default_factory=list, description="缺乏证据支持的声明")
    answers_question: bool = Field(default=True, description="是否正面回答问题")
    notes: str = Field(default="", description="裁判补充说明")


class EvalJudgeResponse(CamelModel):
    """
    生成忠实度裁判评估响应

    @param claims_total 原子事实声明总数
    @param claims_supported 被证据支持的声明数
    @param faithfulness 忠实度（支持声明占比）
    @param unsupported_claims 缺乏证据支持的声明列表
    @param answers_question 是否正面回答问题
    @param notes 裁判补充说明
    @author xiaoqi
    @date 2026-12-17
    """

    claims_total: int = Field(default=0, description="原子事实声明总数")
    claims_supported: int = Field(default=0, description="被证据支持的声明数")
    faithfulness: float = Field(default=1.0, description="忠实度（0~1）")
    unsupported_claims: list[str] = Field(default_factory=list, description="缺乏证据支持的声明")
    answers_question: bool = Field(default=True, description="是否正面回答问题")
    notes: str = Field(default="", description="裁判补充说明")


def _to_chunk_trace(
    chunk: dict[str, Any],
    rank: int | None = None,
    *,
    include_content: bool = False,
) -> ChunkTrace:
    """
    将内部检索片段字典转换为评测追踪模型

    @param chunk 检索片段字典
    @param rank 候选排名
    @param include_content 是否携带切片正文
    @return 评测切片追踪模型
    @author xiaoqi
    @date 2026-12-17
    """
    return ChunkTrace(
        rank=rank,
        chunk_id=str(chunk.get("chunk_id") or ""),
        doc_id=int(chunk.get("doc_id") or 0),
        title=str(chunk.get("title") or ""),
        category=str(chunk.get("category") or ""),
        section=str(chunk.get("section") or ""),
        score=round(float(chunk.get("score") or 0.0), 6),
        content=str(chunk.get("content") or "") if include_content else "",
    )


@router.post("/retrieve", response_model=EvalRetrieveResponse, response_model_by_alias=True)
async def eval_retrieve(
    payload: EvalRetrieveRequest,
    embedding_service: Annotated[EmbeddingService, Depends(get_embedding_service)],
    milvus_store: Annotated[MilvusStore, Depends(get_milvus_store)],
    reranker_service: Annotated[RerankerService, Depends(get_reranker_service)],
    settings: Annotated[Settings, Depends(get_settings_dep)],
) -> EvalRetrieveResponse:
    """
    仅执行检索与相关性筛选，返回候选与保留片段供召回率评测

    @param payload 检索评测请求
    @param embedding_service 文本向量化服务
    @param milvus_store 向量存储与混合检索服务
    @return 检索评测响应
    @author xiaoqi
    @date 2026-12-17
    """
    started = time.perf_counter()
    top_k = max(1, min(payload.top_k, 10))
    try:
        # 1、复用生产同款查询向量化与混合检索
        query_vector = await embedding_service.embed_query(payload.question)
        hits = await milvus_store.hybrid_search(
            query_text=payload.question,
            query_vector=query_vector,
            top_k=top_k,
        )
        raw_chunks = [asdict(hit) for hit in hits]
        candidates = [
            _to_chunk_trace(chunk, rank=index)
            for index, chunk in enumerate(raw_chunks, start=1)
        ]

        # 2、复用生产同款相关性筛选（含可选语义重排）与同源补全节点，观察最终进入上下文的片段
        grade_node = make_grader_node(
            milvus_store=milvus_store,
            reranker=reranker_service,
            settings=settings,
        )
        grade_result = await grade_node(
            {
                "question": payload.question,
                "rewritten_query": payload.question,
                "retrieved_chunks": raw_chunks,
            }
        )
        rank_by_chunk = {
            str(item.get("chunk_id") or ""): index
            for index, item in enumerate(raw_chunks, start=1)
        }
        kept_chunks = grade_result.get("retrieved_chunks") or []
        kept = [
            _to_chunk_trace(
                item,
                rank=rank_by_chunk.get(str(item.get("chunk_id") or "")),
            )
            for item in kept_chunks
        ]
        return EvalRetrieveResponse(
            candidates=candidates,
            kept=kept,
            evidence_sufficient=bool(grade_result.get("evidence_sufficient", False)),
            insufficient_reason=str(grade_result.get("insufficient_reason") or ""),
            error_degraded=False,
            latency_ms=int((time.perf_counter() - started) * 1000),
        )
    except Exception as exc:
        logger.warning("离线检索评测执行异常: %s", exc)
        return EvalRetrieveResponse(
            candidates=[],
            kept=[],
            evidence_sufficient=False,
            insufficient_reason="检索评测执行异常",
            error_degraded=True,
            latency_ms=int((time.perf_counter() - started) * 1000),
        )


@router.post("/consult", response_model=EvalConsultResponse, response_model_by_alias=True)
async def eval_consult(
    payload: EvalConsultRequest,
    graph: Annotated[CompiledStateGraph, Depends(get_consult_graph)],
) -> EvalConsultResponse:
    """
    执行生产问诊状态图并返回回答、引用与完整检索上下文供评测分析

    @param payload 生成评测请求
    @param graph 已编译的问诊状态图
    @return 生成评测响应
    @author xiaoqi
    @date 2026-12-17
    """
    started = time.perf_counter()
    initial_state: dict[str, Any] = {
        "user_id": 1,
        "session_type": "GENERAL_QA",
        "endpoint_mode": "consult",
        "question": payload.question,
        "history": [],
        "profile_summary": None,
        "library_docs": [],
        "uploaded_files": [],
    }
    final_state = await graph.ainvoke(initial_state)
    raw_candidates = [
        item for item in (final_state.get("retrieval_candidates") or []) if isinstance(item, dict)
    ]
    rank_by_chunk = {
        str(item.get("chunk_id") or ""): int(item.get("rank") or index)
        for index, item in enumerate(raw_candidates, start=1)
    }
    summary_card: dict[str, Any] | None = None
    if isinstance(final_state.get("summary_card"), dict):
        summary_card = ConsultSummaryCard.model_validate(
            final_state["summary_card"]
        ).model_dump(by_alias=True)
    return EvalConsultResponse(
        reply_type=str(final_state.get("reply_type") or "TEXT"),
        answer_text=str(final_state.get("answer_text") or ""),
        summary_card=summary_card,
        urgent_notice=str(final_state.get("urgent_notice") or ""),
        disclaimer=str(final_state.get("disclaimer") or ""),
        provider=str(final_state.get("provider") or ""),
        degraded=bool(final_state.get("degraded", False)),
        evidence_sufficient=bool(final_state.get("evidence_sufficient", False)),
        is_urgent=bool(final_state.get("is_urgent", False)),
        insufficient_reason=str(final_state.get("insufficient_reason") or ""),
        rewritten_query=str(final_state.get("rewritten_query") or ""),
        candidates=[
            _to_chunk_trace(item, item.get("rank") if isinstance(item.get("rank"), int) else index)
            for index, item in enumerate(raw_candidates, start=1)
        ],
        kept=[
            _to_chunk_trace(
                item,
                rank_by_chunk.get(str(item.get("chunk_id") or "")),
                include_content=True,
            )
            for item in (final_state.get("retrieved_chunks") or [])
            if isinstance(item, dict)
        ],
        latency_ms=int((time.perf_counter() - started) * 1000),
    )


@router.post("/judge", response_model=EvalJudgeResponse, response_model_by_alias=True)
async def eval_judge(
    payload: EvalJudgeRequest,
    llm_client: Annotated[LlmClientService, Depends(get_llm_client)],
) -> EvalJudgeResponse:
    """
    使用独立裁判提示词评估回答的忠实度与无依据断言，不修改业务数据

    @param payload 裁判评估请求
    @param llm_client 对话大模型客户端
    @return 忠实度评估响应
    @author xiaoqi
    @date 2026-12-17
    """
    if not llm_client.is_ready:
        raise HTTPException(
            status_code=503,
            detail="当前未启用真实大模型客户端，无法执行 LLM 裁判评估",
        )
    # 1、严格限制裁判仅依据检索证据判断，不引入模型自身医学知识
    context_text = "\n\n".join(
        f"[证据{index}]《{item.title}》\n{item.content}"
        for index, item in enumerate(payload.contexts, start=1)
    ) or "（无检索证据）"
    system_prompt = (
        "你是严格的医疗健康 RAG 评测裁判。你只能依据用户提供的检索证据来判断回答内容，"
        "禁止使用你自己的医学知识补充、推测或纠正证据。"
        "请把回答拆解为若干原子事实或建议声明（忽略问候语、免责声明、泛化就医提醒和反问句），"
        "逐条判断该声明是否能被检索证据直接支持：证据直接陈述、同义改写或可由证据直接推出的内容均算支持。"
        "输出字段：claims_total（声明总数）、claims_supported（被证据直接支持的声明数）、"
        "unsupported_claims（无证据支持的声明原文摘要列表）、"
        "answers_question（回答是否正面回应用户问题）、notes（简短说明）。"
    )
    user_prompt = (
        f"用户问题：{payload.question}\n\n"
        f"检索证据：\n{context_text}\n\n"
        f"待评估回答：\n{payload.answer}"
    )
    try:
        result = await llm_client.generate_structured(
            system_prompt=system_prompt,
            user_prompt=user_prompt,
            output_schema=EvalJudgeOutput,
        )
    except Exception as exc:
        logger.warning("LLM 裁判评估执行异常: %s", exc)
        raise HTTPException(status_code=502, detail="裁判模型评估失败") from exc

    # 2、对裁判返回的计数做边界修正并计算忠实度
    claims_total = max(1, int(result.claims_total)) if result.claims_total > 0 else 0
    claims_supported = max(0, min(int(result.claims_supported), claims_total))
    faithfulness = round(claims_supported / claims_total, 4) if claims_total > 0 else 1.0
    return EvalJudgeResponse(
        claims_total=claims_total,
        claims_supported=claims_supported,
        faithfulness=faithfulness,
        unsupported_claims=list(result.unsupported_claims or []),
        answers_question=bool(result.answers_question),
        notes=str(result.notes or ""),
    )
