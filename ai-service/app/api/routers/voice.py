"""
内部语音识别路由（仅限携带 X-Internal-Token 的 Java 后端代理调用，音频全程内存流转不落盘）

@author xiaoqi
@date 2026-12-07
"""

from typing import Annotated

from fastapi import APIRouter, Depends, File, Form, UploadFile, WebSocket

from app.api.deps import get_voice_asr_service
from app.core.config import get_settings
from app.core.security import INTERNAL_TOKEN_HEADER, is_valid_internal_token, verify_internal_token
from app.schemas.voice import VoiceTranscribeResponse
from app.services.voice_asr import VoiceAsrService

# 语音识别内部路由组
router = APIRouter(prefix="/internal/ai", tags=["internal-voice"])


@router.websocket("/transcribe/stream")
async def transcribe_voice_stream(websocket: WebSocket) -> None:
    """
    流式语音转写内部 WebSocket 接口（逐帧接收 PCM 音频并实时返回 partial/final/done 事件）

    @param websocket WebSocket 连接对象
    @author xiaoqi
    @date 2026-12-07
    """
    # 1、WebSocket 握手阶段强制校验内部服务共享令牌
    settings = get_settings()
    ok, _, reason = is_valid_internal_token(settings, websocket.headers.get(INTERNAL_TOKEN_HEADER))
    if not ok:
        await websocket.close(code=1008, reason=reason)
        return

    # 2、从应用容器取出语音识别服务并接管双向流会话
    container = getattr(websocket.app.state, "container", None)
    if container is None or getattr(container, "voice_asr_service", None) is None:
        service = VoiceAsrService(settings)
    else:
        service = container.voice_asr_service
    await service.handle_stream(websocket)


@router.post(
    "/transcribe",
    response_model=VoiceTranscribeResponse,
    dependencies=[Depends(verify_internal_token)],
)
async def transcribe_voice_batch(
    voice_asr_service: Annotated[VoiceAsrService, Depends(get_voice_asr_service)],
    file: UploadFile = File(..., description="音频文件（内存读取，不落盘）"),
    language: str = Form(default="zh", description="识别语言编码"),
) -> VoiceTranscribeResponse:
    """
    整段音频转写内部兜底接口（仅在流式不可用或降级时调用）

    @param voice_asr_service 语音识别服务实例
    @param file 上传的音频文件对象
    @param language 识别语言编码（默认 zh）
    @return 结构化转写文本与提供方标识
    @author xiaoqi
    @date 2026-12-07
    """
    audio_bytes = await file.read()
    return await voice_asr_service.transcribe_batch(
        audio_bytes=audio_bytes,
        filename=file.filename,
        language=language,
    )
