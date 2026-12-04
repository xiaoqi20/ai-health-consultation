package com.aihealth.module.auth.service;

import com.aihealth.module.auth.dto.AdminLoginDTO;
import com.aihealth.module.auth.vo.AdminLoginVO;
import com.aihealth.module.auth.vo.AdminProfileVO;

/**
 * 管理端登录、退出与当前管理员信息服务接口
 *
 * @author xiaoqi
 * @date 2026-12-04
 */
public interface AdminAuthService {

    /**
     * 管理员账号密码登录
     *
     * @param dto 管理员登录入参
     * @return 管理端 JWT 令牌与管理员基础信息
     * @author xiaoqi
     * @date 2026-12-04
     */
    AdminLoginVO login(AdminLoginDTO dto);

    /**
     * 退出当前管理员账号，让当前令牌立即失效
     *
     * @param authorizationHeader 请求头里的 Authorization 原文
     * @author xiaoqi
     * @date 2026-12-04
     */
    void logout(String authorizationHeader);

    /**
     * 查询当前登录管理员的信息
     *
     * @return 当前管理员基础信息
     * @author xiaoqi
     * @date 2026-12-04
     */
    AdminProfileVO getCurrentAdmin();
}
