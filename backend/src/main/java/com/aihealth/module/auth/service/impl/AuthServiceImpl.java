package com.aihealth.module.auth.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.util.PhoneMaskUtil;
import com.aihealth.config.AppProperties;
import com.aihealth.module.auth.dto.SendSmsDTO;
import com.aihealth.module.auth.dto.SmsLoginDTO;
import com.aihealth.module.auth.entity.SysUser;
import com.aihealth.module.auth.entity.UserAgreementLog;
import com.aihealth.module.auth.mapper.SysUserMapper;
import com.aihealth.module.auth.mapper.UserAgreementLogMapper;
import com.aihealth.module.auth.service.AuthService;
import com.aihealth.module.auth.service.SmsCodeStore;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.auth.vo.AgreementInfoVO;
import com.aihealth.module.auth.vo.LoginVO;
import com.aihealth.module.auth.vo.SendSmsVO;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.TokenBlacklistStore;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 患者端登录、退出和协议服务实现
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
@Service
public class AuthServiceImpl implements AuthService {

    private static final String ROLE_USER = "ROLE_USER";
    private static final String STATUS_DISABLED = "DISABLED";
    private static final List<String> AGREEMENT_TYPES = List.of("TERMS", "PRIVACY", "CHILDREN_PRIVACY");

    private final SmsCodeStore smsCodeStore;
    private final SysUserMapper sysUserMapper;
    private final UserAgreementLogMapper userAgreementLogMapper;
    private final UserService userService;
    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklistStore tokenBlacklistStore;
    private final AppProperties appProperties;

    public AuthServiceImpl(
            SmsCodeStore smsCodeStore,
            SysUserMapper sysUserMapper,
            UserAgreementLogMapper userAgreementLogMapper,
            UserService userService,
            JwtTokenProvider jwtTokenProvider,
            TokenBlacklistStore tokenBlacklistStore,
            AppProperties appProperties) {
        this.smsCodeStore = smsCodeStore;
        this.sysUserMapper = sysUserMapper;
        this.userAgreementLogMapper = userAgreementLogMapper;
        this.userService = userService;
        this.jwtTokenProvider = jwtTokenProvider;
        this.tokenBlacklistStore = tokenBlacklistStore;
        this.appProperties = appProperties;
    }

