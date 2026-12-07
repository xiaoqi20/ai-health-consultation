package com.aihealth.module.auth.service;

import com.aihealth.module.auth.dto.SendSmsDTO;
import com.aihealth.module.auth.dto.SmsLoginDTO;
import com.aihealth.module.auth.vo.AgreementInfoVO;
import com.aihealth.module.auth.vo.LoginVO;
import com.aihealth.module.auth.vo.SendSmsVO;
import java.util.List;

/**
 * 患者端登录、退出和协议服务接口
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
public interface AuthService {

    /**
     * 发送手机短信验证码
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
