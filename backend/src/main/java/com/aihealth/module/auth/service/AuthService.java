package com.aihealth.module.auth.service;

import com.aihealth.module.auth.dto.PasswordLoginDTO;
import com.aihealth.module.auth.dto.RegisterDTO;
import com.aihealth.module.auth.dto.ResetPasswordDTO;
import com.aihealth.module.auth.dto.SendSmsDTO;
import com.aihealth.module.auth.dto.SmsLoginDTO;
import com.aihealth.module.auth.dto.VerifyResetPasswordDTO;
import com.aihealth.module.auth.dto.WechatBindLoginDTO;
import com.aihealth.module.auth.dto.WechatLoginDTO;
import com.aihealth.module.auth.vo.AgreementInfoVO;
import com.aihealth.module.auth.vo.LoginVO;
import com.aihealth.module.auth.vo.SendSmsVO;
import com.aihealth.module.auth.vo.VerifyResetPasswordVO;
import com.aihealth.module.auth.vo.WechatLoginVO;
import java.util.List;

/**
 * 患者端登录、注册、密码找回、微信快捷登录与协议服务接口
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
public interface AuthService {

    /**
     * 发送手机短信验证码（支持按业务场景隔离）
     *
     * @param dto      发送验证码入参
     * @param clientIp 客户端 IP 地址（用于 IP 维度发送频次限制）
     * @return 过期时间、冷却时间及本地模拟验证码
     * @author xiaoqi
     * @date 2026-11-30
     */
    SendSmsVO sendSmsCode(SendSmsDTO dto, String clientIp);

    /**
     * 手机号验证码登录（新用户自动建号，并记录协议同意时间）
     *
     * @param dto      登录请求参数
     * @param clientIp 客户端 IP 地址
     * @return 登录令牌与用户基础信息
     * @author xiaoqi
     * @date 2026-11-30
     */
    LoginVO loginBySms(SmsLoginDTO dto, String clientIp);

    /**
     * 手机号注册并设置登录密码
     *
     * @param dto      注册请求参数
     * @param clientIp 客户端 IP 地址
     * @return 登录令牌与新注册用户信息
     * @author xiaoqi
     * @date 2026-12-07
     */
    LoginVO registerByPhone(RegisterDTO dto, String clientIp);

    /**
     * 手机号与密码登录（含连续错误锁定防爆破保护）
     *
     * @param dto      密码登录请求参数
     * @param clientIp 客户端 IP 地址
     * @return 登录令牌与用户信息
     * @author xiaoqi
     * @date 2026-12-07
     */
    LoginVO loginByPassword(PasswordLoginDTO dto, String clientIp);

    /**
     * 忘记密码第一步：校验短信验证码并签发一次性短时重置凭证
     *
     * @param dto 校验验证码参数
     * @return 重置凭证及有效期
     * @author xiaoqi
     * @date 2026-12-07
     */
    VerifyResetPasswordVO verifyResetPasswordCode(VerifyResetPasswordDTO dto);

    /**
     * 忘记密码第二步：核销一次性重置凭证并写入新密码，同时解除登录锁定
     *
     * @param dto 重置密码参数
     * @author xiaoqi
     * @date 2026-12-07
     */
    void resetPassword(ResetPasswordDTO dto);

    /**
     * 微信小程序快捷登录：已绑定直接登录，首次登录返回一次性绑定凭证引导绑定手机号
     *
     * @param dto      微信登录参数
     * @param clientIp 客户端 IP 地址
     * @return 微信登录结果（直接登录态或需绑定手机号标记）
     * @author xiaoqi
     * @date 2026-12-07
     */
    WechatLoginVO loginByWechat(WechatLoginDTO dto, String clientIp);

    /**
     * 微信首次登录绑定手机号并完成登录（未注册自动建号，已注册合并历史数据，已绑他号拒绝覆盖）
     *
     * @param dto      微信绑定手机号参数
     * @param clientIp 客户端 IP 地址
     * @return 登录令牌与用户信息
     * @author xiaoqi
     * @date 2026-12-07
     */
    LoginVO bindPhoneAndLoginByWechat(WechatBindLoginDTO dto, String clientIp);

    /**
     * 退出当前账号，让当前的 JWT 令牌立刻失效
     *
     * @param authorizationHeader 请求头里的 Authorization 原文
     * @author xiaoqi
     * @date 2026-11-30
     */
    void logout(String authorizationHeader);

    /**
     * 查询当前生效的三类协议摘要
     *
     * @return 协议列表
     * @author xiaoqi
     * @date 2026-11-30
     */
    List<AgreementInfoVO> listAgreements();
}
