package com.aihealth.module.auth.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.auth.dto.CreateAdminAccountDTO;
import com.aihealth.module.auth.dto.ResetAdminPasswordDTO;
import com.aihealth.module.auth.dto.UpdateAdminAccountDTO;
import com.aihealth.module.auth.entity.SysAdmin;
import com.aihealth.module.auth.enums.AdminAccountStatus;
import com.aihealth.module.auth.enums.AdminRoleCode;
import com.aihealth.module.auth.mapper.SysAdminMapper;
import com.aihealth.module.auth.service.AdminAccountService;
import com.aihealth.module.auth.vo.AdminAccountVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 超级管理员专属后台账号管理服务实现
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class AdminAccountServiceImpl implements AdminAccountService {

    private final SysAdminMapper sysAdminMapper;
    private final PasswordEncoder passwordEncoder;

    /**
     * 分页查询后台管理员账号列表，实时校验操作者超级管理员权限
     *
     * @param currentAdminId 当前操作管理员 ID
     * @param keyword        可选关键词
     * @param roleCode       可选角色编码
     * @param status         可选账号状态
     * @param pageNum        页码
     * @param pageSize       每页条数
     * @return 管理员账号分页视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public PageVO<AdminAccountVO> pageAccounts(
            Long currentAdminId,
            String keyword,
            String roleCode,
            String status,
            int pageNum,
            int pageSize
    ) {
        // 1、实时校验当前操作者仍处于启用状态的超级管理员
        requireActiveSuperAdmin(currentAdminId);

        // 2、规范化分页与筛选参数并校验枚举合法性
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(100, Math.max(1, pageSize));
        AdminRoleCode roleEnum = roleCode == null || roleCode.isBlank() ? null : AdminRoleCode.fromCode(roleCode);
        AdminAccountStatus statusEnum = status == null || status.isBlank() ? null : AdminAccountStatus.fromCode(status);
        String trimmedKeyword = keyword == null ? "" : keyword.trim();

        // 3、组装分页查询条件，按主键顺序稳定排序
        LambdaQueryWrapper<SysAdmin> wrapper = new LambdaQueryWrapper<SysAdmin>()
                .eq(roleEnum != null, SysAdmin::getRoleCode, roleEnum == null ? null : roleEnum.name())
                .eq(statusEnum != null, SysAdmin::getStatus, statusEnum == null ? null : statusEnum.name());

        if (!trimmedKeyword.isEmpty()) {
            wrapper.and(q -> q.like(SysAdmin::getUsername, trimmedKeyword)
                    .or()
                    .like(SysAdmin::getRealName, trimmedKeyword));
        }
        wrapper.orderByAsc(SysAdmin::getId);

        Page<SysAdmin> pageResult = sysAdminMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<AdminAccountVO> items = pageResult.getRecords().stream()
                .map(AdminAccountVO::from)
                .toList();
        return new PageVO<>(items, pageResult.getTotal(), safePageNum, safePageSize);
    }

    /**
     * 新增后台管理员账号（包含登录账号唯一性检查与密码加密存储）
     *
     * @param currentAdminId 当前操作管理员 ID
     * @param dto            新增管理员参数
     * @return 新建后的管理员账号视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminAccountVO createAccount(Long currentAdminId, CreateAdminAccountDTO dto) {
        // 1、校验超级管理员身份与角色/状态枚举
        requireActiveSuperAdmin(currentAdminId);
        AdminRoleCode targetRole = AdminRoleCode.fromCode(dto.getRoleCode());
        AdminAccountStatus targetStatus = dto.getStatus() == null || dto.getStatus().isBlank()
                ? AdminAccountStatus.ACTIVE
                : AdminAccountStatus.fromCode(dto.getStatus());

        // 2、规范化登录账号并在写库前校验全局唯一性（含历史已删记录）
        String username = dto.getUsername().trim();
        if (sysAdminMapper.countAllByUsername(username) > 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "登录账号已存在：" + username);
        }

        // 3、加密初始密码并插入管理员记录，并发冲突时转换友好提示
        LocalDateTime now = LocalDateTime.now();
        SysAdmin entity = new SysAdmin();
        entity.setUsername(username);
        entity.setPasswordHash(passwordEncoder.encode(dto.getPassword()));
        entity.setRealName(dto.getRealName().trim());
        entity.setRoleCode(targetRole.name());
        entity.setStatus(targetStatus.name());
        entity.setDeleted(0);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);

        try {
            sysAdminMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "登录账号已存在：" + username);
        }
        return AdminAccountVO.from(entity);
    }

    /**
     * 修改指定管理员的姓名、角色与启停状态，防止停用或降级自身及移除最后一名活跃超级管理员
     *
     * @param currentAdminId 当前操作管理员 ID
     * @param targetId       目标管理员 ID
     * @param dto            修改参数
     * @return 更新后的管理员账号视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminAccountVO updateAccount(Long currentAdminId, Long targetId, UpdateAdminAccountDTO dto) {
        // 1、校验当前操作者权限与目标账号是否存在
        requireActiveSuperAdmin(currentAdminId);
        SysAdmin target = requireTargetAdmin(targetId);

        AdminRoleCode newRole = AdminRoleCode.fromCode(dto.getRoleCode());
        AdminAccountStatus newStatus = AdminAccountStatus.fromCode(dto.getStatus());

        // 2、防止误禁用或降级当前正在操作的本人账号
        if (Objects.equals(currentAdminId, targetId)) {
            if (newStatus == AdminAccountStatus.DISABLED) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "不允许禁用当前正在登录的管理员账号");
            }
            if (newRole != AdminRoleCode.SUPER_ADMIN) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "不允许降低当前正在登录账号的超级管理员权限");
            }
        }

        // 3、如果原账号是活跃超级管理员且本次将被停用或降级，校验系统仍保留其他活跃超级管理员
        boolean wasActiveSuper = AdminRoleCode.SUPER_ADMIN.name().equals(target.getRoleCode())
                && AdminAccountStatus.ACTIVE.name().equals(target.getStatus());
        boolean willBeActiveSuper = newRole == AdminRoleCode.SUPER_ADMIN && newStatus == AdminAccountStatus.ACTIVE;
        if (wasActiveSuper && !willBeActiveSuper) {
            long activeSuperCount = sysAdminMapper.selectCount(
                    new LambdaQueryWrapper<SysAdmin>()
                            .eq(SysAdmin::getRoleCode, AdminRoleCode.SUPER_ADMIN.name())
                            .eq(SysAdmin::getStatus, AdminAccountStatus.ACTIVE.name())
            );
            if (activeSuperCount <= 1) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "系统至少需要保留 1 名启用状态的超级管理员");
            }
        }

        // 4、保存修改后的姓名、角色和启停状态
        target.setRealName(dto.getRealName().trim());
        target.setRoleCode(newRole.name());
        target.setStatus(newStatus.name());
        target.setUpdatedAt(LocalDateTime.now());
        sysAdminMapper.updateById(target);
        return AdminAccountVO.from(target);
    }

    /**
     * 为指定管理员账号重置登录密码
     *
     * @param currentAdminId 当前操作管理员 ID
     * @param targetId       目标管理员 ID
     * @param dto            新密码载荷
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(Long currentAdminId, Long targetId, ResetAdminPasswordDTO dto) {
        requireActiveSuperAdmin(currentAdminId);
        SysAdmin target = requireTargetAdmin(targetId);

        target.setPasswordHash(passwordEncoder.encode(dto.getNewPassword()));
        target.setUpdatedAt(LocalDateTime.now());
        sysAdminMapper.updateById(target);
    }

    /**
     * 实时查库校验当前登录人是否仍为启用状态的超级管理员
     *
     * @param currentAdminId 当前操作管理员 ID
     * @author xiaoqi
     * @date 2026-12-06
     */
    private void requireActiveSuperAdmin(Long currentAdminId) {
        if (currentAdminId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        SysAdmin operator = sysAdminMapper.selectById(currentAdminId);
        if (operator == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "管理员账号不存在或登录态已失效");
        }
        if (!AdminAccountStatus.ACTIVE.name().equalsIgnoreCase(operator.getStatus())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "当前管理员账号已被禁用");
        }
        if (!AdminRoleCode.SUPER_ADMIN.name().equalsIgnoreCase(operator.getRoleCode())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅超级管理员可执行后台账号运营操作");
        }
    }

    /**
     * 校验目标管理员账号是否存在
     *
     * @param targetId 目标管理员主键 ID
     * @return 目标管理员实体
     * @author xiaoqi
     * @date 2026-12-06
     */
    private SysAdmin requireTargetAdmin(Long targetId) {
        SysAdmin target = sysAdminMapper.selectById(targetId);
        if (target == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "未找到对应的管理员账号");
        }
        return target;
    }
}
