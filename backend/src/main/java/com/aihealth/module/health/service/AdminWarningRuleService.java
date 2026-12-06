package com.aihealth.module.health.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.health.dto.CreateWarningRuleDTO;
import com.aihealth.module.health.dto.UpdateWarningRuleDTO;
import com.aihealth.module.health.vo.HealthWarningRuleVO;

/**
 * 管理端健康预警规则配置业务接口
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
public interface AdminWarningRuleService {

    /**
     * 按关键词、监测指标、风险级别与启停状态分页查询健康预警规则
     *
     * @param keyword    可选查询关键词（匹配规则编码、标题模板或建议模板）
     * @param metricType 可选监测指标类型
     * @param riskLevel  可选风险级别
     * @param status     可选启停状态
     * @param pageNum    当前页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 健康预警规则分页结果
     * @author xiaoqi
     * @date 2026-12-06
     */
    PageVO<HealthWarningRuleVO> pageRules(
            String keyword,
            String metricType,
            String riskLevel,
            String status,
            int pageNum,
            int pageSize
    );

    /**
     * 新增健康预警规则
     *
     * @param adminId 当前管理员 ID
     * @param dto     新增规则参数载荷
     * @return 新建后的健康预警规则视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    HealthWarningRuleVO createRule(Long adminId, CreateWarningRuleDTO dto);

    /**
     * 编辑指定健康预警规则
     *
     * @param adminId 当前管理员 ID
     * @param id      规则主键 ID
     * @param dto     编辑规则参数载荷
     * @return 更新后的健康预警规则视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    HealthWarningRuleVO updateRule(Long adminId, Long id, UpdateWarningRuleDTO dto);

    /**
     * 切换指定健康预警规则的启停状态
     *
     * @param adminId 当前管理员 ID
     * @param id      规则主键 ID
     * @param status  目标启停状态（ENABLED 或 DISABLED）
     * @return 更新后的健康预警规则视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    HealthWarningRuleVO updateStatus(Long adminId, Long id, String status);
}
