package com.aihealth.module.auth.vo;

/**
 * 合规协议摘要信息（用于登录页弹窗和关于我们页面展示）
 *
 * @param type    协议类型编码：TERMS / PRIVACY / CHILDREN_PRIVACY
 * @param version 协议版本号
 * @param title   协议标题
 * @param summary 协议内容摘要说明
 * @author xiaoqi
 * @date 2026-11-30
 */
public record AgreementInfoVO(String type, String version, String title, String summary) {
}
