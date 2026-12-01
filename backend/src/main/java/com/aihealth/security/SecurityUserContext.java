package com.aihealth.security;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 获取当前登录用户信息的工具类（必须从 Token 上下文里拿 userId，不能信前端传过来的 userId）
 *
 * @author xiaoqi
 * @date 2026-11-30
 */
public final class SecurityUserContext {

    private SecurityUserContext() {
    }

    /**
     * 取出当前登录的用户对象，没登录就直接抛未登录异常
     *
     * @return 当前登录用户信息
     * @author xiaoqi
     * @date 2026-11-30
     */
    public static LoginUser getCurrentUser() {
        // 1、从安全上下文里拿出认证对象
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        // 2、确认已经登录并且里面存放的是 LoginUser 对象
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof LoginUser loginUser)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return loginUser;
    }

    /**
     * 直接拿到当前登录用户的 ID
     *
     * @return 当前用户主键 ID
     * @author xiaoqi
     * @date 2026-11-30
     */
    public static Long getCurrentUserId() {
        return getCurrentUser().userId();
    }
}
