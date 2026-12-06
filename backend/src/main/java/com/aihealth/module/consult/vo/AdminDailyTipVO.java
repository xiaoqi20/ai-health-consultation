package com.aihealth.module.consult.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.consult.entity.DailyHealthTip;
import java.time.format.DateTimeFormatter;

/**
 * 管理端每日小常识与推荐提问视图对象
 *
 * @param id          内容主键 ID
 * @param tipType     内容类型（DAILY_TIP 或 QUICK_PROMPT）
 * @param title       标题或推荐提问文案
 * @param content     科普正文内容或提问引导说明
 * @param source      内容出处说明
 * @param publishDate 指定展示日期（yyyy-MM-dd，未设置时为 null）
 * @param sortOrder   展示排序权重（越小越靠前）
 * @param status      启停状态（ENABLED 或 DISABLED）
 * @param createdBy   维护管理员 ID
 * @param createdAt   创建时间（yyyy-MM-dd HH:mm:ss）
 * @param updatedAt   最近更新时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-06
 */
public record AdminDailyTipVO(
        Long id,
        String tipType,
        String title,
        String content,
        String source,
        String publishDate,
        Integer sortOrder,
        String status,
        Long createdBy,
        String createdAt,
        String updatedAt
) {

    /**
     * 从运营内容实体转换为管理端视图对象
     *
     * @param entity 每日小常识或推荐提问持久化实体
     * @return 管理端运营内容视图对象
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static AdminDailyTipVO from(DailyHealthTip entity) {
        String formattedDate = entity.getPublishDate() == null
                ? null
                : entity.getPublishDate().format(DateTimeFormatter.ISO_LOCAL_DATE);
        return new AdminDailyTipVO(
                entity.getId(),
                entity.getTipType(),
                entity.getTitle(),
                entity.getContent(),
                entity.getSource() == null ? "" : entity.getSource(),
                formattedDate,
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                entity.getStatus(),
                entity.getCreatedBy(),
                DateTimeUtil.formatDateTime(entity.getCreatedAt()),
                DateTimeUtil.formatDateTime(entity.getUpdatedAt())
        );
    }
}
