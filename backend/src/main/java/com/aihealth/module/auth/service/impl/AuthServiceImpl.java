package com.aihealth.module.auth.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.util.PhoneMaskUtil;
import com.aihealth.config.AppProperties;
import com.aihealth.module.auth.dto.PasswordLoginDTO;
import com.aihealth.module.auth.dto.RegisterDTO;
import com.aihealth.module.auth.dto.ResetPasswordDTO;
import com.aihealth.module.auth.dto.SendSmsDTO;
import com.aihealth.module.auth.dto.SmsLoginDTO;
import com.aihealth.module.auth.dto.VerifyResetPasswordDTO;
import com.aihealth.module.auth.dto.WechatBindLoginDTO;
import com.aihealth.module.auth.dto.WechatLoginDTO;
import com.aihealth.module.auth.entity.SysUser;
import com.aihealth.module.auth.entity.UserAgreementLog;
import com.aihealth.module.auth.enums.SmsScene;
import com.aihealth.module.auth.mapper.SysUserMapper;
import com.aihealth.module.auth.mapper.UserAgreementLogMapper;
import com.aihealth.module.auth.service.AppLoginGuard;
import com.aihealth.module.auth.service.AuthService;
import com.aihealth.module.auth.service.AuthTicketStore;
import com.aihealth.module.auth.service.PasswordValidator;
import com.aihealth.module.auth.service.SmsCodeStore;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.auth.service.WechatMiniProgramClient;
import com.aihealth.module.auth.vo.AgreementInfoVO;
import com.aihealth.module.auth.vo.LoginVO;
import com.aihealth.module.auth.vo.SendSmsVO;
import com.aihealth.module.auth.vo.VerifyResetPasswordVO;
import com.aihealth.module.auth.vo.WechatLoginVO;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.TokenBlacklistStore;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 患者端登录、注册、密码找回、微信快捷登录与协议服务实现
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
    private final PasswordEncoder passwordEncoder;
    private final AppLoginGuard appLoginGuard;
    private final AuthTicketStore authTicketStore;
    private final WechatMiniProgramClient wechatMiniProgramClient;

    /**
     * Spring 注入构造方法
     *
     * @param smsCodeStore            短信验证码仓库
     * @param sysUserMapper           用户数据访问器
     * @param userAgreementLogMapper  协议同意留痕数据访问器
     * @param userService             用户资料服务
     * @param jwtTokenProvider        JWT 令牌提供器
     * @param tokenBlacklistStore     令牌黑名单仓库
     * @param appProperties           系统业务配置
     * @param passwordEncoder         密码加密器
     * @param appLoginGuard           密码登录防爆破守卫
     * @param authTicketStore         一次性短时凭证仓库
     * @param wechatMiniProgramClient 微信小程序凭证客户端
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Autowired
    public AuthServiceImpl(
            SmsCodeStore smsCodeStore,
            SysUserMapper sysUserMapper,
            UserAgreementLogMapper userAgreementLogMapper,
            UserService userService,
            JwtTokenProvider jwtTokenProvider,
            TokenBlacklistStore tokenBlacklistStore,
            AppProperties appProperties,
            PasswordEncoder passwordEncoder,
            AppLoginGuard appLoginGuard,
            AuthTicketStore authTicketStore,
            WechatMiniProgramClient wechatMiniProgramClient
    ) {
        this.smsCodeStore = smsCodeStore;
        this.sysUserMapper = sysUserMapper;
        this.userAgreementLogMapper = userAgreementLogMapper;
        this.userService = userService;
        this.jwtTokenProvider = jwtTokenProvider;
        this.tokenBlacklistStore = tokenBlacklistStore;
        this.appProperties = appProperties;
        this.passwordEncoder = passwordEncoder;
        this.appLoginGuard = appLoginGuard;
        this.authTicketStore = authTicketStore;
        this.wechatMiniProgramClient = wechatMiniProgramClient;
    }

    /**
     * 生成并保存模拟短信验证码（按业务场景隔离）
     *
     * @param dto      手机号与业务场景入参
     * @param clientIp 客户端 IP（用于 IP 维度发送频次限制）
     * @return 过期时间、冷却时间及本地调试验证码
     * @author xiaoqi
     * @date 2026-11-30
     */
    @Override
    public SendSmsVO sendSmsCode(SendSmsDTO dto, String clientIp) {
        // 1、解析短信业务场景并执行前置账号校验
        SmsScene scene = SmsScene.fromNullable(dto.scene());
        if (scene == SmsScene.REGISTER) {
            SysUser existing = findUserByPhone(dto.phone());
            if (existing != null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "该手机号已注册，请直接登录或找回密码");
            }
        } else if (scene == SmsScene.RESET_PASSWORD) {
            SysUser existing = findUserByPhone(dto.phone());
            if (existing == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "该手机号尚未注册，请先注册账号");
            }
            assertUserNotDisabled(existing);
        }

        // 2、按场景隔离生成 6 位验证码并校验冷却期与手机号/IP 频次上限
        String code = smsCodeStore.generateAndSave(scene, dto.phone(), clientIp);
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
        // 1、强校验协议主动勾选
        assertAgreedTerms(dto.agreedTerms());

        // 2、按 LOGIN 场景核对短信验证码，核对成功立即消费作废
        smsCodeStore.verifyAndConsume(SmsScene.LOGIN, dto.phone(), dto.code());

        // 3、查库，未注册自动创建新账号，已注册更新最近登录时间
        LocalDateTime now = LocalDateTime.now();
        SysUser user = findUserByPhone(dto.phone());
        boolean isNewUser = false;
        if (user == null) {
            isNewUser = true;
            user = createUser(dto.phone(), null, null, now);
        } else {
            assertUserNotDisabled(user);
            user.setLastLoginAt(now);
            sysUserMapper.updateById(user);
        }

        // 4、记录协议留痕并签发 JWT
        return buildLoginSuccess(user, isNewUser, dto.termsVersion(), clientIp, now);
    }

    /**
     * 手机号注册并设置登录密码
     *
     * @param dto      注册请求参数
     * @param clientIp 客户端 IP 地址
     * @return 登录令牌与新注册用户信息
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginVO registerByPhone(RegisterDTO dto, String clientIp) {
        // 1、强校验协议勾选与密码复杂度
        assertAgreedTerms(dto.agreedTerms());
        PasswordValidator.validate(dto.password());

        // 2、先确认手机号尚未注册，避免提前消费有效验证码
        if (findUserByPhone(dto.phone()) != null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该手机号已注册，请直接登录或找回密码");
        }

        // 3、核销 REGISTER 场景短信验证码
        smsCodeStore.verifyAndConsume(SmsScene.REGISTER, dto.phone(), dto.code());

        // 4、再次防重并发检查后创建用户并保存 BCrypt 密码哈希
        if (findUserByPhone(dto.phone()) != null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该手机号已注册，请直接登录或找回密码");
        }
        LocalDateTime now = LocalDateTime.now();
        SysUser user = createUser(dto.phone(), passwordEncoder.encode(dto.password()), null, now);

        // 5、记录协议留痕并签发 JWT
        return buildLoginSuccess(user, true, dto.termsVersion(), clientIp, now);
    }

    /**
     * 手机号与密码登录（连续错误 5 次锁定 15 分钟）
     *
     * @param dto      密码登录请求参数
     * @param clientIp 客户端 IP 地址
     * @return 登录令牌与用户信息
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginVO loginByPassword(PasswordLoginDTO dto, String clientIp) {
        // 1、强校验协议主动勾选，并检查该手机号是否处于密码错误锁定状态
        assertAgreedTerms(dto.agreedTerms());
        appLoginGuard.assertNotLocked(dto.phone());

        // 2、查询账号并校验状态及是否已设置密码
        SysUser user = findUserByPhone(dto.phone());
        if (user == null) {
            int failCount = appLoginGuard.recordFailure(dto.phone());
            if (failCount >= 5) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "密码连续输错次数过多，账号已临时锁定，请 15 分钟后再试");
            }
            throw new BusinessException(ErrorCode.BAD_REQUEST, "手机号或密码不正确");
        }
        assertUserNotDisabled(user);
        if (user.getPasswordHash() == null || user.getPasswordHash().isBlank()) {
            throw new BusinessException(
                    ErrorCode.BAD_REQUEST,
                    "该账号尚未设置密码，请使用短信验证码登录或点击“忘记密码”设置"
            );
        }

        // 3、校验 BCrypt 密码，失败累计防爆破计数，成功立即清零
        if (!passwordEncoder.matches(dto.password(), user.getPasswordHash())) {
            int failCount = appLoginGuard.recordFailure(dto.phone());
            if (failCount >= 5) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "密码连续输错次数过多，账号已临时锁定，请 15 分钟后再试");
            }
            throw new BusinessException(ErrorCode.BAD_REQUEST, "手机号或密码不正确");
        }
        appLoginGuard.reset(dto.phone());

        // 4、更新最近登录时间、记录协议留痕并签发 JWT
        LocalDateTime now = LocalDateTime.now();
        user.setLastLoginAt(now);
        sysUserMapper.updateById(user);
        return buildLoginSuccess(user, false, dto.termsVersion(), clientIp, now);
    }

    /**
     * 忘记密码第一步：校验短信验证码并签发一次性重置凭证
     *
     * @param dto 校验验证码参数
     * @return 重置凭证及有效期
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Override
    public VerifyResetPasswordVO verifyResetPasswordCode(VerifyResetPasswordDTO dto) {
        // 1、校验目标手机号已注册且未禁用
        SysUser user = findUserByPhone(dto.phone());
        if (user == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该手机号尚未注册，请先注册账号");
        }
        assertUserNotDisabled(user);

        // 2、核销 RESET_PASSWORD 场景验证码后签发 5 分钟一次性 resetTicket
        smsCodeStore.verifyAndConsume(SmsScene.RESET_PASSWORD, dto.phone(), dto.code());
        String ticket = authTicketStore.issueResetTicket(dto.phone());
        return new VerifyResetPasswordVO(ticket, AuthTicketStore.TICKET_TTL_SECONDS);
    }

    /**
     * 忘记密码第二步：核销重置凭证并写入新密码，同时解除登录失败锁定
     *
     * @param dto 重置密码参数
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(ResetPasswordDTO dto) {
        // 1、校验新密码复杂度与用户可用状态
        PasswordValidator.validate(dto.newPassword());
        SysUser user = findUserByPhone(dto.phone());
        if (user == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该手机号尚未注册，请先注册账号");
        }
        assertUserNotDisabled(user);

        // 2、核销一次性重置凭证并更新 BCrypt 密码哈希
        authTicketStore.consumeResetTicket(dto.resetTicket(), dto.phone());
        user.setPasswordHash(passwordEncoder.encode(dto.newPassword()));
        sysUserMapper.updateById(user);

        // 3、立即解除该账号的密码输错锁定状态
        appLoginGuard.reset(dto.phone());
    }

    /**
     * 微信小程序快捷登录：已绑定账号直接登录，未绑定账号签发一次性 bindTicket 引导绑定手机号
     *
     * @param dto      微信登录参数
     * @param clientIp 客户端 IP 地址
     * @return 微信登录响应
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public WechatLoginVO loginByWechat(WechatLoginDTO dto, String clientIp) {
        // 1、强校验协议主动勾选并换取微信 OpenID
        assertAgreedTerms(dto.agreedTerms());
        String wxOpenid = wechatMiniProgramClient.resolveOpenid(dto.code());

        // 2、按微信标识查询绑定账号，未绑定时严禁创建空壳号，而是返回一次性 bindTicket
        SysUser user = findUserByWxOpenid(wxOpenid);
        if (user == null) {
            String bindTicket = authTicketStore.issueWechatBindTicket(wxOpenid);
            return new WechatLoginVO(true, bindTicket, null);
        }

        // 3、已绑定账号直接校验状态、写协议留痕并签发 JWT
        assertUserNotDisabled(user);
        LocalDateTime now = LocalDateTime.now();
        user.setLastLoginAt(now);
        sysUserMapper.updateById(user);
        LoginVO loginData = buildLoginSuccess(user, false, dto.termsVersion(), clientIp, now);
        return new WechatLoginVO(false, null, loginData);
    }

    /**
     * 微信首次登录绑定手机号并完成登录
     *
     * @param dto      微信绑定手机号参数
     * @param clientIp 客户端 IP 地址
     * @return 登录令牌与用户信息
     * @author xiaoqi
     * @date 2026-12-07
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginVO bindPhoneAndLoginByWechat(WechatBindLoginDTO dto, String clientIp) {
        // 1、强校验协议勾选与绑定会话有效性（先仅校验存在性，避免短信码填错提前消耗 bindTicket）
        assertAgreedTerms(dto.agreedTerms());
        authTicketStore.assertWechatBindTicketValid(dto.bindTicket());

        // 2、核销 WECHAT_BIND 场景短信验证码，再消费 bindTicket 取出微信标识
        smsCodeStore.verifyAndConsume(SmsScene.WECHAT_BIND, dto.phone(), dto.code());
        String wxOpenid = authTicketStore.consumeWechatBindTicket(dto.bindTicket());

        // 3、检查该微信标识是否已被其他手机号抢先绑定
        SysUser occupiedByWx = findUserByWxOpenid(wxOpenid);
        if (occupiedByWx != null && !dto.phone().equals(occupiedByWx.getPhone())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该微信账号已绑定其他手机号，请先解绑后再试");
        }

        // 4、按手机号处理建号、无冲突合并或已绑他号拒绝覆盖三条规则
        LocalDateTime now = LocalDateTime.now();
        SysUser user = findUserByPhone(dto.phone());
        boolean isNewUser = false;
        if (user == null) {
            isNewUser = true;
            user = createUser(dto.phone(), null, wxOpenid, now);
        } else {
            assertUserNotDisabled(user);
            String existingOpenid = user.getWxOpenid();
            if (existingOpenid != null && !existingOpenid.isBlank() && !existingOpenid.equals(wxOpenid)) {
                throw new BusinessException(
                        ErrorCode.BAD_REQUEST,
                        "该手机号已绑定其他微信账号，请使用手机号验证码登录后在“设置-账号安全”中解绑原微信"
                );
            }
            user.setWxOpenid(wxOpenid);
            user.setLastLoginAt(now);
            sysUserMapper.updateById(user);
        }

        // 5、记录协议留痕并签发 JWT
        return buildLoginSuccess(user, isNewUser, dto.termsVersion(), clientIp, now);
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

    private void assertAgreedTerms(Boolean agreedTerms) {
        if (!Boolean.TRUE.equals(agreedTerms)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请先阅读并同意服务条款与隐私政策");
        }
    }

    private void assertUserNotDisabled(SysUser user) {
        if (STATUS_DISABLED.equalsIgnoreCase(user.getStatus())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "当前账号已被禁用，请联系管理员");
        }
    }

    private SysUser findUserByPhone(String phone) {
        return sysUserMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getPhone, phone));
    }

    private SysUser findUserByWxOpenid(String wxOpenid) {
        return sysUserMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getWxOpenid, wxOpenid));
    }

    private SysUser createUser(String phone, String passwordHash, String wxOpenid, LocalDateTime now) {
        SysUser user = new SysUser();
        user.setPhone(phone);
        user.setPasswordHash(passwordHash);
        user.setWxOpenid(wxOpenid);
        user.setNickname("健康用户" + phone.substring(7));
        user.setAvatarUrl("");
        user.setMemberStatus("FREE");
        user.setPointsBalance(0);
        user.setStatus("ACTIVE");
        user.setLastLoginAt(now);
        sysUserMapper.insert(user);
        return user;
    }

    private LoginVO buildLoginSuccess(
            SysUser user,
            boolean isNewUser,
            String termsVersion,
            String clientIp,
            LocalDateTime now
    ) {
        saveAgreementLogs(user.getId(), termsVersion.trim(), normalizeIp(clientIp), now);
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
