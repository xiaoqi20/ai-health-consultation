package com.aihealth.module.feedback.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.feedback.entity.UserFeedback;
import java.util.List;

/**
 * 管理端用户意见反馈视图对象
 *
 * @param id              反馈主键 ID
 * @param userId          提交反馈的患者用户 ID
 * @param userPhoneMasked 提交者脱敏手机号
 * @param content         反馈正文内容
 * @param contact         可选联系方式
 * @param imageFileIds    关联截图附件 ID 列表
 * @param status          处理状态（PENDING / PROCESSING / RESOLVED）
 * @param adminReply      管理员回复内容
 * @param handledBy       处理管理员 ID（未处理时为 null）
 * @param handledAt       处理时间（yyyy-MM-dd HH:mm:ss，未处理时为 null）
 * @param createdAt       提交时间（yyyy-MM-dd HH:mm:ss）
 * @param updatedAt       更新时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-06
 */
public record AdminFeedbackVO(
        Long id,
        Long userId,
        String userPhoneMasked,
        String content,
        String contact,
        List<Long> imageFileIds,
        String status,
        String adminReply,
        Long handledBy,
        String handledAt,
        String createdAt,
        String updatedAt
) {

    /**
     * 从反馈实体、脱敏手机号与图片附件 ID 列表组装管理端视图对象
     *
     * @param entity          反馈实体
     * @param userPhoneMasked 提交者脱敏手机号
     * @param imageFileIds    关联截图附件 ID 列表
     * @return 管理端用户意见反馈视图对象
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static AdminFeedbackVO from(
            UserFeedback entity,
            String userPhoneMasked,
            List<Long> imageFileIds
    ) {
        return new AdminFeedbackVO(
                entity.getId(),
                entity.getUserId(),
                userPhoneMasked == null ? "" : userPhoneMasked,
                entity.getContent(),
                entity.getContact() == null ? "" : entity.getContact(),
                imageFileIds == null ? List.of() : imageFileIds,
                entity.getStatus(),
                entity.getAdminReply() == null ? "" : entity.getAdminReply(),
                entity.getHandledBy(),
                entity.getHandledAt() == null ? null : DateTimeUtil.formatDateTime(entity.getHandledAt()),
                DateTimeUtil.formatDateTime(entity.getCreatedAt()),
                DateTimeUtil.formatDateTime(entity.getUpdatedAt())
        );
    }
}
