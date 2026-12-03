package com.aihealth.module.expert.vo;

/**
 * 专家咨询会话订单视图
 *
 * @param id                 订单主键 ID
 * @param orderNo            咨询业务单号
 * @param expertId           咨询专家主键 ID
 * @param expertName         专家姓名
 * @param expertInitial      专家头像首字占位标识
 * @param expertAvatarUrl    专家头像地址
 * @param expertTitle        专家职称
 * @param expertDepartment   专家所属科室
 * @param expertHospitalName 专家执业医院名称
 * @param consultType        咨询服务形式
 * @param pointsCost         本次咨询消耗积分数
 * @param ledgerId           关联积分流水记录 ID
 * @param status             会话状态编码
 * @param statusLabel        会话状态中文标签
 * @param startedAt          咨询开始时间
 * @param endedAt            咨询结束时间（未结束为空串）
 * @param userPointsBalance  当前用户最新可用积分余额
 * @author xiaoqi
 * @date 2026-12-03
 */
public record ExpertOrderVO(
        Long id,
        String orderNo,
        Long expertId,
        String expertName,
        String expertInitial,
        String expertAvatarUrl,
        String expertTitle,
        String expertDepartment,
        String expertHospitalName,
        String consultType,
        Integer pointsCost,
        Long ledgerId,
        String status,
        String statusLabel,
        String startedAt,
        String endedAt,
        Integer userPointsBalance
) {
}
