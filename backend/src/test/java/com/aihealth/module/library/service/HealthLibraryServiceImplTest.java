package com.aihealth.module.library.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.config.AppProperties;
import com.aihealth.module.auth.vo.LibraryTagSummaryVO;
import com.aihealth.module.library.client.AiDocumentParseGatewayClient;
import com.aihealth.module.library.client.DocumentParseGatewayRequest;
import com.aihealth.module.library.client.DocumentParseGatewayResponse;
import com.aihealth.module.library.dto.CreateHealthDocDTO;
import com.aihealth.module.library.entity.HealthDoc;
import com.aihealth.module.library.entity.HealthFile;
import com.aihealth.module.library.mapper.HealthDocMapper;
import com.aihealth.module.library.mapper.HealthFileMapper;
import com.aihealth.module.library.service.impl.HealthLibraryServiceImpl;
import com.aihealth.module.library.vo.FileDownloadPayload;
import com.aihealth.module.library.vo.HealthDocDetailVO;
import com.aihealth.module.library.vo.HealthDocVO;
import com.aihealth.module.library.vo.HealthFileVO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Executor;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

/**
 * 健康资料库服务与本地安全存储单元测试
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@ExtendWith(MockitoExtension.class)
class HealthLibraryServiceImplTest {

    @TempDir
    Path tempUploadDir;

    @Mock
    private HealthDocMapper healthDocMapper;
    @Mock
    private HealthFileMapper healthFileMapper;

    private LocalFileStorageService localFileStorageService;
    private HealthLibraryServiceImpl libraryService;

    @BeforeAll
    static void initMyBatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, HealthDoc.class);
        TableInfoHelper.initTableInfo(assistant, HealthFile.class);
    }

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        properties.getStorage().setUploadDir(tempUploadDir.toString());
        properties.getStorage().setMaxLibraryFileSizeBytes(10 * 1024 * 1024L);
        localFileStorageService = new LocalFileStorageService(properties);
        libraryService = new HealthLibraryServiceImpl(healthDocMapper, healthFileMapper, localFileStorageService);
    }

    @Test
    @DisplayName("上传真实 PDF / PNG 应通过魔数校验并落盘写库")
    void shouldUploadValidPdfAndPng() {
        byte[] pdfBytes = "%PDF-1.4\n%test-content".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile pdfFile = new MockMultipartFile(
                "file", "../hack/门诊报告.pdf", "application/pdf", pdfBytes);

        doAnswer(inv -> {
            HealthFile arg = inv.getArgument(0);
            arg.setId(88L);
            return 1;
        }).when(healthFileMapper).insert(any(HealthFile.class));

        HealthFileVO vo = libraryService.uploadFile(101L, pdfFile, null);

        assertThat(vo.fileId()).isEqualTo(88L);
        assertThat(vo.fileName()).isEqualTo("门诊报告.pdf");
        assertThat(vo.fileType()).isEqualTo("pdf");
        assertThat(vo.mimeType()).isEqualTo("application/pdf");
        assertThat(vo.previewUrl()).isEqualTo("/api/app/library/files/88/download");

        ArgumentCaptor<HealthFile> captor = ArgumentCaptor.forClass(HealthFile.class);
        verify(healthFileMapper).insert(captor.capture());
        Path storedPath = tempUploadDir.resolve(captor.getValue().getStorageKey());
        assertThat(Files.exists(storedPath)).isTrue();
    }

    @Test
    @DisplayName("伪造 PDF 后缀的纯文本或超大文件应被拒绝")
    void shouldRejectFakeExtensionAndOversizedFile() {
        MockMultipartFile fakePdf = new MockMultipartFile(
                "file", "fake.pdf", "application/pdf", "plain text not pdf".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> libraryService.uploadFile(101L, fakePdf, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("PDF、JPG 或 PNG");

        AppProperties tinyProps = new AppProperties();
        tinyProps.getStorage().setUploadDir(tempUploadDir.toString());
        tinyProps.getStorage().setMaxLibraryFileSizeBytes(8L);
        LocalFileStorageService tinyStorage = new LocalFileStorageService(tinyProps);
        HealthLibraryServiceImpl tinyService = new HealthLibraryServiceImpl(healthDocMapper, healthFileMapper, tinyStorage);

        byte[] pngHeader = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01};
        MockMultipartFile oversized = new MockMultipartFile("file", "big.png", "image/png", pngHeader);
        assertThatThrownBy(() -> tinyService.uploadFile(101L, oversized, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("超过 10MB");
    }

    @Test
    @DisplayName("新建资料时标题留空自动生成并校验未来日期与越权附件")
    void shouldCreateDocAndValidateDateAndOwnership() {
        HealthFile ownedFile = new HealthFile();
        ownedFile.setId(10L);
        ownedFile.setUserId(101L);
        ownedFile.setDocId(null);
        ownedFile.setBizType("HEALTH_DOC");
        ownedFile.setOriginalName("report.png");
        ownedFile.setFileExt("png");
        ownedFile.setMimeType("image/png");
        ownedFile.setFileSize(1024L);

        when(healthFileMapper.selectList(any())).thenReturn(List.of(ownedFile));
        doAnswer(inv -> {
            HealthDoc doc = inv.getArgument(0);
            doc.setId(500L);
            return 1;
        }).when(healthDocMapper).insert(any(HealthDoc.class));
        when(healthFileMapper.update(isNull(), any())).thenReturn(1);

        LocalDate visitDate = LocalDate.now().minusDays(3);
        HealthDocVO created = libraryService.createDoc(
                101L,
                new CreateHealthDocDTO("OUTPATIENT", visitDate, "", "复诊记录", List.of(10L))
        );

        assertThat(created.id()).isEqualTo(500L);
        assertThat(created.title()).isEqualTo("门诊病历（" + visitDate + "）");
        assertThat(created.docTypeLabel()).isEqualTo("门诊病历");
        assertThat(created.files()).hasSize(1);

        // 未来日期拒绝
        assertThatThrownBy(() -> libraryService.createDoc(
                101L,
                new CreateHealthDocDTO("OUTPATIENT", LocalDate.now().plusDays(1), "", "", List.of(10L))
        )).isInstanceOf(BusinessException.class)
                .hasMessageContaining("今天");

        // 尝试绑定他人附件返回 40300
        HealthFile otherUserFile = new HealthFile();
        otherUserFile.setId(20L);
        otherUserFile.setUserId(202L);
        otherUserFile.setBizType("HEALTH_DOC");
        when(healthFileMapper.selectList(any())).thenReturn(List.of(otherUserFile));

        assertThatThrownBy(() -> libraryService.createDoc(
                101L,
                new CreateHealthDocDTO("OUTPATIENT", visitDate, "测试", "", List.of(20L))
        )).isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
    }

    @Test
    @DisplayName("分页查询应装配关联附件并返回总数")
    void shouldListDocsWithAttachedFiles() {
        HealthDoc doc = new HealthDoc();
        doc.setId(1L);
        doc.setUserId(101L);
        doc.setTitle("门诊血常规");
        doc.setDocType("LAB_REPORT");
        doc.setVisitDate(LocalDate.now().minusDays(5));
        doc.setRemark("空腹检查");
        doc.setOcrStatus("NONE");
        doc.setCreatedAt(LocalDateTime.now());

        HealthFile file = new HealthFile();
        file.setId(9L);
        file.setUserId(101L);
        file.setDocId(1L);
        file.setOriginalName("blood.jpg");
        file.setFileExt("jpg");
        file.setMimeType("image/jpeg");
        file.setFileSize(2048L);

        doAnswer(inv -> {
            Page<HealthDoc> page = inv.getArgument(0);
            page.setRecords(List.of(doc));
            page.setTotal(1L);
            return page;
        }).when(healthDocMapper).selectPage(any(), any());
        when(healthFileMapper.selectList(any())).thenReturn(List.of(file));

        PageVO<HealthDocVO> result = libraryService.listDocs(101L, "血常规", "LAB_REPORT", 6, 1, 10);
        assertThat(result.total()).isEqualTo(1L);
        assertThat(result.list()).hasSize(1);
        assertThat(result.list().get(0).docTypeLabel()).isEqualTo("检验报告");
        assertThat(result.list().get(0).files()).hasSize(1);
    }

    @Test
    @DisplayName("查看详情、删除资料及鉴权下载应严格校验本人归属权并清理物理文件")
    void shouldEnforceOwnershipOnDetailDeleteAndDownload() throws Exception {
        Path fileDir = tempUploadDir.resolve("library/101/20261201");
        Files.createDirectories(fileDir);
        Path physicalFile = fileDir.resolve("sample.png");
        byte[] pngBytes = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        Files.write(physicalFile, pngBytes);

        HealthDoc doc = new HealthDoc();
        doc.setId(300L);
        doc.setUserId(101L);
        doc.setTitle("胸片检查");
        doc.setDocType("EXAM_REPORT");
        doc.setVisitDate(LocalDate.now());
        doc.setOcrStatus("NONE");

        HealthFile file = new HealthFile();
        file.setId(400L);
        file.setUserId(101L);
        file.setDocId(300L);
        file.setOriginalName("chest.png");
        file.setStorageKey("library/101/20261201/sample.png");
        file.setFileExt("png");
        file.setMimeType("image/png");
        file.setFileSize((long) pngBytes.length);

        when(healthDocMapper.selectById(300L)).thenReturn(doc);
        when(healthFileMapper.selectById(400L)).thenReturn(file);
        when(healthFileMapper.selectList(any())).thenReturn(List.of(file));

        // 1、他人越权查看与下载被 40300 拦截
        assertThatThrownBy(() -> libraryService.getDocDetail(202L, 300L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
        assertThatThrownBy(() -> libraryService.downloadFile(202L, 400L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));

        // 2、本人查看详情应含免责声明
        HealthDocDetailVO detail = libraryService.getDocDetail(101L, 300L);
        assertThat(detail.ocrDisclaimer()).contains("辅助检索");

        // 3、本人下载成功
        FileDownloadPayload payload = libraryService.downloadFile(101L, 400L);
        assertThat(payload.resource().exists()).isTrue();
        assertThat(payload.mimeType()).isEqualTo("image/png");

        // 4、本人删除应清理物理文件
        libraryService.deleteDoc(101L, 300L);
        verify(healthDocMapper).deleteById(300L);
        verify(healthFileMapper).delete(any());
        assertThat(Files.exists(physicalFile)).isFalse();
    }

    @Test
    @DisplayName("路径穿越 storageKey 应被安全路径校验拦截")
    void shouldBlockPathTraversalOnLoad() {
        assertThatThrownBy(() -> localFileStorageService.loadAsResource("../../etc/passwd"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
    }

    @Test
    @DisplayName("个人中心分类统计应准确汇总 4 个主分类数量")
    void shouldAggregateTagSummary() {
        HealthDoc d1 = new HealthDoc();
        d1.setDocType("OUTPATIENT");
        HealthDoc d2 = new HealthDoc();
        d2.setDocType("OUTPATIENT");
        HealthDoc d3 = new HealthDoc();
        d3.setDocType("LAB_REPORT");
        HealthDoc d4 = new HealthDoc();
        d4.setDocType("OTHER");
        when(healthDocMapper.selectList(any())).thenReturn(List.of(d1, d2, d3, d4));

        List<LibraryTagSummaryVO> summary = libraryService.getUserLibraryTagSummary(101L);

        assertThat(summary).hasSize(4);
        assertThat(summary.get(0).docType()).isEqualTo("OUTPATIENT");
        assertThat(summary.get(0).count()).isEqualTo(2L);
        assertThat(summary.get(1).docType()).isEqualTo("INPATIENT");
        assertThat(summary.get(1).count()).isEqualTo(0L);
        assertThat(summary.get(3).docType()).isEqualTo("LAB_REPORT");
        assertThat(summary.get(3).count()).isEqualTo(1L);
    }

    @Test
    @DisplayName("AI 问诊临时附件上传、清理及防越权校验应正常工作")
    void shouldUploadAndDeleteConsultTempFileSafely() throws Exception {
        byte[] pngBytes = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        MockMultipartFile file = new MockMultipartFile("file", "symptom.png", "image/png", pngBytes);

        doAnswer(inv -> {
            HealthFile entity = inv.getArgument(0);
            entity.setId(901L);
            return 1;
        }).when(healthFileMapper).insert(any(HealthFile.class));

        HealthFileVO uploaded = libraryService.uploadConsultTempFile(101L, file, "symptom.png");
        assertThat(uploaded.fileId()).isEqualTo(901L);
        assertThat(uploaded.fileType()).isEqualTo("png");

        ArgumentCaptor<HealthFile> captor = ArgumentCaptor.forClass(HealthFile.class);
        verify(healthFileMapper).insert(captor.capture());
        HealthFile saved = captor.getValue();
        assertThat(saved.getBizType()).isEqualTo("CONSULT_TEMP");
        assertThat(saved.getStorageKey()).startsWith("consult/101/");

        // 他人越权删除应被 40300 拦截
        when(healthFileMapper.selectById(901L)).thenReturn(saved);
        assertThatThrownBy(() -> libraryService.deleteConsultTempFile(202L, 901L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));

        // 本人删除应清理磁盘文件
        libraryService.deleteConsultTempFile(101L, 901L);
        verify(healthFileMapper).deleteById(901L);
        assertThat(Files.exists(tempUploadDir.resolve(saved.getStorageKey()))).isFalse();
    }

    @Test
    @DisplayName("新建资料应自动触发后台解析并回写提取结果，支持重新解析、防越权与问诊上下文透传")
    void shouldAutoParseOnCreateAndSupportReparseAndConsultContexts() throws Exception {
        AppProperties parseProps = new AppProperties();
        parseProps.getStorage().setUploadDir(tempUploadDir.toString());
        parseProps.getAi().setDocParseEnabled(true);
        AiDocumentParseGatewayClient parseGateway = Mockito.mock(AiDocumentParseGatewayClient.class);
        Executor syncExecutor = Runnable::run;

        HealthLibraryServiceImpl autoService = new HealthLibraryServiceImpl(
                healthDocMapper,
                healthFileMapper,
                localFileStorageService,
                parseGateway,
                parseProps,
                syncExecutor
        );

        String relKey = "library/101/20261215/lab.pdf";
        Path physicalFile = tempUploadDir.resolve(relKey);
        Files.createDirectories(physicalFile.getParent());
        Files.writeString(physicalFile, "%PDF-1.4\n%ok");

        HealthFile fileEntity = new HealthFile();
        fileEntity.setId(601L);
        fileEntity.setUserId(101L);
        fileEntity.setBizType("HEALTH_DOC");
        fileEntity.setDocId(null);
        fileEntity.setOriginalName("lab.pdf");
        fileEntity.setStorageKey(relKey);
        fileEntity.setFileExt("pdf");
        fileEntity.setMimeType("application/pdf");
        fileEntity.setFileSize(20L);

        HealthDoc savedDoc = new HealthDoc();
        savedDoc.setId(501L);
        savedDoc.setUserId(101L);
        savedDoc.setTitle("近期检验报告");
        savedDoc.setDocType("LAB_REPORT");
        savedDoc.setVisitDate(LocalDate.of(2026, 12, 10));
        savedDoc.setOcrStatus("SUCCESS");
        savedDoc.setOcrText("【检验指标摘录】空腹血糖 7.1 mmol/L");
        savedDoc.setCreatedAt(LocalDateTime.now());

        when(healthFileMapper.selectList(any())).thenReturn(List.of(fileEntity));
        when(healthFileMapper.update(isNull(), any())).thenReturn(1);
        doAnswer(inv -> {
            HealthDoc docArg = inv.getArgument(0);
            docArg.setId(501L);
            return 1;
        }).when(healthDocMapper).insert(any(HealthDoc.class));
        when(healthDocMapper.selectById(501L)).thenReturn(savedDoc);
        when(parseGateway.parseDocuments(any(DocumentParseGatewayRequest.class)))
                .thenReturn(
                        new DocumentParseGatewayResponse(
                                "SUCCESS", "LAB_REPORT", "GOOD", "2026-12-10", 1, 1, "共1页，已全部解析",
                                "空腹血糖偏高", "【检验指标摘录】空腹血糖 7.1 mmol/L", false, "", List.of(), "openai", false
                        )
                )
                .thenReturn(
                        new DocumentParseGatewayResponse(
                                "FAILED", "UNKNOWN", "UNKNOWN", "", 0, 0, "",
                                "", "解析超时", false, "", List.of("解析服务超时"), "fallback", true
                        )
                );

        HealthDocVO created = autoService.createDoc(101L, new CreateHealthDocDTO(
                "LAB_REPORT", LocalDate.of(2026, 12, 10), "近期检验报告", "复查", List.of(601L)
        ));
        assertThat(created.ocrStatus()).isEqualTo("PENDING");

        ArgumentCaptor<DocumentParseGatewayRequest> reqCaptor = ArgumentCaptor.forClass(DocumentParseGatewayRequest.class);
        verify(parseGateway).parseDocuments(reqCaptor.capture());
        assertThat(reqCaptor.getValue().files()).hasSize(1);
        assertThat(reqCaptor.getValue().files().get(0).filePath()).isEqualTo(physicalFile.toAbsolutePath().normalize().toString());

        // 非本人调用重新解析应被 40300 拦截
        assertThatThrownBy(() -> autoService.reparseDoc(202L, 501L))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));

        // 本人重新解析（第二次返回 FAILED）应走完状态置 PENDING 与 FAILED 回写
        autoService.reparseDoc(101L, 501L);
        verify(parseGateway, Mockito.times(2)).parseDocuments(any());
        verify(healthDocMapper, Mockito.times(3)).update(isNull(), any());

        // 问诊上下文查询应带出已提取文本与受控文件路径
        when(healthDocMapper.selectList(any())).thenReturn(List.of(savedDoc));
        fileEntity.setDocId(501L);
        List<HealthLibraryService.OwnedDocConsultContext> docContexts =
                autoService.listOwnedDocContextsByIds(101L, List.of(501L));
        assertThat(docContexts).hasSize(1);
        assertThat(docContexts.get(0).ocrText()).contains("空腹血糖 7.1 mmol/L");
        assertThat(docContexts.get(0).files()).hasSize(1);
        assertThat(docContexts.get(0).files().get(0).filePath()).isEqualTo(physicalFile.toAbsolutePath().normalize().toString());

        HealthFile tempFile = new HealthFile();
        tempFile.setId(701L);
        tempFile.setUserId(101L);
        tempFile.setBizType("CONSULT_TEMP");
        tempFile.setOriginalName("temp.pdf");
        tempFile.setStorageKey(relKey);
        tempFile.setFileExt("pdf");
        tempFile.setMimeType("application/pdf");
        when(healthFileMapper.selectList(any())).thenReturn(List.of(tempFile));

        List<HealthLibraryService.OwnedFileConsultContext> fileContexts =
                autoService.listOwnedConsultFileContextsByIds(101L, List.of(701L));
        assertThat(fileContexts).hasSize(1);
        assertThat(fileContexts.get(0).filePath()).isEqualTo(physicalFile.toAbsolutePath().normalize().toString());
    }
}
