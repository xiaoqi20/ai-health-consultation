package com.aihealth.module.consult.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 应用启动后将数据库中已启用的医疗热词推送至 ai-service 内存纠错词典
 *
 * @author xiaoqi
 * @date 2026-12-18
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VoiceHotwordBootstrapRunner implements ApplicationRunner {

    private final AdminVoiceHotwordService adminVoiceHotwordService;

    /**
     * 启动完成后触发一次热词词典全量刷新（失败仅告警，不阻断应用启动）
     *
     * @param args 应用启动参数
     * @author xiaoqi
     * @date 2026-12-18
     */
    @Override
    public void run(ApplicationArguments args) {
        try {
            adminVoiceHotwordService.refreshCorrectionDictionary();
            log.info("已完成启动时语音热词纠错词典刷新推送");
        } catch (Exception ex) {
            log.warn("启动时刷新语音热词纠错词典失败，将在下次热词变更时重试，原因={}", ex.getMessage());
        }
    }
}
