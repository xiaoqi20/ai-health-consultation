package com.aihealth.module.dashboard.service;

import com.aihealth.module.dashboard.vo.DashboardOverviewVO;

/**
 * 管理端工作台概览统计服务接口
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
public interface DashboardService {

    /**
     * 汇总工作台需要展示的各项运营统计
     *
     * @return 工作台概览统计结果
     * @author xiaoqi
     * @date 2026-12-04
     */
    DashboardOverviewVO getOverview();
}
