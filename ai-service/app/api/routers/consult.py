"""
AI 健康问诊与病历参考分析内部路由

@author xiaoqi
@date 2026-12-04
"""

import asyncio
import json
from typing import Annotated, Any

from fastapi import APIRouter, Depends, Request
from fastapi.responses import StreamingResponse
from langgraph.graph.state import CompiledStateGraph

from app.api.deps import get_consult_graph, require_internal_token
from app.core.logging import get_logger, mask_sensitive_text
from app.graph.streaming import STAGE_LABELS, StreamGenerationError
from app.graph.trace import log_rag_trace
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
            "quick_replies": list(state.get("quick_replies") or []),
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
    log_rag_trace(final_state)
    return _to_gateway_response(final_state)


def _sse_frame(event: str, payload: dict[str, Any]) -> str:
    """
    将业务事件序列化为标准 SSE 帧

    @param event 事件名（stage / delta / result / error）
    @param payload 单行 JSON 载荷
    @return 以空行结束的 SSE 文本帧
    @author xiaoqi
    @date 2026-12-16
    """
    return f"event: {event}\ndata: {json.dumps(payload, ensure_ascii=False)}\n\n"


def _to_custom_frame(custom_data: Any) -> str | None:
    """
    仅放行白名单内的阶段与正文自定义事件，禁止透传图内部状态

    @param custom_data 节点通过流写入器发出的原始数据
    @return 合法 SSE 帧文本，非法事件返回 None
    @author xiaoqi
    @date 2026-12-16
    """
    if not isinstance(custom_data, dict):
        return None
    event_type = custom_data.get("type")
    if event_type == "stage":
        stage = str(custom_data.get("stage") or "")
        label = STAGE_LABELS.get(stage)
        if not label:
            return None
        return _sse_frame("stage", {"stage": stage, "label": label})
    if event_type == "delta":
        content = custom_data.get("content")
        if not isinstance(content, str) or not content:
            return None
        return _sse_frame("delta", {"content": content})
    return None


@router.post("/consult/stream")
async def consult_stream(
    payload: ConsultGatewayRequest,
    request: Request,
    graph: Annotated[CompiledStateGraph, Depends(get_consult_graph)],
) -> StreamingResponse:
    """
    AI 健康问答与病历参考分析内部流式入口，按阶段/正文增量输出并在终态返回结果

    @param payload 脱敏后的健康问诊请求参数
    @param request 当前 HTTP 请求对象（用于感知下游断开）
    @param graph 已编译的 LangGraph 六节点状态图
    @return text/event-stream 流式响应
    @author xiaoqi
    @date 2026-12-16
    """
    logger.info(
        "处理内部流式 AI 问诊请求: userId=%s sessionType=%s question=%s",
        payload.user_id,
        payload.session_type,
        mask_sensitive_text(payload.question, max_len=24),
    )

    async def _event_stream():
        """
        消费图执行事件并转发白名单 SSE 帧，终态仅发送 result 或 error

        @return 异步 SSE 帧迭代器
        @author xiaoqi
        @date 2026-12-16
        """
        initial_state = _to_graph_state(payload, endpoint_mode="consult")
        initial_state["streaming"] = True
        final_state: dict[str, Any] = {}
        stream = graph.astream(
            initial_state,
            stream_mode=["updates", "custom"],
            version="v2",
        )
        try:
            async for item in stream:
                if await request.is_disconnected():
                    raise asyncio.CancelledError
                item_type = item.get("type") if isinstance(item, dict) else None
                if item_type == "custom":
                    frame = _to_custom_frame(item.get("data"))
                    if frame:
                        yield frame
                elif item_type == "updates":
                    node_updates = item.get("data")
                    if not isinstance(node_updates, dict):
                        continue
                    for node_name, partial in node_updates.items():
                        if node_name == "__interrupt__" or not isinstance(partial, dict):
                            continue
                        final_state.update(partial)
            response = _to_gateway_response(final_state)
            log_rag_trace(final_state)
            yield _sse_frame("result", response.model_dump(by_alias=True))
        except asyncio.CancelledError:
            # 1、下游断开或服务取消时直接向上传播，不得兜底转换为正常回答
            raise
        except StreamGenerationError as exc:
            # 2、正文已发出后的失败只发送终止事件，不伪造成功终态
            yield _sse_frame(
                "error",
                {"code": exc.code, "message": str(exc), "retryable": exc.retryable},
            )
        except Exception as exc:
            # 3、图执行异常统一映射为可重试的上游失败，不暴露内部细节
            logger.warning("内部流式问诊执行异常: %s", exc)
            yield _sse_frame(
                "error",
                {
                    "code": "AI_UPSTREAM_ERROR",
                    "message": "智能分析服务暂不可用，请稍后重试",
                    "retryable": True,
                },
            )
        finally:
            await stream.aclose()

    return StreamingResponse(
        _event_stream(),
        media_type="text/event-stream",
        headers={
            "Cache-Control": "no-cache, no-store, no-transform",
            "X-Accel-Buffering": "no",
        },
    )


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
    log_rag_trace(final_state)
    return _to_gateway_response(final_state)
