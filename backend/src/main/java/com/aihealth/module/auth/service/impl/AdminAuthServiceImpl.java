package com.aihealth.module.auth.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.module.auth.dto.AdminLoginDTO;
import com.aihealth.module.auth.entity.SysAdmin;
import com.aihealth.module.auth.mapper.SysAdminMapper;
import com.aihealth.module.auth.service.AdminAuthService;
import com.aihealth.module.auth.vo.AdminLoginVO;
import com.aihealth.module.auth.vo.AdminProfileVO;
import com.aihealth.security.JwtAuthenticationFilter;
import com.aihealth.security.JwtTokenProvider;
import com.aihealth.security.SecurityUserContext;
import com.aihealth.security.TokenBlacklistStore;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.LocalDateTime;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 管理端登录、退出与管理员信息服务实现
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
@Service
public class AdminAuthServiceImpl implements AdminAuthService {

    /** 管理员账号被禁用的状态值 */
    private static final String STATUS_DISABLED = "DISABLED";

    private final SysAdminMapper sysAdminMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklistStore tokenBlacklistStore;

    public AdminAuthServiceImpl(
            SysAdminMapper sysAdminMapper,
            PasswordEncoder passwordEncoder,
            JwtTokenProvider jwtTokenProvider,
            TokenBlacklistStore tokenBlacklistStore) {
        this.sysAdminMapper = sysAdminMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.tokenBlacklistStore = tokenBlacklistStore;
    }

    /**
     * 管理员账号密码登录：校验密码与启用状态后签发带角色编码的管理端令牌
     *
     * @param dto 管理员登录入参
     * @return 管理端 JWT 令牌与管理员基础信息
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminLoginVO login(AdminLoginDTO dto) {
        // 1、按登录账号查询管理员，已逻辑删除的账号由框架自动过滤
        String username = dto.username().trim();
        SysAdmin admin = sysAdminMapper.selectOne(
                new LambdaQueryWrapper<SysAdmin>().eq(SysAdmin::getUsername, username)
        );
        // 2、账号不存在或密码不正确统一返回同一句提示，避免被用来枚举后台账号
        if (admin == null || !passwordEncoder.matches(dto.password(), admin.getPasswordHash())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "账号或密码不正确");
        }
        // 3、密码正确但账号被禁用时明确拒绝登录
        if (STATUS_DISABLED.equalsIgnoreCase(admin.getStatus())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "该管理员账号已被禁用，请联系超级管理员");
        }
        // 4、记录本次登录时间，方便后台审计
        LocalDateTime now = LocalDateTime.now();
        admin.setLastLoginAt(now);
        sysAdminMapper.updateById(admin);
        // 5、签发管理端令牌，令牌中同时包含统一角色与细分角色编码
        String token = jwtTokenProvider.generateAdminToken(admin.getId(), admin.getUsername(), admin.getRoleCode());
        return new AdminLoginVO(token, jwtTokenProvider.getExpireSeconds(), toProfileVO(admin));
    }

    /**
     * 退出当前管理员账号，把当前令牌放进黑名单
     *
     * @param authorizationHeader 请求头里的 Authorization 原文
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Override
    public void logout(String authorizationHeader) {
        // 1、从请求头截出纯 Token 字符串
        String token = JwtAuthenticationFilter.resolveBearerToken(authorizationHeader);
        if (token == null) {
            return;
        }
        // 2、拿到 Token 过期时间并放进黑名单，旧令牌后续访问会被拦截
        jwtTokenProvider.getExpiration(token)
                .ifPresent(expireAt -> tokenBlacklistStore.revoke(token, expireAt));
    }

    /**
     * 查询当前登录管理员的信息，并再次校验账号是否存在且未被禁用
     *
     * @return 当前管理员基础信息
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Override
    public AdminProfileVO getCurrentAdmin() {
        // 1、从安全上下文拿当前管理员 ID，绝不信任前端传入
        Long adminId = SecurityUserContext.getCurrentUserId();
        // 2、按 ID 查询管理员账号，查不到说明账号已被删除
        SysAdmin admin = sysAdminMapper.selectById(adminId);
        if (admin == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        // 3、账号在登录后被禁用时，不再允许获取管理员信息
        if (STATUS_DISABLED.equalsIgnoreCase(admin.getStatus())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "该管理员账号已被禁用，请联系超级管理员");
        }
        return toProfileVO(admin);
    }

    /**
     * 把管理员数据库实体转换成可返回给前端的基础信息
     *
     * @param admin 管理员实体
     * @return 管理员基础信息
     * @author xiaoqi
     * @date 2026-12-04
     */
    private AdminProfileVO toProfileVO(SysAdmin admin) {
        return new AdminProfileVO(
                admin.getId(),
                admin.getUsername(),
                admin.getRealName(),
                admin.getRoleCode(),
                admin.getStatus(),
                admin.getLastLoginAt()
        );
    }
}
