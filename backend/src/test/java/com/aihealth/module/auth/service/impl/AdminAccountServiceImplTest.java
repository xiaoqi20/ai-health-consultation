package com.aihealth.module.auth.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.auth.dto.CreateAdminAccountDTO;
import com.aihealth.module.auth.dto.ResetAdminPasswordDTO;
import com.aihealth.module.auth.dto.UpdateAdminAccountDTO;
import com.aihealth.module.auth.entity.SysAdmin;
import com.aihealth.module.auth.mapper.SysAdminMapper;
import com.aihealth.module.auth.vo.AdminAccountVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 超级管理员后台账号运营服务单元测试
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class AdminAccountServiceImplTest {

    @Mock
    private SysAdminMapper sysAdminMapper;

    private PasswordEncoder passwordEncoder;
    private AdminAccountServiceImpl adminAccountService;

    @BeforeAll
    static void initMyBatisPlusCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SysAdmin.class);
    }

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        adminAccountService = new AdminAccountServiceImpl(sysAdminMapper, passwordEncoder);
    }

    @Test
    @DisplayName("实时权限校验应拦截非 SUPER_ADMIN 或已禁用操作者")
    void shouldRejectNonSuperAdminOperator() {
        SysAdmin contentAdmin = buildAdmin(2L, "content_admin", "CONTENT_ADMIN", "ACTIVE");
        when(sysAdminMapper.selectById(2L)).thenReturn(contentAdmin);

        assertThatThrownBy(() -> adminAccountService.pageAccounts(2L, null, null, null, 1, 10))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.FORBIDDEN.getCode());
    }

    @Test
    @DisplayName("超管分页查询与新增账号应脱敏密码哈希并对重名账号进行拦截")
    void shouldPageCreateAndRejectDuplicateUsername() {
        SysAdmin operator = buildAdmin(1L, "admin", "SUPER_ADMIN", "ACTIVE");
        when(sysAdminMapper.selectById(1L)).thenReturn(operator);

        Page<SysAdmin> page = new Page<>(1, 10);
        page.setRecords(List.of(operator));
        page.setTotal(1L);
        when(sysAdminMapper.selectPage(any(), any())).thenReturn(page);

        PageVO<AdminAccountVO> pageResult = adminAccountService.pageAccounts(1L, "admin", "SUPER_ADMIN", "ACTIVE", 1, 10);
        assertThat(pageResult.total()).isEqualTo(1L);
        assertThat(pageResult.list().get(0).username()).isEqualTo("admin");

        when(sysAdminMapper.countAllByUsername("ops_user")).thenReturn(0L);
        doAnswer(invocation -> {
            SysAdmin inserted = invocation.getArgument(0);
            inserted.setId(5L);
            assertThat(passwordEncoder.matches("Secret123", inserted.getPasswordHash())).isTrue();
            return 1;
        }).when(sysAdminMapper).insert(any(SysAdmin.class));

        CreateAdminAccountDTO createDto = new CreateAdminAccountDTO();
        createDto.setUsername("ops_user");
        createDto.setPassword("Secret123");
        createDto.setRealName("运营专员");
        createDto.setRoleCode("CONTENT_ADMIN");
        AdminAccountVO created = adminAccountService.createAccount(1L, createDto);
        assertThat(created.id()).isEqualTo(5L);
        assertThat(created.status()).isEqualTo("ACTIVE");

        when(sysAdminMapper.countAllByUsername("admin")).thenReturn(1L);
        createDto.setUsername("admin");
        assertThatThrownBy(() -> adminAccountService.createAccount(1L, createDto))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.BAD_REQUEST.getCode());
    }

    @Test
    @DisplayName("应禁止禁用或降级自身、保护最后一名活跃超管，并支持重置他人密码")
    void shouldProtectSelfLastSuperAdminAndResetPassword() {
        SysAdmin superAdmin = buildAdmin(1L, "admin", "SUPER_ADMIN", "ACTIVE");
        SysAdmin otherSuper = buildAdmin(3L, "admin2", "SUPER_ADMIN", "ACTIVE");
        when(sysAdminMapper.selectById(1L)).thenReturn(superAdmin);
        when(sysAdminMapper.selectById(3L)).thenReturn(otherSuper);

        UpdateAdminAccountDTO disableSelf = new UpdateAdminAccountDTO();
        disableSelf.setRealName("系统超级管理员");
        disableSelf.setRoleCode("SUPER_ADMIN");
        disableSelf.setStatus("DISABLED");
        assertThatThrownBy(() -> adminAccountService.updateAccount(1L, 1L, disableSelf))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不允许禁用");

        UpdateAdminAccountDTO downgradeSelf = new UpdateAdminAccountDTO();
        downgradeSelf.setRealName("系统超级管理员");
        downgradeSelf.setRoleCode("CONTENT_ADMIN");
        downgradeSelf.setStatus("ACTIVE");
        assertThatThrownBy(() -> adminAccountService.updateAccount(1L, 1L, downgradeSelf))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不允许降低");

        // 模拟系统中仅剩 1 名活跃超管时阻止降级目标超管
        when(sysAdminMapper.selectCount(any())).thenReturn(1L);
        UpdateAdminAccountDTO downgradeLast = new UpdateAdminAccountDTO();
        downgradeLast.setRealName("二号超管");
        downgradeLast.setRoleCode("CONTENT_ADMIN");
        downgradeLast.setStatus("ACTIVE");
        assertThatThrownBy(() -> adminAccountService.updateAccount(1L, 3L, downgradeLast))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("至少需要保留 1 名");

        ResetAdminPasswordDTO resetDto = new ResetAdminPasswordDTO();
        resetDto.setNewPassword("NewPass999");
        adminAccountService.resetPassword(1L, 3L, resetDto);
        assertThat(passwordEncoder.matches("NewPass999", otherSuper.getPasswordHash())).isTrue();
        verify(sysAdminMapper).updateById(otherSuper);
    }

    private SysAdmin buildAdmin(Long id, String username, String roleCode, String status) {
        SysAdmin admin = new SysAdmin();
        admin.setId(id);
        admin.setUsername(username);
        admin.setRealName(username);
        admin.setRoleCode(roleCode);
        admin.setStatus(status);
        admin.setPasswordHash("hashed");
        admin.setDeleted(0);
        admin.setCreatedAt(LocalDateTime.now());
        admin.setUpdatedAt(LocalDateTime.now());
        return admin;
    }
}
