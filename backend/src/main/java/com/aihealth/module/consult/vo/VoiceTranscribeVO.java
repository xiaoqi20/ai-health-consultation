package com.aihealth.module.consult.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * AI 问诊语音整段转写结果视图
 *
 * @param text        识别并纠错后的文本内容
 * @param durationSec 音频实际时长（秒）
 * @param provider    实际执行的语音识别提供方标识
 * @param degraded    是否处于离线模拟或降级模式
 * @author xiaoqi
 * @date 2026-12-07
 */
@Schema(description = "AI 问诊语音转写结果")
public record VoiceTranscribeVO(
        String text,
        Integer durationSec,
        String provider,
        boolean degraded
) {
}
