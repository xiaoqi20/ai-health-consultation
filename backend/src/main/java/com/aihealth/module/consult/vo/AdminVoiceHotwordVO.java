package com.aihealth.module.consult.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.consult.entity.AiVoiceHotword;
import java.util.List;

/**
 * 管理端语音医疗热词视图对象
 *
 * @param id        热词主键 ID
 * @param term      标准医学术语
 * @param aliases   常见误识变体词组列表
 * @param category  医学分类编码
 * @param weight    云端热词权重（1~5）
 * @param status    启停状态
 * @param updatedBy 最近维护管理员 ID
 * @param createdAt 创建时间（yyyy-MM-dd HH:mm:ss）
 * @param updatedAt 更新时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-18
 */
public record AdminVoiceHotwordVO(
        Long id,
        String term,
        List<String> aliases,
        String category,
        Integer weight,
        String status,
        Long updatedBy,
        String createdAt,
        String updatedAt
) {

    /**
     * 从热词持久化实体与解析后的变体列表构造管理端视图
     *
     * @param entity  医疗热词持久化实体
     * @param aliases 解析后的常见误识变体列表
     * @return 管理端热词视图对象
     * @author xiaoqi
     * @date 2026-12-18
     */
    public static AdminVoiceHotwordVO from(AiVoiceHotword entity, List<String> aliases) {
        return new AdminVoiceHotwordVO(
                entity.getId(),
                entity.getTerm(),
                aliases == null ? List.of() : aliases,
                entity.getCategory(),
                entity.getWeight() == null ? 4 : entity.getWeight(),
                entity.getStatus(),
                entity.getUpdatedBy(),
                DateTimeUtil.formatDateTime(entity.getCreatedAt()),
                DateTimeUtil.formatDateTime(entity.getUpdatedAt())
        );
    }
}
