package com.aihealth.module.consult.client;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.module.consult.vo.VoiceTranscribeVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * AI 语音整段转写内部网关客户端：仅内存直传至 Python ai-service（不落盘，不记录转写原文日志）
 *
 * @author xiaoqi
 * @date 2026-12-07
 */
@Slf4j
@Component
public class AiVoiceGatewayClient {

    private final RestClient aiServiceRestClient;

    public AiVoiceGatewayClient(@Qualifier("aiServiceRestClient") RestClient aiServiceRestClient) {
        this.aiServiceRestClient = aiServiceRestClient;
    }

    /**
     * 将内存中的音频字节直传至 ai-service 执行整段转文字（异常绝不静默伪造文本）
     *
     * @param audioBytes  音频内存字节数组
     * @param filename    原始文件名（保留扩展名供内部识别格式）
     * @param durationSec 服务端解析出的真实音频时长（秒）
     * @return 语音转写结构化结果
     * @author xiaoqi
     * @date 2026-12-07
     */
    public VoiceTranscribeVO transcribe(byte[] audioBytes, String filename, int durationSec) {
        String safeFilename = (filename == null || filename.isBlank()) ? "voice.wav" : filename.trim();
        ByteArrayResource resource = new ByteArrayResource(audioBytes) {
            @Override
            public String getFilename() {
                return safeFilename;
            }
        };

        MultipartBodyBuilder bodyBuilder = new MultipartBodyBuilder();
        bodyBuilder.part("file", resource).contentType(MediaType.APPLICATION_OCTET_STREAM);
        bodyBuilder.part("language", "zh");

        try {
            InternalTranscribeResponse remote = aiServiceRestClient.post()
                    .uri("/internal/ai/transcribe")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(bodyBuilder.build())
                    .retrieve()
                    .body(InternalTranscribeResponse.class);

            if (remote == null || remote.text() == null) {
                throw new BusinessException(ErrorCode.INTERNAL_ERROR, "语音识别服务暂不可用，请重试或改用文字输入");
            }
            return new VoiceTranscribeVO(
                    remote.text(),
                    durationSec,
                    remote.provider() == null || remote.provider().isBlank() ? "unknown" : remote.provider(),
                    remote.degraded()
            );
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("调用 ai-service 整段语音转写失败，errType={}，bytes={}",
                    ex.getClass().getSimpleName(), audioBytes.length);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "语音识别服务暂不可用，请重试或改用文字输入");
        }
    }

    /**
     * 内部服务整段语音转写响应映射对象
     *
     * @param text     识别文本
     * @param language 语言编码
     * @param provider 服务提供方标识
     * @param degraded 是否处于模拟或降级状态
     * @author xiaoqi
     * @date 2026-12-07
     */
    public record InternalTranscribeResponse(
            String text,
            String language,
            String provider,
            boolean degraded
    ) {
    }
}