    /**
     * 生成并保存模拟短信验证码
     *
     * @param dto      手机号入参
     * @param clientIp 客户端 IP（用于 IP 维度发送频次限制）
     * @return 过期时间、冷却时间及本地调试验证码
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Override
    public SendSmsVO sendSmsCode(SendSmsDTO dto, String clientIp) {
        // 1、生成 6 位验证码写入验证码存储（优先 Redis，异常时自动降级本机内存），同时校验冷却期与手机号/IP 发送频次上限
        String code = smsCodeStore.generateAndSave(dto.phone(), clientIp);
        // 2、本地开发开关打开时才把 mockCode 返给前端，方便直接联调
        String mockCode = appProperties.getSms().isExposeMockCode() ? code : null;
        return new SendSmsVO(
                appProperties.getSms().getExpireSeconds(),
                appProperties.getSms().getCooldownSeconds(),
                mockCode
        );
    }

    /**
     * 手机号短信验证码登录主流程
     *
     * @param dto      登录入参
     * @param clientIp 客户端 IP
     * @return 登录成功结果（Token + 个人基础信息）
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginVO loginBySms(SmsLoginDTO dto, String clientIp) {
        // 1、必须先确认用户主动勾选了同意协议，没勾选直接拦住
        if (!Boolean.TRUE.equals(dto.agreedTerms())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请先阅读并同意服务条款与隐私政策");
        }

        // 2、核对短信验证码，核对成功就会立刻消费作废
        smsCodeStore.verifyAndConsume(dto.phone(), dto.code());

        // 3、用手机号查数据库里有没有这个用户，没有就自动注册一个新账号
        LocalDateTime now = LocalDateTime.now();
        SysUser user = sysUserMapper.selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getPhone, dto.phone())
        );

        boolean isNewUser = false;
        if (user == null) {
            isNewUser = true;
            user = new SysUser();
            user.setPhone(dto.phone());
            user.setNickname("健康用户" + dto.phone().substring(7));
            user.setAvatarUrl("");
            user.setMemberStatus("FREE");
            user.setPointsBalance(0);
            user.setStatus("ACTIVE");
            user.setLastLoginAt(now);
            sysUserMapper.insert(user);
        } else {
            // 老用户如果被后台禁用了，就不让登录
            if (STATUS_DISABLED.equalsIgnoreCase(user.getStatus())) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "当前账号已被禁用，请联系管理员");
            }
            user.setLastLoginAt(now);
            sysUserMapper.updateById(user);
        }

        // 4、记录本次勾选同意的三份协议留痕，方便后续合规追溯
        saveAgreementLogs(user.getId(), dto.termsVersion().trim(), normalizeIp(clientIp), now);

        // 5、签发患者端 JWT 令牌，并把用户信息打码后一起返回
        String token = jwtTokenProvider.generateToken(
                user.getId(),
                PhoneMaskUtil.mask(user.getPhone()),
                ROLE_USER
        );

        return new LoginVO(
                token,
                jwtTokenProvider.getExpireSeconds(),
                isNewUser,
                userService.buildUserProfileVO(user)
        );
    }

    /**
     * 安全退出当前账号，把当前 Token 放进黑名单
     *
     * @param authorizationHeader 请求头里的 Authorization 字符串
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Override
    public void logout(String authorizationHeader) {
        // 1、从请求头截出纯 Token 字符串
        String token = JwtAuthenticationFilter.resolveBearerToken(authorizationHeader);
        if (token == null) {
            return;
        }
        // 2、拿到 Token 过期时间并放进黑名单，以后再拿这个 Token 来访问会被拦截
        jwtTokenProvider.getExpiration(token)
                .ifPresent(expireAt -> tokenBlacklistStore.revoke(token, expireAt));
    }

    /**
     * 返回当前版本的三类合规协议摘要
     *
     * @return 协议摘要列表
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Override
    public List<AgreementInfoVO> listAgreements() {
        return List.of(
                new AgreementInfoVO(
                        "TERMS",
                        "v1.0",
                        "服务条款",
                        "本服务提供的健康问答、症状与病历分析仅供健康科普与就医参考，不替代执业医师线下面诊、临床诊断或处方。"
                ),
                new AgreementInfoVO(
                        "PRIVACY",
                        "v1.0",
                        "隐私政策",
                        "个人健康档案、检查资料与问诊记录严格按本人账户隔离存储，未经您的明确授权不会向第三方共享。"
                ),
                new AgreementInfoVO(
                        "CHILDREN_PRIVACY",
                        "v1.0",
                        "儿童个人信息保护政策",
                        "若涉及未满十四周岁未成年人的健康信息录入，须由监护人阅读并同意本保护政策后在监护下使用。"
                )
        );
    }

    /**
     * 往数据库里记下本次同意的服务条款、隐私政策和儿童保护政策记录
     *
     * @param userId   用户 ID
     * @param version  协议版本号
     * @param clientIp 客户端 IP
     * @param now      同意时间
     * @author xiaoqi
     * @date 2026-11-30
     */
    private void saveAgreementLogs(Long userId, String version, String clientIp, LocalDateTime now) {
        for (String agreementType : AGREEMENT_TYPES) {
            UserAgreementLog log = new UserAgreementLog();
            log.setUserId(userId);
            log.setAgreementType(agreementType);
            log.setAgreementVersion(version);
            log.setAgreedAt(now);
            log.setClientIp(clientIp);
            userAgreementLogMapper.insert(log);
        }
    }

    /**
     * 规整客户端 IP 字符串，防止超长或空值报错
     *
     * @param clientIp 原始 IP 字符串
     * @return 处理后的 IP 字符串
     * @author xiaoqi
     * @date 2026-11-30
     */
    private String normalizeIp(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return "";
        }
        String trimmed = clientIp.trim();
        return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
    }
}
