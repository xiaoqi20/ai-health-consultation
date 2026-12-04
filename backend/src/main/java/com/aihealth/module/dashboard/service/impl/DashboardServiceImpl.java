package com.aihealth.module.dashboard.service.impl;

import com.aihealth.module.dashboard.mapper.DashboardStatMapper;
import com.aihealth.module.dashboard.service.DashboardService;
import com.aihealth.module.dashboard.vo.DashboardOverviewVO;
import org.springframework.stereotype.Service;

/**
 * 管理端工作台概览统计服务实现
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
@Service
public class DashboardServiceImpl implements DashboardService {

    private final DashboardStatMapper dashboardStatMapper;

    public DashboardServiceImpl(DashboardStatMapper dashboardStatMapper) {
        this.dashboardStatMapper = dashboardStatMapper;
    }

    /**
     * 依次汇总用户、问诊、反馈、知识库、专家、医院与预警规则的数量
     *
     * @return 工作台概览统计结果
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Override
    public DashboardOverviewVO getOverview() {
        // 1、分别统计各业务域的只读数量指标
        long totalUsers = dashboardStatMapper.countUsers();
        long totalConsultSessions = dashboardStatMapper.countConsultSessions();
        long pendingFeedbackCount = dashboardStatMapper.countPendingFeedbacks();
        long indexedKnowledgeCount = dashboardStatMapper.countIndexedKnowledgeDocs();
        long totalKnowledgeCount = dashboardStatMapper.countKnowledgeDocs();
        long onlineExpertCount = dashboardStatMapper.countOnlineExperts();
        long enabledHospitalCount = dashboardStatMapper.countEnabledHospitals();
        long enabledRuleCount = dashboardStatMapper.countEnabledWarningRules();
        // 2、组装成工作台统一的概览结构返回
        return new DashboardOverviewVO(
                totalUsers,
                totalConsultSessions,
                pendingFeedbackCount,
                indexedKnowledgeCount,
                totalKnowledgeCount,
                onlineExpertCount,
                enabledHospitalCount,
                enabledRuleCount
        );
    }
}
