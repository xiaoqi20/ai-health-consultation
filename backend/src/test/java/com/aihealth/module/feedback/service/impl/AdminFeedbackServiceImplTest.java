package com.aihealth.module.feedback.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.feedback.dto.HandleFeedbackDTO;
import com.aihealth.module.feedback.entity.UserFeedback;
import com.aihealth.module.feedback.mapper.UserFeedbackMapper;
import com.aihealth.module.feedback.vo.AdminFeedbackVO;
import com.aihealth.module.library.entity.HealthFile;
import com.aihealth.module.library.mapper.HealthFileMapper;
import com.aihealth.module.library.service.LocalFileStorageService;
import com.aihealth.module.library.vo.FileDownloadPayload;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;

/**
 * 管理端用户意见反馈运营服务单元测试
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class AdminFeedbackServiceImplTest {

    @Mock
    private UserFeedbackMapper userFeedbackMapper;
    @Mock
    private HealthFileMapper healthFileMapper;
    @Mock
    private LocalFileStorageService localFileStorageService;
    @Mock
    private UserService userService;

    private AdminFeedbackServiceImpl adminFeedbackService;

    @BeforeAll
    static void initMyBatisPlusCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, UserFeedback.class);
        TableInfoHelper.initTableInfo(assistant, HealthFile.class);
    }

    @BeforeEach
    void setUp() {
        adminFeedbackService = new AdminFeedbackServiceImpl(
                userFeedbackMapper,
                healthFileMapper,
                localFileStorageService,
                userService
        );
    }

    @Test
    @DisplayName("分页查询反馈工单应批量组装脱敏手机号与图片附件 ID 列表")
    void shouldPageFeedbacksWithMaskedPhoneAndImageIds() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 11, 0, 0);
        UserFeedback feedback = UserFeedback.builder()
                .id(10L)
                .userId(101L)
                .content("血压曲线导出建议支持图片保存")
                .contact("wx_health01")
                .status("PENDING")
                .createdAt(now)
                .updatedAt(now)
                .build();

        Page<UserFeedback> page = new Page<>(1, 10);
        page.setRecords(List.of(feedback));
        page.setTotal(1L);
        when(userFeedbackMapper.selectPage(any(), any())).thenReturn(page);
        when(userService.getMaskedPhoneMapByIds(Set.of(101L))).thenReturn(Map.of(101L, "138****5678"));

        HealthFile img1 = new HealthFile();
        img1.setId(501L);
        img1.setBizId(10L);
        HealthFile img2 = new HealthFile();
        img2.setId(502L);
        img2.setBizId(10L);
        when(healthFileMapper.selectList(any())).thenReturn(List.of(img1, img2));

        PageVO<AdminFeedbackVO> result = adminFeedbackService.pageFeedbacks("血压", "PENDING", 1, 10);

        assertThat(result.total()).isEqualTo(1L);
        AdminFeedbackVO vo = result.list().get(0);
        assertThat(vo.userPhoneMasked()).isEqualTo("138****5678");
        assertThat(vo.imageFileIds()).containsExactly(501L, 502L);
        assertThat(vo.handledAt()).isNull();
    }

    @Test
    @DisplayName("处理反馈应更新处理人、状态与回复内容，并拒绝回退至 PENDING")
    void shouldHandleFeedbackAndRejectPendingTarget() {
        UserFeedback existing = UserFeedback.builder()
                .id(10L)
                .userId(101L)
                .content("反馈内容")
                .status("PENDING")
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        when(userFeedbackMapper.selectById(10L)).thenReturn(existing);
        when(userService.getMaskedPhoneMapByIds(List.of(101L))).thenReturn(Map.of(101L, "138****5678"));
        when(healthFileMapper.selectList(any())).thenReturn(List.of());

        HandleFeedbackDTO dto = new HandleFeedbackDTO();
        dto.setStatus("RESOLVED");
        dto.setAdminReply("感谢反馈，已在下个版本排期支持长图导出。");

        AdminFeedbackVO handled = adminFeedbackService.handleFeedback(10L, dto, 2L);
        assertThat(handled.status()).isEqualTo("RESOLVED");
        assertThat(handled.handledBy()).isEqualTo(2L);
        assertThat(handled.handledAt()).isNotBlank();
        verify(userFeedbackMapper).updateById(existing);

        HandleFeedbackDTO invalidDto = new HandleFeedbackDTO();
        invalidDto.setStatus("PENDING");
        invalidDto.setAdminReply("测试回退");
        assertThatThrownBy(() -> adminFeedbackService.handleFeedback(10L, invalidDto, 2L))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.BAD_REQUEST.getCode());
    }

    @Test
    @DisplayName("预览图片仅放行已绑定反馈的 FEEDBACK 附件，禁止越权访问其他业务附件")
    void shouldRestrictPreviewToBoundFeedbackImages() {
        HealthFile nonFeedback = new HealthFile();
        nonFeedback.setId(901L);
        nonFeedback.setBizType("HEALTH_DOC");
        nonFeedback.setBizId(88L);
        when(healthFileMapper.selectById(901L)).thenReturn(nonFeedback);

        assertThatThrownBy(() -> adminFeedbackService.previewFeedbackFile(901L))
                .isInstanceOf(BusinessException.class)
                .extracting("code")
                .isEqualTo(ErrorCode.BAD_REQUEST.getCode());

        HealthFile validImg = new HealthFile();
        validImg.setId(902L);
        validImg.setBizType("FEEDBACK");
        validImg.setBizId(10L);
        validImg.setOriginalName("screenshot.png");
        validImg.setMimeType("image/png");
        validImg.setFileSize(12L);
        validImg.setStorageKey("feedback/101/20261206/abc.png");
        when(healthFileMapper.selectById(902L)).thenReturn(validImg);
        when(localFileStorageService.loadAsResource("feedback/101/20261206/abc.png"))
                .thenReturn(new ByteArrayResource(new byte[]{1, 2, 3}));

        FileDownloadPayload payload = adminFeedbackService.previewFeedbackFile(902L);
        assertThat(payload.mimeType()).isEqualTo("image/png");
        assertThat(payload.fileName()).isEqualTo("screenshot.png");
    }
}
