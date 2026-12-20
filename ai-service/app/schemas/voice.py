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


class VoiceHotwordItem(CamelModel):
    """
    医疗热词条目内部传输模型

    @param term 标准医学术语
    @param aliases 常见误识变体词组列表
    @param category 医学分类编码（药品 / 症状 / 检查 / 科室）
    @param weight 云端热词权重（1~5）
    @author xiaoqi
    @date 2026-12-18
    """

    term: str = Field(..., min_length=1, max_length=64, description="标准医学术语")
    aliases: list[str] = Field(default_factory=list, description="常见误识变体词组列表")
    category: str = Field(default="SYMPTOM", description="医学分类编码")
    weight: int = Field(default=4, ge=1, le=5, description="云端热词权重")


class VoiceHotwordReloadRequest(CamelModel):
    """
    刷新内存热词纠错词典请求模型

    @param hotwords 已启用的医疗热词条目列表
    @param vocabulary_id 当前云端热词表标识（可选，用于同步动态标识）
    @author xiaoqi
    @date 2026-12-18
    """

    hotwords: list[VoiceHotwordItem] = Field(default_factory=list, description="已启用的医疗热词列表")
    vocabulary_id: str | None = Field(default=None, description="当前云端热词表标识")


class VoiceHotwordReloadResponse(CamelModel):
    """
    刷新内存热词纠错词典响应模型

    @param applied 生效的标准医学术语条数
    @param alias_count 生效的误识变体纠错规则条数
    @param vocabulary_id 当前生效的云端热词表标识
    @param provider 生效方式标识
    @author xiaoqi
    @date 2026-12-18
    """

    applied: int = Field(..., description="生效热词条数")
    alias_count: int = Field(default=0, description="生效误识变体规则条数")
    vocabulary_id: str | None = Field(default=None, description="云端热词表标识")
    provider: str = Field(default="memory", description="生效方式标识")


class VoiceHotwordSyncRequest(CamelModel):
    """
    同步百炼云端热词表请求模型

    @param hotwords 已启用的医疗热词条目列表
    @param vocabulary_id 已持久化的云端热词表标识（可选）
    @author xiaoqi
    @date 2026-12-18
    """

    hotwords: list[VoiceHotwordItem] = Field(default_factory=list, description="已启用的医疗热词列表")
    vocabulary_id: str | None = Field(default=None, description="云端热词表标识")


class VoiceHotwordSyncResponse(CamelModel):
    """
    同步百炼云端热词表响应模型

    @param synced 是否已完成云端热词表同步
    @param vocabulary_id 当前云端热词表标识
    @param provider 实际执行同步的提供方标识
    @param message 面向管理端的同步结果说明
    @param count 本次同步的热词数量
    @param degraded 是否处于未同步或降级状态
    @author xiaoqi
    @date 2026-12-18
    """

    synced: bool = Field(..., description="是否同步成功")
    vocabulary_id: str | None = Field(default=None, description="云端热词表标识")
    provider: str = Field(..., description="同步提供方标识")
    message: str = Field(..., description="同步结果说明")
    count: int = Field(default=0, description="本次同步热词数量")
    degraded: bool = Field(default=False, description="是否处于降级状态")
