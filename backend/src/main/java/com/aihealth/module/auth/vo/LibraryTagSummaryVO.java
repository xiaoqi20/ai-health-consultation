package com.aihealth.module.auth.vo;

/**
 * 个人中心展示的健康资料分类统计小标签
 *
 * @param docType 资料类型编码
 * @param label   页面上显示的中文名字
 * @param count   当前用户这类资料有多少份
 * @author xiaoqi
 * @date 2026-11-30
 */
public record LibraryTagSummaryVO(String docType, String label, long count) {
}
