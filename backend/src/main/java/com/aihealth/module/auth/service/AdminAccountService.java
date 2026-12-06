package com.aihealth.module.auth.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.auth.dto.CreateAdminAccountDTO;
import com.aihealth.module.auth.dto.ResetAdminPasswordDTO;
import com.aihealth.module.auth.dto.UpdateAdminAccountDTO;
import com.aihealth.module.auth.vo.AdminAccountVO;

/**
 * 超级管理员专属后台账号管理服务接口
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
public interface AdminAccountService {

    /**
     * 分页查询后台管理员账号列表
     *
     * @param currentAdminId 当前操作管理员 ID
     * @param keyword        可选关键词（账号名或真实姓名）
     * @param roleCode       可选角色编码
     * @param status         可选账号状态
     * @param pageNum        页码（从 1 开始）
     * @param pageSize       每页条数
     * @return 管理员账号分页视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    PageVO<AdminAccountVO> pageAccounts(
            Long currentAdminId,
            String keyword,
            String roleCode,
            String status,
            int pageNum,
            int pageSize
    );

    /**
     * 新增后台管理员账号
     *
     * @param currentAdminId 当前操作管理员 ID
     * @param dto            新增管理员参数
     * @return 新建后的管理员账号视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminAccountVO createAccount(Long currentAdminId, CreateAdminAccountDTO dto);

    /**
     * 修改指定管理员的姓名、角色与启停状态
     *
     * @param currentAdminId 当前操作管理员 ID
     * @param targetId       目标管理员 ID
     * @param dto            修改参数
     * @return 更新后的管理员账号视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminAccountVO updateAccount(Long currentAdminId, Long targetId, UpdateAdminAccountDTO dto);

    /**
     * 重置指定管理员登录密码
     *
     * @param currentAdminId 当前操作管理员 ID
     * @param targetId       目标管理员 ID
     * @param dto            新密码参数
     * @author xiaoqi
     * @date 2026-12-06
     */
    void resetPassword(Long currentAdminId, Long targetId, ResetAdminPasswordDTO dto);
}
