package com.aihealth.module.dashboard.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.aihealth.module.dashboard.mapper.DashboardStatMapper;
import com.aihealth.module.dashboard.service.impl.DashboardServiceImpl;
import com.aihealth.module.dashboard.vo.DashboardOverviewVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 工作台概览统计服务单元测试
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
class DashboardServiceImplTest {

    @Mock
    private DashboardStatMapper dashboardStatMapper;

    @Test
    @DisplayName("汇总统计应按业务域分别取数并组装成概览结果")
    void shouldAggregateDashboardOverview() {
        when(dashboardStatMapper.countUsers()).thenReturn(100L);
        when(dashboardStatMapper.countConsultSessions()).thenReturn(200L);
        when(dashboardStatMapper.countPendingFeedbacks()).thenReturn(3L);
        when(dashboardStatMapper.countIndexedKnowledgeDocs()).thenReturn(4L);
        when(dashboardStatMapper.countKnowledgeDocs()).thenReturn(5L);
        when(dashboardStatMapper.countOnlineExperts()).thenReturn(6L);
        when(dashboardStatMapper.countEnabledHospitals()).thenReturn(7L);
        when(dashboardStatMapper.countEnabledWarningRules()).thenReturn(8L);

        DashboardOverviewVO overview = new DashboardServiceImpl(dashboardStatMapper).getOverview();

        assertThat(overview.totalUsers()).isEqualTo(100L);
        assertThat(overview.totalConsultSessions()).isEqualTo(200L);
        assertThat(overview.pendingFeedbackCount()).isEqualTo(3L);
        assertThat(overview.indexedKnowledgeCount()).isEqualTo(4L);
        assertThat(overview.totalKnowledgeCount()).isEqualTo(5L);
        assertThat(overview.onlineExpertCount()).isEqualTo(6L);
        assertThat(overview.enabledHospitalCount()).isEqualTo(7L);
        assertThat(overview.enabledRuleCount()).isEqualTo(8L);
    }
}
