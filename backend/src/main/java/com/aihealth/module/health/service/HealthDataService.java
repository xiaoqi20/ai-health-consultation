package com.aihealth.module.health.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.health.dto.CreateHealthMetricDTO;
import com.aihealth.module.health.enums.MetricSourceType;
import com.aihealth.module.health.vo.CreateHealthMetricResultVO;
import com.aihealth.module.health.vo.HealthTrendVO;
import com.aihealth.module.health.vo.HealthWarningDetailVO;
import com.aihealth.module.health.vo.HealthWarningVO;
import com.aihealth.module.health.vo.RealtimeHealthVO;

/**
 * 健康指标数据、趋势分析与预警服务接口
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
public interface HealthDataService {

    /**
     * 获取当前用户的实时健康指标概览与最近测量流水
     *
     * @param currentUserId 当前登录用户 ID
     * @return 实时健康数据视图
     */
    RealtimeHealthVO getRealtimeHealth(Long currentUserId);

    /**
     * 录入一条健康指标测量记录，并按已审核规则实时评估是否触发预警
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           测量数据请求
     * @return 落库记录与可能触发的预警信息
     */
    CreateHealthMetricResultVO createMetricRecord(Long currentUserId, CreateHealthMetricDTO dto);

    /**
     * 供智能设备模块同步一条带设备来源标识的测量记录，并按已审核规则评估预警
     *
     * @param currentUserId 当前登录用户 ID
     * @param deviceId      来源用户设备主键 ID
     * @param dto           测量数据请求
     * @param sourceType    数据来源枚举（为空时默认归类为模拟设备）
     * @return 落库记录与可能触发的预警信息
     * @author xiaoqi
     * @date 2026-12-02
     */
    CreateHealthMetricResultVO recordDeviceMetric(
            Long currentUserId,
            Long deviceId,
            CreateHealthMetricDTO dto,
            MetricSourceType sourceType
    );

    /**
     * 查询当前用户指定指标的真实测量趋势（缺失日期保持为空，不伪造插值）
     *
     * @param currentUserId 当前登录用户 ID
     * @param metricType    指标类型编码
     * @param days          查询天数（7 ~ 90）
     * @return 趋势图视图
     */
    HealthTrendVO getTrend(Long currentUserId, String metricType, int days);

    /**
     * 分页获取当前用户的健康预警列表
     *
     * @param currentUserId 当前登录用户 ID
     * @param pageNum       页码（从 1 开始）
     * @param pageSize      每页条数
     * @param readStatus    可选阅读状态过滤
     * @return 分页预警列表
     */
    PageVO<HealthWarningVO> pageWarnings(Long currentUserId, int pageNum, int pageSize, String readStatus);

    /**
     * 查看预警详情（强校验本人归属，未读状态自动标记为已读）
     *
     * @param currentUserId 当前登录用户 ID
     * @param warningId     预警主键 ID
     * @return 预警详情视图
     */
    HealthWarningDetailVO getWarningDetail(Long currentUserId, Long warningId);

    /**
     * 将当前用户所有未读预警批量标记为已读
     *
     * @param currentUserId 当前登录用户 ID
     */
    void markAllWarningsRead(Long currentUserId);

    /**
     * 获取当前用户最新一条未读预警摘要（无真实未读预警时返回空字符串）
     *
     * @param currentUserId 当前登录用户 ID
     * @return 预警摘要文案
     */
    String getLatestUnreadWarningSummary(Long currentUserId);

    /**
     * 删除指定用户下关联某个监测设备的全部历史健康指标记录
     *
     * @param currentUserId 当前登录用户 ID
     * @param deviceId      来源监测设备 ID
     * @return 实际删除的指标记录条数
     * @author xiaoqi
     * @date 2026-12-02
     */
    int deleteDeviceMetrics(Long currentUserId, Long deviceId);
}
