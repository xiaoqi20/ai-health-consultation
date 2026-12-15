"""
AI 健康问诊与病历参考分析内部路由

@author xiaoqi
@date 2026-12-04
"""

from typing import Annotated, Any

from fastapi import APIRouter, Depends
from langgraph.graph.state import CompiledStateGraph

from app.api.deps import get_consult_graph, require_internal_token
from app.core.logging import get_logger, mask_sensitive_text
from app.schemas.consult import ConsultGatewayRequest, ConsultGatewayResponse

# AI 问诊模块日志记录器
logger = get_logger(__name__)

# 内部问诊网关路由分组（强制校验内部共享令牌）
router = APIRouter(
    prefix="/internal/ai",
    tags=["AI 问诊内部网关"],
    dependencies=[Depends(require_internal_token)],
)


def _to_graph_state(payload: ConsultGatewayRequest, endpoint_mode: str) -> dict[str, Any]:
    """
    将脱敏网关请求转换为纯 JSON 可序列化的 LangGraph 初始状态字典

    @param payload 内部网关问诊请求模型
    @param endpoint_mode 入口调用模式标识（consult 或 analyze_record）
    @return 纯 JSON 可序列化状态字典
    @author xiaoqi
    @date 2026-12-04
    """
    session_type = "RECORD_ANALYSIS" if endpoint_mode == "analyze_record" else payload.session_type
    return {
        "user_id": payload.user_id,
        "session_type": session_type,
        "endpoint_mode": endpoint_mode,
        "question": payload.question,
        "history": [item.model_dump(by_alias=True) for item in payload.history[-6:]],
        "profile_summary": (
            payload.profile_summary.model_dump(by_alias=True)
            if payload.profile_summary is not None
            else None
        ),
        "library_docs": [doc.model_dump(by_alias=True) for doc in payload.library_docs],
        "uploaded_files": [f.model_dump(by_alias=True) for f in payload.uploaded_files],
    }


def _to_gateway_response(state: dict[str, Any]) -> ConsultGatewayResponse:
    """
    将 LangGraph 终态输出校验并映射为 Java 网关强类型响应模型

    @param state LangGraph 执行完成后的终态字典
    @return 校验通过的 ConsultGatewayResponse 视图
    @author xiaoqi
    @date 2026-12-04
    """
    return ConsultGatewayResponse.model_validate(
        {
            "reply_type": state.get("reply_type") or "TEXT",
            "answer_text": state["answer_text"],
            "summary_card": state.get("summary_card"),
            "urgent_notice": state.get("urgent_notice") or "",
            "disclaimer": state["disclaimer"],
            "provider": state["provider"],
            "degraded": bool(state.get("degraded", False)),
        }
    )


@router.post("/consult", response_model=ConsultGatewayResponse, response_model_by_alias=True)
async def consult(
    payload: ConsultGatewayRequest,
    graph: Annotated[CompiledStateGraph, Depends(get_consult_graph)],
) -> ConsultGatewayResponse:
    """
    AI 健康问答与症状参考分析内部代理入口

    @param payload 脱敏后的健康问诊请求参数
    @param graph 已编译的 LangGraph 五节点状态图
    @return 结构化健康参考响应视图
    @author xiaoqi
    @date 2026-12-04
    """
    # 1、打印脱敏请求摘要（遮盖手机号与过长正文）
    logger.info(
        "处理内部 AI 问诊请求: userId=%s sessionType=%s question=%s",
        payload.user_id,
        payload.session_type,
        mask_sensitive_text(payload.question, max_len=24),
    )

    # 2、异步执行 LangGraph 状态图推理并返回结构化响应
    final_state = await graph.ainvoke(_to_graph_state(payload, endpoint_mode="consult"))
    return _to_gateway_response(final_state)


@router.post("/analyze-record", response_model=ConsultGatewayResponse, response_model_by_alias=True)
async def analyze_record(
    payload: ConsultGatewayRequest,
    graph: Annotated[CompiledStateGraph, Depends(get_consult_graph)],
) -> ConsultGatewayResponse:
    """
    病历与检验资料参考分析内部代理入口

    @param payload 脱敏后的病历分析请求参数
    @param graph 已编译的 LangGraph 五节点状态图
    @return 结构化病历梳理响应视图
    @author xiaoqi
    @date 2026-12-04
    """
    # 1、记录本次关联资料与附件数量摘要
    logger.info(
        "处理内部病历参考分析请求: userId=%s docs=%d files=%d",
        payload.user_id,
        len(payload.library_docs),
        len(payload.uploaded_files),
    )

    # 2、强制以病历梳理模式异步执行状态图推理
    final_state = await graph.ainvoke(_to_graph_state(payload, endpoint_mode="analyze_record"))
    return _to_gateway_response(final_state)
