package com.aihealth.module.feedback.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.feedback.dto.CreateFeedbackDTO;
import com.aihealth.module.feedback.entity.UserFeedback;
import com.aihealth.module.feedback.mapper.UserFeedbackMapper;
import com.aihealth.module.feedback.service.impl.FeedbackServiceImpl;
import com.aihealth.module.feedback.vo.FeedbackFileVO;
import com.aihealth.module.feedback.vo.UserFeedbackVO;
import com.aihealth.module.library.entity.HealthFile;
import com.aihealth.module.library.mapper.HealthFileMapper;
import com.aihealth.module.library.service.LocalFileStorageService;
import com.aihealth.module.library.service.LocalFileStorageService.StoredFileMeta;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import com.aihealth.config.AppProperties;

/**
 * 患者端意见反馈业务服务单元测试（验证图片上传、提交绑定、越权隔离、上限拦截及分页组装）
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@ExtendWith(MockitoExtension.class)
class FeedbackServiceImplTest {

    @Mock
    private UserFeedbackMapper userFeedbackMapper;

    @Mock
    private HealthFileMapper healthFileMapper;

    @Mock
    private LocalFileStorageService localFileStorageService;

    private FeedbackServiceImpl feedbackService;

    @BeforeAll
    static void initMyBatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, UserFeedback.class);
        TableInfoHelper.initTableInfo(assistant, HealthFile.class);
    }

    @BeforeEach
    void setUp() {
        feedbackService = new FeedbackServiceImpl(userFeedbackMapper, healthFileMapper, localFileStorageService);
    }

    @Test
    @DisplayName("上传反馈图片应落盘并保存 FEEDBACK 待绑定附件记录")
    void shouldUploadFeedbackImageAndSaveFileRecord() {
        MockMultipartFile image = new MockMultipartFile("file", "screen.png", "image/png", new byte[]{1, 2, 3});
        when(localFileStorageService.storeFeedbackImage(101L, image, "screen.png"))
                .thenReturn(new StoredFileMeta("screen.png", "feedback/101/20261205/abc.png", "png", "image/png", 1024L));
        doAnswer(invocation -> {
            HealthFile entity = invocation.getArgument(0);
            entity.setId(501L);
            return 1;
        }).when(healthFileMapper).insert(any(HealthFile.class));

        FeedbackFileVO result = feedbackService.uploadFeedbackImage(101L, image, "screen.png");

        assertThat(result.fileId()).isEqualTo(501L);
        assertThat(result.originalName()).isEqualTo("screen.png");
        assertThat(result.fileExt()).isEqualTo("png");
        assertThat(result.fileSize()).isEqualTo(1024L);
    }

    @Test
    @DisplayName("提交带图反馈应落库并原子绑定本人刚上传的附件（自动去重）")
    void shouldCreateFeedbackAndBindOwnedImages() {
        HealthFile file1 = ownedPendingFile(11L, 101L, "FEEDBACK", null);
        HealthFile file2 = ownedPendingFile(12L, 101L, "FEEDBACK", null);
        when(healthFileMapper.selectById(11L)).thenReturn(file1);
        when(healthFileMapper.selectById(12L)).thenReturn(file2);
        doAnswer(invocation -> {
            UserFeedback entity = invocation.getArgument(0);
            entity.setId(88L);
            return 1;
        }).when(userFeedbackMapper).insert(any(UserFeedback.class));

        CreateFeedbackDTO dto = new CreateFeedbackDTO();
        dto.setContent("  希望增加用药打卡提醒铃声提示  ");
        dto.setContact("  13800138000  ");
        dto.setImageFileIds(List.of(11L, 12L, 11L));

        UserFeedbackVO vo = feedbackService.createFeedback(101L, dto);

        assertThat(vo.id()).isEqualTo(88L);
        assertThat(vo.content()).isEqualTo("希望增加用药打卡提醒铃声提示");
        assertThat(vo.contact()).isEqualTo("13800138000");
        assertThat(vo.status()).isEqualTo("PENDING");
        assertThat(vo.statusLabel()).isEqualTo("待处理");
        assertThat(vo.imageFileIds()).containsExactly(11L, 12L);
        assertThat(file1.getBizId()).isEqualTo(88L);
        assertThat(file2.getBizId()).isEqualTo(88L);
        verify(healthFileMapper, times(2)).updateById(any(HealthFile.class));
    }

    @Test
    @DisplayName("使用他人图片、非反馈图片、已绑定图片或超过 4 张应拒绝提交")
    void shouldRejectUnauthorizedOrInvalidAttachments() {
        // 他人图片
        HealthFile otherUserFile = ownedPendingFile(21L, 999L, "FEEDBACK", null);
        when(healthFileMapper.selectById(21L)).thenReturn(otherUserFile);
        CreateFeedbackDTO otherDto = new CreateFeedbackDTO();
        otherDto.setContent("测试反馈");
        otherDto.setImageFileIds(List.of(21L));
        assertThatThrownBy(() -> feedbackService.createFeedback(101L, otherDto))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不存在或无权使用");

        // 资料库类型或已占用图片
        HealthFile docFile = ownedPendingFile(22L, 101L, "HEALTH_DOC", null);
        when(healthFileMapper.selectById(22L)).thenReturn(docFile);
        CreateFeedbackDTO wrongTypeDto = new CreateFeedbackDTO();
        wrongTypeDto.setContent("测试反馈");
        wrongTypeDto.setImageFileIds(List.of(22L));
        assertThatThrownBy(() -> feedbackService.createFeedback(101L, wrongTypeDto))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("反馈图片");

        HealthFile boundFile = ownedPendingFile(23L, 101L, "FEEDBACK", 77L);
        when(healthFileMapper.selectById(23L)).thenReturn(boundFile);
        CreateFeedbackDTO boundDto = new CreateFeedbackDTO();
        boundDto.setContent("测试反馈");
        boundDto.setImageFileIds(List.of(23L));
        assertThatThrownBy(() -> feedbackService.createFeedback(101L, boundDto))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("刚上传");

        // 超过 4 张拦截
        CreateFeedbackDTO tooManyDto = new CreateFeedbackDTO();
        tooManyDto.setContent("测试反馈");
        tooManyDto.setImageFileIds(List.of(1L, 2L, 3L, 4L, 5L));
        assertThatThrownBy(() -> feedbackService.createFeedback(101L, tooManyDto))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("最多上传 4 张");

        verify(userFeedbackMapper, never()).insert(any(UserFeedback.class));
    }

    @Test
    @DisplayName("分页查询我的反馈应批量组装关联图片列表与中文状态")
    void shouldListMyFeedbacksWithImages() {
        UserFeedback item1 = UserFeedback.builder()
                .id(10L)
                .userId(101L)
                .content("问诊加载很快")
                .contact("")
                .status("RESOLVED")
                .adminReply("感谢认可")
                .createdAt(LocalDateTime.of(2026, 12, 5, 10, 0))
                .handledAt(LocalDateTime.of(2026, 12, 5, 11, 0))
                .build();
        Page<UserFeedback> mockPage = new Page<>(1, 10);
        mockPage.setTotal(1);
        mockPage.setRecords(List.of(item1));
        when(userFeedbackMapper.selectPage(any(), any())).thenReturn(mockPage);

        HealthFile img1 = ownedPendingFile(301L, 101L, "FEEDBACK", 10L);
        HealthFile img2 = ownedPendingFile(302L, 101L, "FEEDBACK", 10L);
        when(healthFileMapper.selectList(any())).thenReturn(List.of(img1, img2));

        PageVO<UserFeedbackVO> page = feedbackService.listMyFeedbacks(101L, 1, 10);

        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.list()).hasSize(1);
        UserFeedbackVO first = page.list().get(0);
        assertThat(first.statusLabel()).isEqualTo("已处理");
        assertThat(first.adminReply()).isEqualTo("感谢认可");
        assertThat(first.imageFileIds()).containsExactly(301L, 302L);
    }

    @Test
    @DisplayName("真实图片存储应支持 PNG/JPG/WEBP 魔数并拒绝伪装 PDF 文件")
    void shouldValidateFeedbackImageMagicHeader(@TempDir Path tempDir) {
        AppProperties properties = new AppProperties();
        properties.getStorage().setUploadDir(tempDir.toString());
        LocalFileStorageService realStorage = new LocalFileStorageService(properties);

        byte[] pngHeader = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2};
        MockMultipartFile validPng = new MockMultipartFile("file", "ok.png", "image/png", pngHeader);
        StoredFileMeta meta = realStorage.storeFeedbackImage(101L, validPng, "ok.png");
        assertThat(meta.fileExt()).isEqualTo("png");
        assertThat(meta.storageKey()).startsWith("feedback/101/");

        byte[] pdfHeader = new byte[]{0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x34};
        MockMultipartFile fakeImage = new MockMultipartFile("file", "fake.png", "image/png", pdfHeader);
        assertThatThrownBy(() -> realStorage.storeFeedbackImage(101L, fakeImage, "fake.png"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("JPG、PNG 或 WEBP");
    }

    private HealthFile ownedPendingFile(Long id, Long userId, String bizType, Long bizId) {
        HealthFile file = new HealthFile();
        file.setId(id);
        file.setUserId(userId);
        file.setBizType(bizType);
        file.setBizId(bizId);
        file.setDeleted(0);
        return file;
    }
}
