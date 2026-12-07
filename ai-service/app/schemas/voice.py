"""
AI 问诊语音转写请求与响应数据模型

@author xiaoqi
@date 2026-12-07
"""

from pydantic import Field

from app.schemas.common import CamelModel


class VoiceTranscribeResponse(CamelModel):
    """
    整段语音转写内部响应模型

    @param text 识别并经过医疗热词纠错后的文本内容
    @param language 识别语言编码（默认 zh）
    @param provider 实际执行识别的服务提供方标识
    @param degraded 是否处于离线模拟降级状态
    @author xiaoqi
    @date 2026-12-07
    """

    text: str = Field(..., description="转写结果文本")
    language: str = Field(default="zh", description="语言编码")
    provider: str = Field(..., description="语音识别服务提供方标识")
    degraded: bool = Field(default=False, description="是否处于离线模拟或降级状态")


class VoiceStreamStartPayload(CamelModel):
    """
    流式语音转写握手 start 控制帧参数模型

    @param type 控制帧类型（固定为 start）
    @param format 音频流编码格式（默认 pcm）
    @param sample_rate 音频采样率（默认 16000Hz）
    @param channels 音频声道数（默认单声道 1）
    @param duration_cap_sec 单次会话最大录制时长秒数（默认 60 秒）
    @author xiaoqi
    @date 2026-12-07
    """

    type: str = Field(default="start", description="控制帧类型")
    format: str = Field(default="pcm", description="音频编码格式")
    sample_rate: int = Field(default=16000, ge=8000, le=48000, description="采样率")
    channels: int = Field(default=1, ge=1, le=2, description="声道数")
    duration_cap_sec: int = Field(default=60, ge=1, le=120, description="单次会话最大时长秒数")
