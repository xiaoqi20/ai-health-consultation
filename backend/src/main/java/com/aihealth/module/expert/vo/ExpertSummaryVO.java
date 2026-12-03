package com.aihealth.module.expert.vo;

import java.math.BigDecimal;
import java.util.List;

/**
 * 在线专家列表摘要视图
 *
 * @param id                专家主键 ID
 * @param name              专家姓名
 * @param initial           姓名首字母或首字占位标识
 * @param avatarUrl         专家头像地址
 * @param title             专家职称
 * @param department        所属科室
 * @param hospitalName      执业医院名称
 * @param province          所在省份
 * @param city              所在城市
 * @param rating            综合评分（0.00 至 5.00）
 * @param consultCount      累计问诊量数值
 * @param consultCountText  累计问诊量友好展示文案
 * @param specialtyTags     擅长领域标签列表
 * @param textConsultPoints 文字咨询每次消耗积分
 * @param voiceEnabled      是否已开放语音咨询
 * @param videoEnabled      是否已开放视频咨询
 * @param status            专家当前在线状态
 * @author xiaoqi
 * @date 2026-12-03
 */
public record ExpertSummaryVO(
        Long id,
        String name,
        String initial,
        String avatarUrl,
        String title,
        String department,
        String hospitalName,
        String province,
        String city,
        BigDecimal rating,
        Integer consultCount,
        String consultCountText,
        List<String> specialtyTags,
        Integer textConsultPoints,
        Boolean voiceEnabled,
        Boolean videoEnabled,
        String status
) {
}
