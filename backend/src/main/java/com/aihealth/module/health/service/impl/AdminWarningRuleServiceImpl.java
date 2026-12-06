package com.aihealth.module.health.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.health.dto.CreateWarningRuleDTO;
import com.aihealth.module.health.dto.UpdateWarningRuleDTO;
import com.aihealth.module.health.dto.WarningConditionExprDTO;
import com.aihealth.module.health.entity.HealthWarningRule;
import com.aihealth.module.health.enums.HealthMetricType;
import com.aihealth.module.health.enums.RuleStatus;
import com.aihealth.module.health.enums.WarningRiskLevel;
import com.aihealth.module.health.mapper.HealthWarningRuleMapper;
import com.aihealth.module.health.service.AdminWarningRuleService;
import com.aihealth.module.health.vo.HealthWarningRuleVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * 管理端健康预警规则配置业务实现（负责规则检索、阈值区间校验与启停管理）
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminWarningRuleServiceImpl implements AdminWarningRuleService {

    /** 默认规则版本号 */
    private static final String DEFAULT_VERSION = "v1.0";

    private final HealthWarningRuleMapper warningRuleMapper;
    private final ObjectMapper objectMapper;

    /**
     * 按关键词、监测指标、风险级别与启停状态分页查询健康预警规则
     *
     * @param keyword    可选查询关键词
     * @param metricType 可选监测指标类型
     * @param riskLevel  可选风险级别
     * @param status     可选启停状态
     * @param pageNum    当前页码
     * @param pageSize   每页条数
     * @return 健康预警规则分页结果
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public PageVO<HealthWarningRuleVO> pageRules(
            String keyword,
            String metricType,
            String riskLevel,
            String status,
            int pageNum,
            int pageSize
    ) {
        // 1、规范化分页参数并校验可选筛选枚举
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(100, Math.max(1, pageSize));

        String validMetricType = (metricType != null && !metricType.isBlank())
                ? HealthMetricType.fromCode(metricType).name()
                : null;
        String validRiskLevel = (riskLevel != null && !riskLevel.isBlank())
                ? WarningRiskLevel.fromCodeOrThrow(riskLevel).name()
                : null;
        String validStatus = (status != null && !status.isBlank())
                ? RuleStatus.fromCodeOrThrow(status).getCode()
                : null;

        // 2、构造分页查询条件，按更新时间与主键倒序排列
        LambdaQueryWrapper<HealthWarningRule> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String trimmedKeyword = keyword.trim();
            wrapper.and(q -> q.like(HealthWarningRule::getRuleCode, trimmedKeyword)
                    .or()
                    .like(HealthWarningRule::getTitleTemplate, trimmedKeyword)
                    .or()
                    .like(HealthWarningRule::getAdviceTemplate, trimmedKeyword));
        }
        if (validMetricType != null) {
            wrapper.eq(HealthWarningRule::getMetricType, validMetricType);
        }
        if (validRiskLevel != null) {
            wrapper.eq(HealthWarningRule::getRiskLevel, validRiskLevel);
        }
        if (validStatus != null) {
            wrapper.eq(HealthWarningRule::getStatus, validStatus);
        }
        wrapper.orderByDesc(HealthWarningRule::getUpdatedAt, HealthWarningRule::getId);

        // 3、执行分页并将条件 JSON 反序列化为结构化视图对象
        Page<HealthWarningRule> page = warningRuleMapper.selectPage(
                new Page<>(safePageNum, safePageSize),
                wrapper
        );
        List<HealthWarningRuleVO> list = page.getRecords().stream()
                .map(rule -> HealthWarningRuleVO.from(rule, parseConditionExpr(rule.getConditionExpr())))
                .toList();
        return new PageVO<>(list, page.getTotal(), page.getCurrent(), page.getSize());
    }

    /**
     * 新增健康预警规则（含规则编码查重与阈值合法性校验）
     *
     * @param adminId 当前管理员 ID
     * @param dto     新增规则参数载荷
     * @return 新建后的健康预警规则视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public HealthWarningRuleVO createRule(Long adminId, CreateWarningRuleDTO dto) {
        // 1、规范化规则编码并校验唯一性
        String normalizedCode = dto.getRuleCode().trim().toUpperCase(Locale.ROOT);
        Long duplicateCount = warningRuleMapper.selectCount(
                new LambdaQueryWrapper<HealthWarningRule>()
                        .eq(HealthWarningRule::getRuleCode, normalizedCode)
        );
        if (duplicateCount != null && duplicateCount > 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "规则编码已存在：" + normalizedCode);
        }

        // 2、校验指标、风险级别、启停状态及阈值条件范围
        HealthMetricType metricType = HealthMetricType.fromCode(dto.getMetricType());
        WarningRiskLevel riskLevel = WarningRiskLevel.fromCodeOrThrow(dto.getRiskLevel());
        RuleStatus ruleStatus = RuleStatus.fromCodeOrDefault(dto.getStatus(), RuleStatus.ENABLED);
        WarningConditionExprDTO normalizedCondition = validateAndNormalizeCondition(metricType, dto.getConditionExpr());
        String conditionJson = serializeConditionExpr(normalizedCondition);

        // 3、组装实体并落库保存
        LocalDateTime now = LocalDateTime.now();
        HealthWarningRule rule = HealthWarningRule.builder()
                .ruleCode(normalizedCode)
                .metricType(metricType.name())
                .riskLevel(riskLevel.name())
                .conditionExpr(conditionJson)
                .titleTemplate(dto.getTitleTemplate().trim())
                .adviceTemplate(dto.getAdviceTemplate().trim())
                .version(normalizeVersion(dto.getVersion()))
                .status(ruleStatus.getCode())
                .reviewedBy(adminId)
                .effectiveAt(ruleStatus == RuleStatus.ENABLED ? now : null)
                .createdAt(now)
                .updatedAt(now)
                .build();
        warningRuleMapper.insert(rule);
        return HealthWarningRuleVO.from(rule, normalizedCondition);
    }

    /**
     * 编辑指定健康预警规则配置与阈值条件
     *
     * @param adminId 当前管理员 ID
     * @param id      规则主键 ID
     * @param dto     编辑规则参数载荷
     * @return 更新后的健康预警规则视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public HealthWarningRuleVO updateRule(Long adminId, Long id, UpdateWarningRuleDTO dto) {
        // 1、确认目标规则存在
        HealthWarningRule existing = requireRule(id);

        // 2、校验指标、风险级别、启停状态与阈值范围
        HealthMetricType metricType = HealthMetricType.fromCode(dto.getMetricType());
        WarningRiskLevel riskLevel = WarningRiskLevel.fromCodeOrThrow(dto.getRiskLevel());
        RuleStatus ruleStatus = RuleStatus.fromCodeOrDefault(
                dto.getStatus(),
                RuleStatus.fromCodeOrThrow(existing.getStatus())
        );
        WarningConditionExprDTO normalizedCondition = validateAndNormalizeCondition(metricType, dto.getConditionExpr());
        String conditionJson = serializeConditionExpr(normalizedCondition);

        // 3、更新属性、审校人及生效时间并持久化
        LocalDateTime now = LocalDateTime.now();
        existing.setMetricType(metricType.name());
        existing.setRiskLevel(riskLevel.name());
        existing.setConditionExpr(conditionJson);
        existing.setTitleTemplate(dto.getTitleTemplate().trim());
        existing.setAdviceTemplate(dto.getAdviceTemplate().trim());
        existing.setVersion(normalizeVersion(dto.getVersion()));
        existing.setStatus(ruleStatus.getCode());
        existing.setReviewedBy(adminId);
        if (ruleStatus == RuleStatus.ENABLED && existing.getEffectiveAt() == null) {
            existing.setEffectiveAt(now);
        }
        existing.setUpdatedAt(now);
        warningRuleMapper.updateById(existing);
        return HealthWarningRuleVO.from(existing, normalizedCondition);
    }

    /**
     * 切换指定健康预警规则启停状态
     *
     * @param adminId 当前管理员 ID
     * @param id      规则主键 ID
     * @param status  目标启停状态编码
     * @return 更新后的健康预警规则视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public HealthWarningRuleVO updateStatus(Long adminId, Long id, String status) {
        // 1、校验规则记录存在性与目标状态合法性
        HealthWarningRule existing = requireRule(id);
        RuleStatus targetStatus = RuleStatus.fromCodeOrThrow(status);

        // 2、更新状态与审核信息并落库
        LocalDateTime now = LocalDateTime.now();
        existing.setStatus(targetStatus.getCode());
        existing.setReviewedBy(adminId);
        if (targetStatus == RuleStatus.ENABLED && existing.getEffectiveAt() == null) {
            existing.setEffectiveAt(now);
        }
        existing.setUpdatedAt(now);
        warningRuleMapper.updateById(existing);
        return HealthWarningRuleVO.from(existing, parseConditionExpr(existing.getConditionExpr()));
    }

    /**
     * 根据主键查询规则，不存在时抛出未找到异常
     *
     * @param id 规则主键 ID
     * @return 健康预警规则实体
     * @author xiaoqi
     * @date 2026-12-06
     */
    private HealthWarningRule requireRule(Long id) {
        HealthWarningRule rule = warningRuleMapper.selectById(id);
        if (rule == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "健康预警规则不存在");
        }
        return rule;
    }

    /**
     * 校验主/副阈值数量、生理合理范围与多条件逻辑组合并返回规范化表达式对象
     *
     * @param metricType 适用监测指标枚举
     * @param expr       待校验的阈值条件表达式
     * @return 规范化后的阈值条件表达式对象
     * @author xiaoqi
     * @date 2026-12-06
     */
    private WarningConditionExprDTO validateAndNormalizeCondition(
            HealthMetricType metricType,
            WarningConditionExprDTO expr
    ) {
        if (expr == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "触发条件表达式不能为空");
        }

        // 1、统计并校验主指标阈值（必须恰好配置 1 项且在合理区间内）
        List<BigDecimal> primaryValues = collectNonNull(
                expr.getPrimaryGte(),
                expr.getPrimaryGt(),
                expr.getPrimaryLte(),
                expr.getPrimaryLt()
        );
        if (primaryValues.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请至少配置一项主指标触发阈值");
        }
        if (primaryValues.size() > 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "主指标仅允许配置单一比较条件");
        }
        validateRange(
                metricType.getLabel() + "主指标阈值",
                primaryValues.get(0),
                metricType.getMinPrimary(),
                metricType.getMaxPrimary()
        );

        // 2、统计并校验副指标阈值（仅双值指标允许配置，且至多配置 1 项）
        List<BigDecimal> secondaryValues = collectNonNull(
                expr.getSecondaryGte(),
                expr.getSecondaryGt(),
                expr.getSecondaryLte(),
                expr.getSecondaryLt()
        );
        if (!metricType.isDualValue() && !secondaryValues.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, metricType.getLabel() + "不支持配置副指标触发条件");
        }
        if (secondaryValues.size() > 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "副指标仅允许配置单一比较条件");
        }

        String normalizedLogic = null;
        if (!secondaryValues.isEmpty()) {
            validateRange(
                    metricType.getLabel() + "副指标阈值",
                    secondaryValues.get(0),
                    metricType.getMinSecondary(),
                    metricType.getMaxSecondary()
            );
            String rawLogic = expr.getLogic();
            if (rawLogic == null || rawLogic.isBlank()) {
                normalizedLogic = "OR";
            } else {
                String candidate = rawLogic.trim().toUpperCase(Locale.ROOT);
                if (!"AND".equals(candidate) && !"OR".equals(candidate)) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "条件组合逻辑仅支持 AND 或 OR");
                }
                normalizedLogic = candidate;
            }
        }

        // 3、重建干净规范化的条件表达式对象
        WarningConditionExprDTO normalized = new WarningConditionExprDTO();
        normalized.setPrimaryGte(expr.getPrimaryGte());
        normalized.setPrimaryGt(expr.getPrimaryGt());
        normalized.setPrimaryLte(expr.getPrimaryLte());
        normalized.setPrimaryLt(expr.getPrimaryLt());
        normalized.setSecondaryGte(expr.getSecondaryGte());
        normalized.setSecondaryGt(expr.getSecondaryGt());
        normalized.setSecondaryLte(expr.getSecondaryLte());
        normalized.setSecondaryLt(expr.getSecondaryLt());
        normalized.setLogic(normalizedLogic);
        return normalized;
    }

    /**
     * 收集多个可空数值中的非空元素
     *
     * @param values 数值可变参数
     * @return 非空数值列表
     * @author xiaoqi
     * @date 2026-12-06
     */
    private List<BigDecimal> collectNonNull(BigDecimal... values) {
        return java.util.Arrays.stream(values)
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    /**
     * 校验阈值数值是否在指标生理合理区间内
     *
     * @param fieldLabel 指标阈值业务名称
     * @param value      待校验数值
     * @param min        允许最小值
     * @param max        允许最大值
     * @author xiaoqi
     * @date 2026-12-06
     */
    private void validateRange(String fieldLabel, BigDecimal value, BigDecimal min, BigDecimal max) {
        if (min != null && value.compareTo(min) < 0) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    fieldLabel + "不能低于 " + min.stripTrailingZeros().toPlainString()
            );
        }
        if (max != null && value.compareTo(max) > 0) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    fieldLabel + "不能高于 " + max.stripTrailingZeros().toPlainString()
            );
        }
    }

    /**
     * 将结构化阈值条件对象序列化为 JSON 文本
     *
     * @param condition 阈值条件表达式对象
     * @return 序列化后的 JSON 字符串
     * @author xiaoqi
     * @date 2026-12-06
     */
    private String serializeConditionExpr(WarningConditionExprDTO condition) {
        try {
            return objectMapper.writeValueAsString(condition);
        } catch (Exception ex) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "触发条件表达式序列化失败");
        }
    }

    /**
     * 将存储的 JSON 字符串解析为结构化阈值条件对象，异常时安全降级为空对象
     *
     * @param conditionJson 条件表达式 JSON 字符串
     * @return 结构化阈值条件对象
     * @author xiaoqi
     * @date 2026-12-06
     */
    private WarningConditionExprDTO parseConditionExpr(String conditionJson) {
        if (conditionJson == null || conditionJson.isBlank()) {
            return new WarningConditionExprDTO();
        }
        try {
            WarningConditionExprDTO parsed = objectMapper.readValue(conditionJson, WarningConditionExprDTO.class);
            return parsed == null ? new WarningConditionExprDTO() : parsed;
        } catch (Exception ex) {
            log.warn("解析健康预警条件表达式失败，已降级为空表达式，内容长度={}", conditionJson.length());
            return new WarningConditionExprDTO();
        }
    }

    /**
     * 规范化规则版本号，空白时回退默认值 v1.0
     *
     * @param version 原始版本号
     * @return 规范化后的版本号
     * @author xiaoqi
     * @date 2026-12-06
     */
    private String normalizeVersion(String version) {
        return (version == null || version.isBlank()) ? DEFAULT_VERSION : version.trim();
    }
}
