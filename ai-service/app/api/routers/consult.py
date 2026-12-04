"""AI 健康问诊与病历参考分析内部路由骨架（Phase 4.3 实现业务）。"""

from typing import Annotated

from fastapi import APIRouter, Depends
from langgraph.graph.state import CompiledStateGraph

from app.api.deps import get_consult_graph, require_internal_token
from app.core.logging import get_logger, mask_sensitive_text
from app.schemas.consult import ConsultGatewayRequest, ConsultGatewayResponse

logger = get_logger(__name__)

router = APIRouter(
    prefix="/internal/ai",
    tags=["AI 问诊内部网关"],
    dependencies=[Depends(require_internal_token)],
)


@router.post("/consult", response_model=ConsultGatewayResponse, response_model_by_alias=True)
async def consult(
    payload: ConsultGatewayRequest,
    graph: Annotated[CompiledStateGraph, Depends(get_consult_graph)],
) -> ConsultGatewayResponse:
    """AI 健康问答与症状分析内部代理入口骨架。"""
    _ = graph
    logger.info(
        "收到内部 AI 问诊骨架请求: userId=%s sessionType=%s question=%s",
        payload.user_id,
        payload.session_type,
        mask_sensitive_text(payload.question, max_len=24),
    )
    raise NotImplementedError("TODO(Phase 4.3): AI 问诊与 LangGraph 推理业务逻辑尚未实现")


@router.post("/analyze-record", response_model=ConsultGatewayResponse, response_model_by_alias=True)
async def analyze_record(
    payload: ConsultGatewayRequest,
    graph: Annotated[CompiledStateGraph, Depends(get_consult_graph)],
) -> ConsultGatewayResponse:
    """病历与检验资料参考分析内部代理入口骨架。"""
    _ = graph
    logger.info(
        "收到内部病历参考分析骨架请求: userId=%s docs=%d files=%d",
        payload.user_id,
        len(payload.library_docs),
        len(payload.uploaded_files),
    )
    raise NotImplementedError("TODO(Phase 4.3): 病历参考分析业务逻辑尚未实现")
