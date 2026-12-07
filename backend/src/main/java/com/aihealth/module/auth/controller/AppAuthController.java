package com.aihealth.module.auth.controller;

import com.aihealth.common.result.Result;
import com.aihealth.module.auth.dto.PasswordLoginDTO;
import com.aihealth.module.auth.dto.RegisterDTO;
import com.aihealth.module.auth.dto.ResetPasswordDTO;
import com.aihealth.module.auth.dto.SendSmsDTO;
import com.aihealth.module.auth.dto.SmsLoginDTO;
import com.aihealth.module.auth.dto.VerifyResetPasswordDTO;
import com.aihealth.module.auth.dto.WechatBindLoginDTO;
import com.aihealth.module.auth.dto.WechatLoginDTO;
import com.aihealth.module.auth.service.AuthService;
import com.aihealth.module.auth.vo.AgreementInfoVO;
import com.aihealth.module.auth.vo.LoginVO;
import com.aihealth.module.auth.vo.SendSmsVO;
import com.aihealth.module.auth.vo.VerifyResetPasswordVO;
import com.aihealth.module.auth.vo.WechatLoginVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 患者端登录与协议接口控制器（/api/app/auth/**）
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Tag(name = "01. 患者端-登录与协议")
@RestController
@RequestMapping("/api/app/auth")
public class AppAuthController {

    private final AuthService authService;

    public AppAuthController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * 发送手机号短信验证码（本地开发模拟）
     *
     * @param dto     包含手机号的请求体
     * @param request HTTP 请求对象（用来拿客户端 IP 做发送频次限制）
     * @return 过期时间、冷却时间及本地调试验证码
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Operation(summary = "发送短信验证码", description = "白名单接口；本地模拟生成 6 位随机验证码（60 秒冷却、5 分钟有效，同号 5 次/小时、10 次/天，IP 维度 20 次/小时、50 次/天）")
    @PostMapping("/sms/send")
    public Result<SendSmsVO> sendSmsCode(@Valid @RequestBody SendSmsDTO dto, HttpServletRequest request) {
        return Result.ok(authService.sendSmsCode(dto, resolveClientIp(request)));
    }

    /**
     * 手机号短信验证码登录
     *
     * @param dto     登录请求体
     * @param request HTTP 请求对象（用来拿客户端 IP）
     * @return JWT 令牌与用户信息
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Operation(summary = "手机号验证码登录", description = "白名单接口；首次登录自动建号，强校验协议同意并记录留痕，返回 JWT")
    @PostMapping("/login/sms")
    public Result<LoginVO> loginBySms(@Valid @RequestBody SmsLoginDTO dto, HttpServletRequest request) {
        return Result.ok(authService.loginBySms(dto, resolveClientIp(request)));
    }

    /**
     * 手机号注册并设置登录密码
     *
     * @param dto     注册请求体
     * @param request HTTP 请求对象
     * @return JWT 令牌与用户信息
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Operation(summary = "手机号注册（带密码）", description = "白名单接口；校验 REGISTER 场景验证码与 8~20 位字母数字密码，已注册手机号拦截")
    @PostMapping("/register")
    public Result<LoginVO> register(@Valid @RequestBody RegisterDTO dto, HttpServletRequest request) {
        return Result.ok(authService.registerByPhone(dto, resolveClientIp(request)));
    }

    /**
     * 手机号与密码登录
     *
     * @param dto     密码登录请求体
     * @param request HTTP 请求对象
     * @return JWT 令牌与用户信息
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Operation(summary = "手机号密码登录", description = "白名单接口；校验协议同意与登录密码，连续输错 5 次锁定 15 分钟")
    @PostMapping("/login/password")
    public Result<LoginVO> loginByPassword(@Valid @RequestBody PasswordLoginDTO dto, HttpServletRequest request) {
        return Result.ok(authService.loginByPassword(dto, resolveClientIp(request)));
    }

    /**
     * 忘记密码第一步：校验短信验证码并签发一次性重置凭证
     *
     * @param dto 手机号与验证码入参
     * @return 一次性 resetTicket 及有效期
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Operation(summary = "忘记密码-校验验证码", description = "白名单接口；核销 RESET_PASSWORD 场景验证码并签发 5 分钟一次性重置凭证")
    @PostMapping("/password/reset/verify")
    public Result<VerifyResetPasswordVO> verifyResetPassword(@Valid @RequestBody VerifyResetPasswordDTO dto) {
        return Result.ok(authService.verifyResetPasswordCode(dto));
    }

    /**
     * 忘记密码第二步：提交新密码完成重置
     *
     * @param dto 手机号、重置凭证与新密码入参
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Operation(summary = "忘记密码-重置密码", description = "白名单接口；核销一次性重置凭证并更新 BCrypt 密码，同时解除登录锁定")
    @PostMapping("/password/reset")
    public Result<Void> resetPassword(@Valid @RequestBody ResetPasswordDTO dto) {
        authService.resetPassword(dto);
        return Result.ok();
    }

    /**
     * 微信小程序快捷登录
     *
     * @param dto     微信登录入参
     * @param request HTTP 请求对象
     * @return 直接登录结果或首次登录绑定引导凭证
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Operation(summary = "微信小程序快捷登录", description = "白名单接口；已绑定直接签发 JWT，首次登录返回 5 分钟一次性 bindTicket 引导绑定手机号")
    @PostMapping("/login/wechat")
    public Result<WechatLoginVO> loginByWechat(@Valid @RequestBody WechatLoginDTO dto, HttpServletRequest request) {
        return Result.ok(authService.loginByWechat(dto, resolveClientIp(request)));
    }

    /**
     * 微信首次登录绑定手机号并完成登录
     *
     * @param dto     绑定手机号入参
     * @param request HTTP 请求对象
     * @return JWT 令牌与用户信息
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Operation(summary = "微信首次登录绑定手机号", description = "白名单接口；核销 bindTicket 与 WECHAT_BIND 验证码，未注册建号、未绑合并、已绑他号拒绝覆盖")
    @PostMapping("/login/wechat/bind")
    public Result<LoginVO> bindPhoneAndLoginByWechat(
            @Valid @RequestBody WechatBindLoginDTO dto,
            HttpServletRequest request
    ) {
        return Result.ok(authService.bindPhoneAndLoginByWechat(dto, resolveClientIp(request)));
    }

    /**
     * 安全退出当前账户
     *
     * @param request HTTP 请求对象（用来取 Authorization 请求头）
     * @return 空成功响应
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Operation(summary = "安全退出登录", description = "需携带有效 Bearer JWT；注销后当前令牌立即加入黑名单失效")
    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        authService.logout(request.getHeader(HttpHeaders.AUTHORIZATION));
        return Result.ok();
    }

    /**
     * 获取服务条款、隐私政策和儿童信息保护政策摘要
     *
     * @return 协议列表
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Operation(summary = "获取合规协议摘要", description = "白名单接口；返回服务条款、隐私政策及儿童信息保护政策当前版本摘要")
    @GetMapping("/agreements")
    public Result<List<AgreementInfoVO>> listAgreements() {
        return Result.ok(authService.listAgreements());
    }

    /**
     * 从请求头或网络连接里取客户端真实 IP
     *
     * @param request HTTP 请求对象
     * @return 客户端 IP 地址
     * @author xiaoqi
     * @date 2026-11-30
     */
    private String resolveClientIp(HttpServletRequest request) {
        // 1、如果有反向代理转发头，先取第一个真实 IP
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int commaIdx = forwarded.indexOf(',');
            return commaIdx > 0 ? forwarded.substring(0, commaIdx).trim() : forwarded.trim();
        }
        // 2、没有代理头就直接取直连远端 IP
        return request.getRemoteAddr();
    }
}
