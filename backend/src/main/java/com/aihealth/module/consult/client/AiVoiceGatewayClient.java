package com.aihealth.module.consult.client;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.module.consult.vo.VoiceTranscribeVO;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * AI 语音内部网关客户端：仅内存直传转写音频与语音热词同步请求至 Python ai-service（不落盘，不记录转写原文日志）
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
     * 刷新 ai-service 内存热词纠错词典（按全量启用热词覆盖，并同步当前云端热词表标识）
     *
     * @param hotwords     已启用的医疗热词条目列表
     * @param vocabularyId 当前云端热词表标识（可为空）
     * @return 内存热词词典刷新结果
     * @author xiaoqi
     * @date 2026-12-18
     */
    public HotwordReloadResponse reloadHotwords(List<HotwordPayload> hotwords, String vocabularyId) {
        try {
            HotwordReloadResponse response = aiServiceRestClient.post()
                    .uri("/internal/ai/voice/hotwords/reload")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new HotwordReloadRequest(hotwords, vocabularyId))
                    .retrieve()
                    .body(HotwordReloadResponse.class);
            if (response == null) {
                throw new BusinessException(ErrorCode.INTERNAL_ERROR, "语音热词词典刷新服务未返回结果");
            }
            return response;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("调用 ai-service 刷新语音热词词典失败，errType={}", ex.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "语音热词词典刷新服务暂不可用");
        }
    }

    /**
     * 请求 ai-service 将已启用医疗热词同步至百炼云端热词表
     *
     * @param hotwords     已启用的医疗热词条目列表
     * @param vocabularyId 已持久化的云端热词表标识（可为空）
     * @return 云端热词表同步结果
     * @author xiaoqi
     * @date 2026-12-18
     */
    public HotwordSyncResponse syncHotwords(List<HotwordPayload> hotwords, String vocabularyId) {
        try {
            HotwordSyncResponse response = aiServiceRestClient.post()
                    .uri("/internal/ai/voice/hotwords/sync")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new HotwordSyncRequest(hotwords, vocabularyId))
                    .retrieve()
                    .body(HotwordSyncResponse.class);
            if (response == null) {
                throw new BusinessException(ErrorCode.INTERNAL_ERROR, "语音热词同步服务未返回结果");
            }
            return response;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("调用 ai-service 同步云端语音热词表失败，errType={}", ex.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "语音热词同步服务暂不可用");
        }
    }

    /**
     * 医疗热词内部传输条目
     *
     * @param term     标准医学术语
     * @param aliases  常见误识变体词组列表
     * @param category 医学分类编码
     * @param weight   云端热词权重（1~5）
     * @author xiaoqi
     * @date 2026-12-18
     */
    public record HotwordPayload(String term, List<String> aliases, String category, int weight) {
    }

    /**
     * 刷新内存热词词典请求体
     *
     * @param hotwords     已启用的医疗热词条目列表
     * @param vocabularyId 当前云端热词表标识
     * @author xiaoqi
     * @date 2026-12-18
     */
    public record HotwordReloadRequest(List<HotwordPayload> hotwords, String vocabularyId) {
    }

    /**
     * 刷新内存热词词典响应映射对象
     *
     * @param applied      生效的热词条数
     * @param aliasCount   生效的误识变体规则条数
     * @param vocabularyId 当前云端热词表标识
     * @author xiaoqi
     * @date 2026-12-18
     */
    public record HotwordReloadResponse(Integer applied, Integer aliasCount, String vocabularyId) {
    }

    /**
     * 同步云端热词表请求体
     *
     * @param hotwords     已启用的医疗热词条目列表
     * @param vocabularyId 已持久化的云端热词表标识
     * @author xiaoqi
     * @date 2026-12-18
     */
    public record HotwordSyncRequest(List<HotwordPayload> hotwords, String vocabularyId) {
    }

    /**
     * 同步云端热词表响应映射对象
     *
     * @param synced       是否同步成功
     * @param vocabularyId 云端热词表标识
     * @param provider     服务提供方标识
     * @param message      同步结果说明
     * @param count        本次同步的热词条数
     * @param degraded     是否处于未同步或降级状态
     * @author xiaoqi
     * @date 2026-12-18
     */
    public record HotwordSyncResponse(
            Boolean synced,
            String vocabularyId,
            String provider,
            String message,
            Integer count,
            Boolean degraded
    ) {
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
