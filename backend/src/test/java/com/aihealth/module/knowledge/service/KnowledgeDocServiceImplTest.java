package com.aihealth.module.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.PageVO;
import com.aihealth.config.AppProperties;
import com.aihealth.module.knowledge.client.AiKnowledgeGatewayClient;
import com.aihealth.module.knowledge.client.RagDocIndexGatewayResponse;
import com.aihealth.module.knowledge.dto.CreateKnowledgeDocDTO;
import com.aihealth.module.knowledge.dto.UpdateKnowledgeDocDTO;
import com.aihealth.module.knowledge.entity.RagKnowledgeDoc;
import com.aihealth.module.knowledge.mapper.RagKnowledgeDocMapper;
import com.aihealth.module.knowledge.service.KnowledgeFileStorageService.StoredKnowledgeFile;
import com.aihealth.module.knowledge.service.impl.KnowledgeDocServiceImpl;
import com.aihealth.module.knowledge.vo.RagKnowledgeDocVO;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

/**
 * 知识库业务服务单元测试（验证分页筛选、异步提交即时响应、后台入库回写、并发防重及竞态清理）
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@ExtendWith(MockitoExtension.class)
class KnowledgeDocServiceImplTest {

    @Mock
    private RagKnowledgeDocMapper ragKnowledgeDocMapper;

    @Mock
    private KnowledgeFileStorageService knowledgeFileStorageService;

    @Mock
    private AiKnowledgeGatewayClient aiKnowledgeGatewayClient;

    private AppProperties appProperties;
    private KnowledgeDocServiceImpl directService;

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        appProperties.getAi().setFallbackEnabled(true);
        // 测试默认使用直通执行器（Runnable::run），便于同步断言后台逻辑链路
        directService = new KnowledgeDocServiceImpl(
                ragKnowledgeDocMapper,
                knowledgeFileStorageService,
                aiKnowledgeGatewayClient,
                appProperties,
                Runnable::run
        );
    }

    @Test
    @DisplayName("分页检索应校验非法筛选枚举并正确转换分页视图")
    void shouldPageDocsAndRejectInvalidFilter() {
        Page<RagKnowledgeDoc> mockPage = new Page<>(1, 10);
        mockPage.setTotal(1);
        RagKnowledgeDoc entity = sampleDoc(101L, "INDEXED", "APPROVED", 12);
        mockPage.setRecords(List.of(entity));
        when(ragKnowledgeDocMapper.selectPage(any(), any())).thenReturn(mockPage);

        PageVO<RagKnowledgeDocVO> result = directService.pageDocs("高血压", "慢病", "INDEXED", "APPROVED", 1, 10);
        assertThat(result.total()).isEqualTo(1L);
        assertThat(result.list()).hasSize(1);
        assertThat(result.list().get(0).title()).isEqualTo("成人高血压居家监测指南");

        assertThatThrownBy(() -> directService.pageDocs(null, "不存在科室", null, null, 1, 10))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不支持的医学分类");
    }

    @Test
    @DisplayName("上传文档开启 autoIndex 时：接口不阻塞等待 AI，立即返回 INDEXING；后台执行完毕后更新为 INDEXED")
    void shouldReturnIndexingImmediatelyAndCompleteInBackground() {
        List<Runnable> queuedTasks = new ArrayList<>();
        KnowledgeDocServiceImpl deferredService = new KnowledgeDocServiceImpl(
                ragKnowledgeDocMapper,
                knowledgeFileStorageService,
                aiKnowledgeGatewayClient,
                appProperties,
                queuedTasks::add
        );

        MockMultipartFile file = new MockMultipartFile(
                "file", "guide.md", "text/markdown", "# 高血压指南".getBytes(StandardCharsets.UTF_8)
        );
        when(knowledgeFileStorageService.storeKnowledgeFile(file)).thenReturn(
                new StoredKnowledgeFile("guide.md", "knowledge/20261205/a.md", "md", 16L)
        );

        RagKnowledgeDoc[] storedHolder = new RagKnowledgeDoc[1];
        doAnswer(inv -> {
            RagKnowledgeDoc doc = inv.getArgument(0);
            doc.setId(501L);
            storedHolder[0] = doc;
            return 1;
        }).when(ragKnowledgeDocMapper).insert(any(RagKnowledgeDoc.class));

        CreateKnowledgeDocDTO dto = buildCreateDto("  高血压指南  ", "慢病", " 国家指南 ", "v1.0", "approved", true);
        RagKnowledgeDocVO immediateVo = deferredService.createDoc(1L, file, dto);

        // 1、接口响应阶段：未触发 AI 网关调用，已立刻落库并向前端返回 INDEXING
        verifyNoInteractions(aiKnowledgeGatewayClient);
        assertThat(immediateVo.id()).isEqualTo(501L);
        assertThat(immediateVo.indexStatus()).isEqualTo("INDEXING");
        assertThat(immediateVo.chunkCount()).isEqualTo(0);
        assertThat(immediateVo.reviewStatus()).isEqualTo("APPROVED");
        assertThat(immediateVo.reviewerId()).isEqualTo(1L);
        assertThat(queuedTasks).hasSize(1);

        // 2、后台执行阶段：尚未完成时拦截重复提交；完成后落库为 INDEXED
        when(ragKnowledgeDocMapper.selectById(501L)).thenAnswer(inv -> storedHolder[0]);
        assertThatThrownBy(() -> deferredService.reindexDoc(501L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("正在后台向量入库中");

        when(knowledgeFileStorageService.exists("knowledge/20261205/a.md")).thenReturn(true);
        when(knowledgeFileStorageService.resolveAbsolutePath("knowledge/20261205/a.md"))
                .thenReturn(Path.of("C:/uploads/knowledge/20261205/a.md"));
        when(aiKnowledgeGatewayClient.indexDoc(any())).thenReturn(
                new RagDocIndexGatewayResponse(501L, 8, "INDEXED", "ok")
        );

        queuedTasks.get(0).run();
        assertThat(storedHolder[0].getIndexStatus()).isEqualTo("INDEXED");
        assertThat(storedHolder[0].getChunkCount()).isEqualTo(8);
        verify(ragKnowledgeDocMapper, times(2)).updateById(any(RagKnowledgeDoc.class));
    }

    @Test
    @DisplayName("后台入库期间若文档被删除或归档：入库完成后应主动调用 AI 接口回收刚写入的向量")
    void shouldCleanupOrphanVectorsWhenDocDeletedOrArchivedDuringBackgroundIndexing() {
        List<Runnable> queuedTasks = new ArrayList<>();
        KnowledgeDocServiceImpl deferredService = new KnowledgeDocServiceImpl(
                ragKnowledgeDocMapper,
                knowledgeFileStorageService,
                aiKnowledgeGatewayClient,
                appProperties,
                queuedTasks::add
        );

        RagKnowledgeDoc doc = sampleDoc(601L, "PENDING", "APPROVED", 0);
        RagKnowledgeDoc archivedDoc = sampleDoc(601L, "INDEXING", "ARCHIVED", 0);
        when(ragKnowledgeDocMapper.selectById(601L))
                .thenReturn(doc)
                .thenReturn(doc)
                .thenReturn(archivedDoc);
        when(knowledgeFileStorageService.exists(doc.getStorageKey())).thenReturn(true);
        when(knowledgeFileStorageService.resolveAbsolutePath(doc.getStorageKey()))
                .thenReturn(Path.of("C:/uploads/knowledge/doc.md"));
        when(aiKnowledgeGatewayClient.indexDoc(any())).thenReturn(
                new RagDocIndexGatewayResponse(601L, 6, "INDEXED", "ok")
        );

        RagKnowledgeDocVO immediateVo = deferredService.reindexDoc(601L);
        assertThat(immediateVo.indexStatus()).isEqualTo("INDEXING");

        queuedTasks.get(0).run();
        verify(aiKnowledgeGatewayClient).deleteDocIndex(601L);
    }

    @Test
    @DisplayName("后台入库线程池满拒绝任务时：应立即释放并发标记并回写 FAILED 与队列提示")
    void shouldMarkFailedWhenExecutorRejectsTask() {
        Executor rejectingExecutor = task -> {
            throw new RejectedExecutionException("queue full");
        };
        KnowledgeDocServiceImpl saturatedService = new KnowledgeDocServiceImpl(
                ragKnowledgeDocMapper,
                knowledgeFileStorageService,
                aiKnowledgeGatewayClient,
                appProperties,
                rejectingExecutor
        );

        RagKnowledgeDoc doc = sampleDoc(701L, "PENDING", "DRAFT", 0);
        when(ragKnowledgeDocMapper.selectById(701L)).thenReturn(doc);

        RagKnowledgeDocVO vo = saturatedService.reindexDoc(701L);
        assertThat(vo.indexStatus()).isEqualTo("FAILED");
        assertThat(vo.errorMsg()).contains("队列已满");
        verify(ragKnowledgeDocMapper, times(2)).updateById(doc);
    }

    @Test
    @DisplayName("上传写库抛出异常时应清理已落盘的物理文件")
    void shouldCleanupStoredFileWhenDbInsertFails() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "guide.txt", "text/plain", "内容".getBytes(StandardCharsets.UTF_8)
        );
        when(knowledgeFileStorageService.storeKnowledgeFile(file)).thenReturn(
                new StoredKnowledgeFile("guide.txt", "knowledge/20261205/rollback.txt", "txt", 6L)
        );
        when(ragKnowledgeDocMapper.insert(any(RagKnowledgeDoc.class))).thenThrow(new RuntimeException("db error"));

        CreateKnowledgeDocDTO dto = buildCreateDto("标题", "内科", "", "v1.0", "DRAFT", false);
        assertThatThrownBy(() -> directService.createDoc(1L, file, dto))
                .isInstanceOf(RuntimeException.class);

        verify(knowledgeFileStorageService).deleteQuietly("knowledge/20261205/rollback.txt");
    }

    @Test
    @DisplayName("编辑将已入库文档切换为 ARCHIVED 时应清理远端向量索引并重置索引状态")
    void shouldCleanupVectorIndexWhenArchivingIndexedDoc() {
        RagKnowledgeDoc existing = sampleDoc(101L, "INDEXED", "APPROVED", 15);
        when(ragKnowledgeDocMapper.selectById(101L)).thenReturn(existing);
        when(aiKnowledgeGatewayClient.deleteDocIndex(101L))
                .thenReturn(new AiKnowledgeGatewayClient.DeleteIndexResult(true, 15, "DELETED"));

        UpdateKnowledgeDocDTO dto = new UpdateKnowledgeDocDTO();
        dto.setTitle("  成人高血压居家监测指南（旧版） ");
        dto.setCategory("慢病");
        dto.setSource(" 国家指南 ");
        dto.setVersion(" v1.0 ");
        dto.setReviewStatus("archived");

        RagKnowledgeDocVO updated = directService.updateDoc(2L, 101L, dto);

        verify(aiKnowledgeGatewayClient).deleteDocIndex(101L);
        assertThat(updated.title()).isEqualTo("成人高血压居家监测指南（旧版）");
        assertThat(updated.source()).isEqualTo("国家指南");
        assertThat(updated.reviewStatus()).isEqualTo("ARCHIVED");
        assertThat(updated.indexStatus()).isEqualTo("PENDING");
        assertThat(updated.chunkCount()).isEqualTo(0);
    }

    @Test
    @DisplayName("重建索引遇到远端失败时记录 FAILED 与错误信息；遇到已归档文档直接拒绝")
    void shouldRecordFailedReasonAndRejectArchivedReindex() {
        RagKnowledgeDoc failedTarget = sampleDoc(102L, "PENDING", "DRAFT", 0);
        when(ragKnowledgeDocMapper.selectById(102L)).thenReturn(failedTarget);
        when(knowledgeFileStorageService.exists(failedTarget.getStorageKey())).thenReturn(true);
        when(knowledgeFileStorageService.resolveAbsolutePath(failedTarget.getStorageKey()))
                .thenReturn(Path.of("C:/uploads/knowledge/doc.md"));
        when(aiKnowledgeGatewayClient.indexDoc(any())).thenReturn(
                new RagDocIndexGatewayResponse(102L, 0, "FAILED", "连接 ai-service 超时")
        );

        directService.reindexDoc(102L);
        assertThat(failedTarget.getIndexStatus()).isEqualTo("FAILED");
        assertThat(failedTarget.getChunkCount()).isEqualTo(0);
        assertThat(failedTarget.getErrorMsg()).isEqualTo("连接 ai-service 超时");

        RagKnowledgeDoc archived = sampleDoc(103L, "PENDING", "ARCHIVED", 0);
        when(ragKnowledgeDocMapper.selectById(103L)).thenReturn(archived);
        assertThatThrownBy(() -> directService.reindexDoc(103L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已归档");
    }

    @Test
    @DisplayName("删除已入库文档应同步清索引；关闭降级且清索引失败时阻止删除")
    void shouldRespectFallbackFlagWhenDeletingIndexedDoc() {
        RagKnowledgeDoc indexedDoc = sampleDoc(201L, "INDEXED", "APPROVED", 10);
        when(ragKnowledgeDocMapper.selectById(201L)).thenReturn(indexedDoc);
        when(aiKnowledgeGatewayClient.deleteDocIndex(201L))
                .thenReturn(new AiKnowledgeGatewayClient.DeleteIndexResult(false, 0, "连接超时"));

        directService.deleteDoc(201L);
        verify(ragKnowledgeDocMapper).deleteById(201L);

        appProperties.getAi().setFallbackEnabled(false);
        RagKnowledgeDoc strictDoc = sampleDoc(202L, "INDEXED", "APPROVED", 10);
        when(ragKnowledgeDocMapper.selectById(202L)).thenReturn(strictDoc);
        when(aiKnowledgeGatewayClient.deleteDocIndex(202L))
                .thenReturn(new AiKnowledgeGatewayClient.DeleteIndexResult(false, 0, "连接超时"));

        assertThatThrownBy(() -> directService.deleteDoc(202L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("清理向量索引失败");
        verify(ragKnowledgeDocMapper, never()).deleteById(202L);
    }

    private CreateKnowledgeDocDTO buildCreateDto(
            String title,
            String category,
            String source,
            String version,
            String reviewStatus,
            boolean autoIndex
    ) {
        CreateKnowledgeDocDTO dto = new CreateKnowledgeDocDTO();
        dto.setTitle(title);
        dto.setCategory(category);
        dto.setSource(source);
        dto.setVersion(version);
        dto.setReviewStatus(reviewStatus);
        dto.setAutoIndex(autoIndex);
        return dto;
    }

    private RagKnowledgeDoc sampleDoc(Long id, String indexStatus, String reviewStatus, int chunkCount) {
        return RagKnowledgeDoc.builder()
                .id(id)
                .title("成人高血压居家监测指南")
                .category("慢病")
                .source("国家基层高血压防治指南")
                .version("v1.0")
                .fileName("hypertension.md")
                .storageKey("knowledge/20261205/hypertension.md")
                .fileExt("md")
                .chunkCount(chunkCount)
                .indexStatus(indexStatus)
                .errorMsg("")
                .reviewStatus(reviewStatus)
                .reviewerId(1L)
                .effectiveAt(LocalDateTime.of(2026, 12, 5, 9, 0, 0))
                .createdBy(1L)
                .deleted(0)
                .createdAt(LocalDateTime.of(2026, 12, 5, 8, 30, 0))
                .updatedAt(LocalDateTime.of(2026, 12, 5, 9, 0, 0))
                .build();
    }
}
