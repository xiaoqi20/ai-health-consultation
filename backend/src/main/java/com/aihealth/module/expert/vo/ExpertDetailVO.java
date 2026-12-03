package com.aihealth.module.expert.vo;

import java.math.BigDecimal;
import java.util.List;

/**
 * 在线专家详情页面视图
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
 * @param rating            综合评分
 * @param consultCount      累计问诊量数值
 * @param consultCountText  累计问诊量友好展示文案
 * @param specialtyTags     擅长领域标签列表
 * @param bio               专家履历与个人简介（无简介时返回空串由前端占位）
 * @param textConsultPoints 文字咨询每次消耗积分
 * @param voiceEnabled      是否已开放语音咨询
 * @param videoEnabled      是否已开放视频咨询
 * @param status            专家当前在线状态
 * @param userPointsBalance 当前登录用户可用积分余额
 * @param activeOrderId     若当前用户与该专家存在进行中会话则为对应订单 ID，否则为空
 * @param serviceRules      发起咨询前展示的服务规则说明列表
 * @param voiceVideoNotice  语音与视频咨询开放状态说明
 * @author xiaoqi
 * @date 2026-12-03
 */
public record ExpertDetailVO(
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
        String bio,
        Integer textConsultPoints,
        Boolean voiceEnabled,
        Boolean videoEnabled,
        String status,
        Integer userPointsBalance,
        Long activeOrderId,
        List<String> serviceRules,
        String voiceVideoNotice
) {
}
