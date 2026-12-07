package com.aihealth.module.auth.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.module.auth.dto.AdminLoginDTO;
import com.aihealth.module.auth.dto.ChangeAdminPasswordDTO;
import com.aihealth.module.auth.dto.UpdateAdminProfileDTO;
import com.aihealth.module.auth.entity.SysAdmin;
import com.aihealth.module.auth.mapper.SysAdminMapper;
import com.aihealth.module.auth.service.AdminAuthService;
import com.aihealth.module.auth.service.AdminLoginGuard;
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
    private final AdminLoginGuard adminLoginGuard;

    public AdminAuthServiceImpl(
            SysAdminMapper sysAdminMapper,
            PasswordEncoder passwordEncoder,
            JwtTokenProvider jwtTokenProvider,
            TokenBlacklistStore tokenBlacklistStore,
            AdminLoginGuard adminLoginGuard) {
        this.sysAdminMapper = sysAdminMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.tokenBlacklistStore = tokenBlacklistStore;
        this.adminLoginGuard = adminLoginGuard;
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
        // 1、先检查账号是否因连续密码错误处于临时锁定状态，锁定中直接拒绝
        String username = dto.username().trim();
        adminLoginGuard.assertNotLocked(username);
        // 2、按登录账号查询管理员，已逻辑删除的账号由框架自动过滤
        SysAdmin admin = sysAdminMapper.selectOne(
                new LambdaQueryWrapper<SysAdmin>().eq(SysAdmin::getUsername, username)
        );
        // 3、账号不存在或密码不正确统一返回同一句提示，避免被用来枚举后台账号，并累计失败次数
        if (admin == null || !passwordEncoder.matches(dto.password(), admin.getPasswordHash())) {
            adminLoginGuard.recordFailure(username);
            throw new BusinessException(ErrorCode.BAD_REQUEST, "账号或密码不正确");
        }
        // 4、密码校验通过后立即清零连续失败计数
        adminLoginGuard.reset(username);
        // 5、密码正确但账号被禁用时明确拒绝登录
        if (STATUS_DISABLED.equalsIgnoreCase(admin.getStatus())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "该管理员账号已被禁用，请联系超级管理员");
        }
        // 6、记录本次登录时间，方便后台审计
        LocalDateTime now = LocalDateTime.now();
        admin.setLastLoginAt(now);
        sysAdminMapper.updateById(admin);
        // 7、签发管理端令牌，令牌中同时包含统一角色与细分角色编码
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
        SysAdmin admin = requireActiveCurrentAdmin();
        return toProfileVO(admin);
    }

    /**
     * 更新当前登录管理员的真实姓名
     *
     * @param dto 资料修改入参
     * @return 更新后的管理员基础信息
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminProfileVO updateProfile(UpdateAdminProfileDTO dto) {
        // 1、校验并取出当前登录管理员实体（不信任前端传参 ID）
        SysAdmin admin = requireActiveCurrentAdmin();
        // 2、更新真实姓名并持久化
        admin.setRealName(dto.realName().trim());
        sysAdminMapper.updateById(admin);
        return toProfileVO(admin);
    }

    /**
     * 校验原密码并修改当前管理员登录密码，成功后拉黑当前令牌强制重新登录
     *
     * @param dto                 改密入参
     * @param authorizationHeader 请求头里的 Authorization 原文
     * @author xiaoqi
     * @date 2026-12-04
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(ChangeAdminPasswordDTO dto, String authorizationHeader) {
        // 1、校验并取出当前登录管理员实体
        SysAdmin admin = requireActiveCurrentAdmin();
        // 2、核验原密码是否一致
        if (!passwordEncoder.matches(dto.oldPassword(), admin.getPasswordHash())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "原密码不正确");
        }
        // 3、禁止新旧密码完全一致，避免无效改密
        if (dto.newPassword().equals(dto.oldPassword())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "新密码不能与原密码相同");
        }
        // 4、使用 BCrypt 重新哈希密码并落库
        admin.setPasswordHash(passwordEncoder.encode(dto.newPassword()));
        sysAdminMapper.updateById(admin);
        // 5、作废当前会话令牌，防止旧令牌继续访问
        logout(authorizationHeader);
    }

    /**
     * 从安全上下文获取当前管理员并核验账号存在且处于启用状态
     *
     * @return 当前有效的管理员实体
     * @author xiaoqi
     * @date 2026-12-04
     */
    private SysAdmin requireActiveCurrentAdmin() {
        Long adminId = SecurityUserContext.getCurrentUserId();
        SysAdmin admin = sysAdminMapper.selectById(adminId);
        if (admin == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (STATUS_DISABLED.equalsIgnoreCase(admin.getStatus())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "该管理员账号已被禁用，请联系超级管理员");
        }
        return admin;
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
