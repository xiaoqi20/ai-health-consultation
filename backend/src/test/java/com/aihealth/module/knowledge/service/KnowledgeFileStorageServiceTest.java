package com.aihealth.module.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

/**
 * 知识库原始文档本地安全存储服务单元测试（校验格式魔数、大小限制、编码与防路径穿越）
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
class KnowledgeFileStorageServiceTest {

    @TempDir
    Path tempDir;

    private KnowledgeFileStorageService storageService;

    @BeforeEach
    void setUp() {
        AppProperties appProperties = new AppProperties();
        appProperties.getStorage().setUploadDir(tempDir.toString());
        appProperties.getStorage().setMaxLibraryFileSizeBytes(1024L * 1024L * 10L);
        storageService = new KnowledgeFileStorageService(appProperties);
    }

    @Test
    @DisplayName("合法 Markdown 与 PDF 文件应成功落盘并可解析出安全绝对路径")
    void shouldStoreValidMarkdownAndPdfFiles() {
        MockMultipartFile mdFile = new MockMultipartFile(
                "file",
                "../guides/hypertension.md",
                "text/markdown",
                "# 高血压居家监测指南\n\n建议每天早晚安静状态下测量血压。".getBytes(StandardCharsets.UTF_8)
        );
        KnowledgeFileStorageService.StoredKnowledgeFile mdMeta = storageService.storeKnowledgeFile(mdFile);

        assertThat(mdMeta.originalName()).isEqualTo("hypertension.md");
        assertThat(mdMeta.fileExt()).isEqualTo("md");
        assertThat(storageService.exists(mdMeta.storageKey())).isTrue();
        assertThat(storageService.resolveAbsolutePath(mdMeta.storageKey())).startsWith(tempDir.toAbsolutePath());

        byte[] pdfBytes = "%PDF-1.4\n%fake-pdf-body".getBytes(StandardCharsets.US_ASCII);
        MockMultipartFile pdfFile = new MockMultipartFile("file", "drug-manual.PDF", "application/pdf", pdfBytes);
        KnowledgeFileStorageService.StoredKnowledgeFile pdfMeta = storageService.storeKnowledgeFile(pdfFile);

        assertThat(pdfMeta.fileExt()).isEqualTo("pdf");
        assertThat(storageService.exists(pdfMeta.storageKey())).isTrue();
    }

    @Test
    @DisplayName("应拒绝伪造 PDF 头、含 NUL 字节文本及不支持的扩展名")
    void shouldRejectInvalidMagicHeaderAndUnsupportedExtension() {
        MockMultipartFile fakePdf = new MockMultipartFile(
                "file", "fake.pdf", "application/pdf", "not-real-pdf".getBytes(StandardCharsets.UTF_8)
        );
        assertThatThrownBy(() -> storageService.storeKnowledgeFile(fakePdf))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("PDF");

        MockMultipartFile binaryTxt = new MockMultipartFile(
                "file", "binary.txt", "text/plain", new byte[] {'a', 'b', 0x00, 'c'}
        );
        assertThatThrownBy(() -> storageService.storeKnowledgeFile(binaryTxt))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("文本文档内容非法");

        MockMultipartFile exeFile = new MockMultipartFile(
                "file", "script.exe", "application/octet-stream", "MZ".getBytes(StandardCharsets.UTF_8)
        );
        assertThatThrownBy(() -> storageService.storeKnowledgeFile(exeFile))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("PDF、TXT 或 MD");
    }

    @Test
    @DisplayName("空文件、超过限制体积与路径穿越访问均应被拦截")
    void shouldRejectEmptyOversizedAndPathTraversal() {
        MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0]);
        assertThatThrownBy(() -> storageService.storeKnowledgeFile(emptyFile))
                .isInstanceOf(BusinessException.class);

        AppProperties tinyProps = new AppProperties();
        tinyProps.getStorage().setUploadDir(tempDir.toString());
        tinyProps.getStorage().setMaxLibraryFileSizeBytes(16L);
        KnowledgeFileStorageService tinyStorage = new KnowledgeFileStorageService(tinyProps);
        MockMultipartFile oversized = new MockMultipartFile(
                "file", "big.txt", "text/plain", "01234567890123456789".getBytes(StandardCharsets.UTF_8)
        );
        assertThatThrownBy(() -> tinyStorage.storeKnowledgeFile(oversized))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("超过 10MB");

        assertThatThrownBy(() -> storageService.resolveAbsolutePath("../../etc/passwd"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("非法的文件路径访问");
    }

    @Test
    @DisplayName("deleteQuietly 应能删除已存在文件且对不存在文件静默处理")
    void shouldDeleteQuietlyWhenFileExistsOrMissing() {
        MockMultipartFile txtFile = new MockMultipartFile(
                "file", "tip.txt", "text/plain", "适量运动有助于血压控制。".getBytes(StandardCharsets.UTF_8)
        );
        KnowledgeFileStorageService.StoredKnowledgeFile meta = storageService.storeKnowledgeFile(txtFile);
        Path absPath = storageService.resolveAbsolutePath(meta.storageKey());
        assertThat(Files.exists(absPath)).isTrue();

        storageService.deleteQuietly(meta.storageKey());
        assertThat(Files.exists(absPath)).isFalse();

        storageService.deleteQuietly("knowledge/missing/none.txt");
    }
}
