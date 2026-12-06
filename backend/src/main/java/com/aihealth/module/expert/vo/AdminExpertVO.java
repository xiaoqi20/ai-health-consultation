package com.aihealth.module.expert.vo;

import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.module.expert.entity.ExpertProfile;
import java.math.BigDecimal;
import java.util.List;

/**
 * 管理端在线专家视图对象
 *
 * @param id                专家主键 ID
 * @param name              专家姓名
 * @param avatarUrl         头像地址
 * @param title             专家职称
 * @param department        所属科室
 * @param hospitalName      执业医院名称
 * @param province          所在省份
 * @param city              所在城市
 * @param rating            综合评分
 * @param consultCount      累计问诊量
 * @param specialtyTags     擅长领域标签列表
 * @param bio               个人履历简介
 * @param textConsultPoints 文字咨询单次消耗积分
 * @param voiceEnabled      是否开放语音咨询
 * @param videoEnabled      是否开放视频咨询
 * @param status            接诊状态（ONLINE / OFFLINE / DISABLED）
 * @param createdAt         创建时间（yyyy-MM-dd HH:mm:ss）
 * @param updatedAt         最近更新时间（yyyy-MM-dd HH:mm:ss）
 * @author xiaoqi
 * @date 2026-12-06
 */
public record AdminExpertVO(
        Long id,
        String name,
        String avatarUrl,
        String title,
        String department,
        String hospitalName,
        String province,
        String city,
        BigDecimal rating,
        Integer consultCount,
        List<String> specialtyTags,
        String bio,
        Integer textConsultPoints,
        Boolean voiceEnabled,
        Boolean videoEnabled,
        String status,
        String createdAt,
        String updatedAt
) {

    /**
     * 从在线专家实体与解析后的擅长标签转换为管理端视图对象
     *
     * @param entity        在线专家实体
     * @param specialtyTags 擅长领域标签列表
     * @return 管理端在线专家视图对象
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static AdminExpertVO from(ExpertProfile entity, List<String> specialtyTags) {
        return new AdminExpertVO(
                entity.getId(),
                entity.getName(),
                entity.getAvatarUrl() == null ? "" : entity.getAvatarUrl(),
                entity.getTitle(),
                entity.getDepartment(),
                entity.getHospitalName(),
                entity.getProvince(),
                entity.getCity(),
                entity.getRating() == null ? new BigDecimal("5.00") : entity.getRating(),
                entity.getConsultCount() == null ? 0 : entity.getConsultCount(),
                specialtyTags == null ? List.of() : specialtyTags,
                entity.getBio() == null ? "" : entity.getBio(),
                entity.getTextConsultPoints() == null ? 10 : entity.getTextConsultPoints(),
                Integer.valueOf(1).equals(entity.getVoiceEnabled()),
                Integer.valueOf(1).equals(entity.getVideoEnabled()),
                entity.getStatus(),
                DateTimeUtil.formatDateTime(entity.getCreatedAt()),
                DateTimeUtil.formatDateTime(entity.getUpdatedAt())
        );
    }
}
