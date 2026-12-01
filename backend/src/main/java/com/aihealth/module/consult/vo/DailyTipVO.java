package com.aihealth.module.consult.vo;

import com.aihealth.module.consult.entity.DailyHealthTip;
import lombok.Builder;

/**
 * 每日药物小常识卡片视图
 *
 * @param id      常识主键 ID
 * @param title   常识标题
 * @param content 常识正文
 * @param source  参考来源
 * @author xiaoqi
 * @date 2026-12-01
 */
@Builder
public record DailyTipVO(
        Long id,
        String title,
        String content,
        String source
) {

    /**
     * 从每日小常识实体转换为前端视图（缺省来源自动兜底）
     *
     * @param tip 每日小常识实体
     * @return 每日小常识视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    public static DailyTipVO from(DailyHealthTip tip) {
        if (tip == null) {
            return null;
        }
        String safeSource = (tip.getSource() == null || tip.getSource().isBlank())
                ? "科普资料库（健康参考）"
                : tip.getSource();
        return DailyTipVO.builder()
                .id(tip.getId())
                .title(tip.getTitle())
                .content(tip.getContent())
                .source(safeSource)
                .build();
    }
}
