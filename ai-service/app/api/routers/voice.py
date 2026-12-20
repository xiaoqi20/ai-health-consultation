"""
内部语音识别与语音热词路由（仅限携带 X-Internal-Token 的 Java 后端代理调用，音频全程内存流转不落盘）

@author xiaoqi
@date 2026-12-07
"""

from typing import Annotated

from fastapi import APIRouter, Depends, File, Form, UploadFile, WebSocket

from app.api.deps import get_voice_asr_service, get_voice_hotword_service
from app.core.config import get_settings
from app.core.security import INTERNAL_TOKEN_HEADER, is_valid_internal_token, verify_internal_token
from app.schemas.voice import (
    VoiceHotwordReloadRequest,
    VoiceHotwordReloadResponse,
    VoiceHotwordSyncRequest,
    VoiceHotwordSyncResponse,
    VoiceTranscribeResponse,
)
from app.services.voice_asr import VoiceAsrService
from app.services.voice_hotwords import VoiceHotwordService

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


@router.post(
    "/voice/hotwords/reload",
    response_model=VoiceHotwordReloadResponse,
    dependencies=[Depends(verify_internal_token)],
)
async def reload_voice_hotwords(
    payload: VoiceHotwordReloadRequest,
    voice_hotword_service: Annotated[VoiceHotwordService, Depends(get_voice_hotword_service)],
) -> VoiceHotwordReloadResponse:
    """
    刷新语音医疗热词内存纠错词典（mock 模式或未同步云端热词时即时生效）

    @param payload 已启用医疗热词列表与当前云端热词表标识
    @param voice_hotword_service 语音医疗热词服务实例
    @return 内存热词词典生效摘要
    @author xiaoqi
    @date 2026-12-18
    """
    applied, alias_count = voice_hotword_service.replace_hotwords(payload.hotwords, payload.vocabulary_id)
    return VoiceHotwordReloadResponse(
        applied=applied,
        alias_count=alias_count,
        vocabulary_id=voice_hotword_service.vocabulary_id or None,
        provider="memory",
    )


@router.post(
    "/voice/hotwords/sync",
    response_model=VoiceHotwordSyncResponse,
    dependencies=[Depends(verify_internal_token)],
)
async def sync_voice_hotwords(
    payload: VoiceHotwordSyncRequest,
    voice_hotword_service: Annotated[VoiceHotwordService, Depends(get_voice_hotword_service)],
) -> VoiceHotwordSyncResponse:
    """
    将已启用医疗热词同步至百炼云端热词表并回传云端热词表标识

    @param payload 已启用医疗热词列表与已持久化的云端热词表标识
    @param voice_hotword_service 语音医疗热词服务实例
    @return 云端热词表同步结果
    @author xiaoqi
    @date 2026-12-18
    """
    return await voice_hotword_service.sync_vocabulary(payload.hotwords, payload.vocabulary_id)
