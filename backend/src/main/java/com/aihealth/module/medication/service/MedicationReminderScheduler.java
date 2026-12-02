package com.aihealth.module.medication.service;

import com.aihealth.config.AppProperties;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 用药提醒定时扫描任务（单机定时触发并依托底层唯一约束保持幂等）
 *
 * @author xiaoqi
 * @date 2026-12-02
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MedicationReminderScheduler {

    private final MedicationService medicationService;
    private final AppProperties appProperties;

    /**
     * 按固定周期扫描到达当前时间点的用药提醒，防止异常中断定时线程
     *
     * @author xiaoqi
     * @date 2026-12-02
     */
    @Scheduled(fixedDelayString = "${app.medication.remind-scan-interval-ms:60000}")
    public void scanDueMedications() {
        // 1、若配置关闭提醒扫描任务则直接跳过
        if (!appProperties.getMedication().isRemindScanEnabled()) {
            return;
        }

        // 2、执行本分钟窗口的到期扫描，并捕获异常保证下次调度正常进行
        try {
            int count = medicationService.scanAndDispatchDueReminders(LocalDateTime.now());
            if (count > 0) {
                log.info("本次扫描并记录到期用药提醒共 {} 条", count);
            }
        } catch (Exception ex) {
            log.error("执行用药提醒扫描任务失败", ex);
        }
    }
}
