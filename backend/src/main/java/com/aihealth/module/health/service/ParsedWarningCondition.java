package com.aihealth.module.health.service;

import com.aihealth.module.health.dto.WarningConditionExprDTO;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.ObjectMapper;

/**
 * 不可变健康预警阈值条件对象（加载缓存时一次性反序列化，避免每次评估或翻页重复解析 JSON）
 *
 * @param primaryGte   主指标大于等于阈值
 * @param primaryGt    主指标大于阈值
 * @param primaryLte   主指标小于等于阈值
 * @param primaryLt    主指标小于阈值
 * @param secondaryGte 副指标大于等于阈值
 * @param secondaryGt  副指标大于阈值
 * @param secondaryLte 副指标小于等于阈值
 * @param secondaryLt  副指标小于阈值
 * @param logic        多条件组合逻辑关系（AND 或 OR，空时默认按 AND 处理）
 * @author xiaoqi
 * @date 2026-12-06
 */
@Slf4j
public record ParsedWarningCondition(
        BigDecimal primaryGte,
        BigDecimal primaryGt,
        BigDecimal primaryLte,
        BigDecimal primaryLt,
        BigDecimal secondaryGte,
        BigDecimal secondaryGt,
        BigDecimal secondaryLte,
        BigDecimal secondaryLt,
        String logic
) {

    /** 空条件实例，用于空白或异常 JSON 安全降级 */
    public static final ParsedWarningCondition EMPTY = new ParsedWarningCondition(
            null, null, null, null, null, null, null, null, null
    );

    /**
     * 将存储的 JSON 文本一次性反序列化为不可变阈值条件对象，异常时安全降级为空条件
     *
     * @param conditionJson 条件表达式 JSON 字符串
     * @param objectMapper  Jackson 3 JSON 序列化器
     * @return 解析后的不可变条件对象
     * @author xiaoqi
     * @date 2026-12-06
     */
    public static ParsedWarningCondition fromJson(String conditionJson, ObjectMapper objectMapper) {
        if (conditionJson == null || conditionJson.isBlank()) {
            return EMPTY;
        }
        try {
            WarningConditionExprDTO dto = objectMapper.readValue(conditionJson, WarningConditionExprDTO.class);
            if (dto == null) {
                return EMPTY;
            }
            return new ParsedWarningCondition(
                    dto.getPrimaryGte(),
                    dto.getPrimaryGt(),
                    dto.getPrimaryLte(),
                    dto.getPrimaryLt(),
                    dto.getSecondaryGte(),
                    dto.getSecondaryGt(),
                    dto.getSecondaryLte(),
                    dto.getSecondaryLt(),
                    dto.getLogic()
            );
        } catch (Exception ex) {
            log.warn("解析健康预警条件表达式失败，已降级为空表达式，内容长度={}", conditionJson.length());
            return EMPTY;
        }
    }

    /**
     * 判断给定主/副监测指标值是否命中当前预解析阈值条件
     *
     * @param primary   主指标测量值
     * @param secondary 副指标测量值（单值指标可为 null）
     * @return true 表示命中预警条件
     * @author xiaoqi
     * @date 2026-12-06
     */
    public boolean matches(BigDecimal primary, BigDecimal secondary) {
        List<Boolean> checks = new ArrayList<>(4);

        // 1、校验主指标各方向阈值条件
        if (primary != null) {
            if (primaryGte != null) {
                checks.add(primary.compareTo(primaryGte) >= 0);
            }
            if (primaryGt != null) {
                checks.add(primary.compareTo(primaryGt) > 0);
            }
            if (primaryLte != null) {
                checks.add(primary.compareTo(primaryLte) <= 0);
            }
            if (primaryLt != null) {
                checks.add(primary.compareTo(primaryLt) < 0);
            }
        }

        // 2、校验副指标各方向阈值条件（仅双值指标传入非空副指标时参与判断）
        if (secondary != null) {
            if (secondaryGte != null) {
                checks.add(secondary.compareTo(secondaryGte) >= 0);
            }
            if (secondaryGt != null) {
                checks.add(secondary.compareTo(secondaryGt) > 0);
            }
            if (secondaryLte != null) {
                checks.add(secondary.compareTo(secondaryLte) <= 0);
            }
            if (secondaryLt != null) {
                checks.add(secondary.compareTo(secondaryLt) < 0);
            }
        }

        // 3、按逻辑运算符汇总判定结果，缺省组合逻辑与原实现一致为 AND
        if (checks.isEmpty()) {
            return false;
        }
        return "OR".equalsIgnoreCase(logic)
                ? checks.stream().anyMatch(Boolean::booleanValue)
                : checks.stream().allMatch(Boolean::booleanValue);
    }

    /**
     * 生成一份独立的可变传输对象副本，防止调用方修改污染本地缓存引用
     *
     * @return 结构化阈值条件传输对象副本
     * @author xiaoqi
     * @date 2026-12-06
     */
    public WarningConditionExprDTO toDto() {
        WarningConditionExprDTO dto = new WarningConditionExprDTO();
        dto.setPrimaryGte(primaryGte);
        dto.setPrimaryGt(primaryGt);
        dto.setPrimaryLte(primaryLte);
        dto.setPrimaryLt(primaryLt);
        dto.setSecondaryGte(secondaryGte);
        dto.setSecondaryGt(secondaryGt);
        dto.setSecondaryLte(secondaryLte);
        dto.setSecondaryLt(secondaryLt);
        dto.setLogic(logic);
        return dto;
    }
}
