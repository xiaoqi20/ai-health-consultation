package com.aihealth.module.auth.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 发送短信验证码后的返回结果
 *
 * @param expireSeconds   验证码多久过期（秒）
 * @param cooldownSeconds 多久之后才能重新发（秒）
 * @param mockCode        本地开发调试用的模拟验证码（生产环境会隐藏不返回）
 * @author xiaoqi
 * @date 2026-11-30
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SendSmsVO(int expireSeconds, int cooldownSeconds, String mockCode) {
}
