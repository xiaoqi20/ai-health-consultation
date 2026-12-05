package com.aihealth.module.knowledge.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.common.util.BeanCopyUtil;
import com.aihealth.common.util.DateTimeUtil;
import com.aihealth.config.AppProperties;
import com.aihealth.module.knowledge.client.AiKnowledgeGatewayClient;
import com.aihealth.module.knowledge.client.RagDocIndexGatewayRequest;
import com.aihealth.module.knowledge.client.RagDocIndexGatewayResponse;
import com.aihealth.module.knowledge.dto.CreateKnowledgeDocDTO;
import com.aihealth.module.knowledge.dto.UpdateKnowledgeDocDTO;
import com.aihealth.module.knowledge.entity.RagKnowledgeDoc;
import com.aihealth.module.knowledge.enums.KnowledgeCategory;
import com.aihealth.module.knowledge.enums.KnowledgeIndexStatus;
import com.aihealth.module.knowledge.enums.KnowledgeReviewStatus;
import com.aihealth.module.knowledge.mapper.RagKnowledgeDocMapper;
import com.aihealth.module.knowledge.service.KnowledgeDocService;
import com.aihealth.module.knowledge.service.KnowledgeFileStorageService;
import com.aihealth.module.knowledge.service.KnowledgeFileStorageService.StoredKnowledgeFile;
import com.aihealth.module.knowledge.vo.RagKnowledgeDocVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 管理端 RAG 医学知识库管理服务实现（负责文档上传登记、后台异步切片入库及联动 AI 服务同步向量索引）
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Slf4j
@Service
public class KnowledgeDocServiceImpl implements KnowledgeDocService {

    /** 失败原因允许保存的最大字符数 */
    private static final int MAX_ERROR_MSG_LEN = 480;

    private final RagKnowledgeDocMapper ragKnowledgeDocMapper;
    private final KnowledgeFileStorageService knowledgeFileStorageService;
    private final AiKnowledgeGatewayClient aiKnowledgeGatewayClient;
    private final AppProperties appProperties;
    private final Executor knowledgeIndexExecutor;

    /** 进程内正在执行后台入库的文档 ID 集合，防并发重复投递且避免进程重启后锁死重试 */
    private final Set<Long> runningDocIds = ConcurrentHashMap.newKeySet();

    public KnowledgeDocServiceImpl(
            RagKnowledgeDocMapper ragKnowledgeDocMapper,
            KnowledgeFileStorageService knowledgeFileStorageService,
            AiKnowledgeGatewayClient aiKnowledgeGatewayClient,
            AppProperties appProperties,
            @Qualifier("knowledgeIndexExecutor") Executor knowledgeIndexExecutor
    ) {
        this.ragKnowledgeDocMapper = ragKnowledgeDocMapper;
        this.knowledgeFileStorageService = knowledgeFileStorageService;
        this.aiKnowledgeGatewayClient = aiKnowledgeGatewayClient;
        this.appProperties = appProperties;
        this.knowledgeIndexExecutor = knowledgeIndexExecutor;
    }

    /**
     * 按关键词、医学分类、索引状态与审校状态分页检索知识库文档
     *
     * @param keyword      可选关键词（匹配标题、原始文件名或权威出处）
     * @param category     可选医学分类标签
     * @param indexStatus  可选向量索引状态
     * @param reviewStatus 可选内容审校状态
     * @param pageNum      当前页码（从 1 开始）
     * @param pageSize     每页条数
     * @return 知识库文档分页结果
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Override
    public PageVO<RagKnowledgeDocVO> pageDocs(
            String keyword,
            String category,
            String indexStatus,
            String reviewStatus,
            int pageNum,
            int pageSize
    ) {
        // 1、规范化分页参数与可选筛选条件枚举
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(100, Math.max(1, pageSize));

        String validCategory = (category != null && !category.isBlank())
                ? KnowledgeCategory.fromLabelOrThrow(category).getLabel()
                : null;
        String validIndexStatus = (indexStatus != null && !indexStatus.isBlank())
                ? KnowledgeIndexStatus.fromCodeOrThrow(indexStatus).getCode()
                : null;
        String validReviewStatus = (reviewStatus != null && !reviewStatus.isBlank())
                ? KnowledgeReviewStatus.fromCodeOrThrow(reviewStatus).getCode()
                : null;

        // 2、构造筛选查询条件（优先展示最近更新文档）
        LambdaQueryWrapper<RagKnowledgeDoc> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String trimmedKeyword = keyword.trim();
            wrapper.and(q -> q.like(RagKnowledgeDoc::getTitle, trimmedKeyword)
                    .or()
                    .like(RagKnowledgeDoc::getFileName, trimmedKeyword)
                    .or()
                    .like(RagKnowledgeDoc::getSource, trimmedKeyword));
        }
        if (validCategory != null) {
            wrapper.eq(RagKnowledgeDoc::getCategory, validCategory);
        }
        if (validIndexStatus != null) {
            wrapper.eq(RagKnowledgeDoc::getIndexStatus, validIndexStatus);
        }
        if (validReviewStatus != null) {
            wrapper.eq(RagKnowledgeDoc::getReviewStatus, validReviewStatus);
        }
        wrapper.orderByDesc(RagKnowledgeDoc::getUpdatedAt)
                .orderByDesc(RagKnowledgeDoc::getId);

        // 3、执行分页查询并转换为脱敏视图列表
        Page<RagKnowledgeDoc> pageResult = ragKnowledgeDocMapper.selectPage(
                new Page<>(safePageNum, safePageSize),
                wrapper
        );
        List<RagKnowledgeDocVO> voList = pageResult.getRecords().stream()
                .map(RagKnowledgeDocVO::from)
                .toList();
        return new PageVO<>(voList, pageResult.getTotal(), safePageNum, safePageSize);
    }

    /**
     * 查询单份知识库文档详情
     *
     * @param id 知识库文档主键 ID
     * @return 知识库文档详情视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Override
    public RagKnowledgeDocVO getDocDetail(Long id) {
        return RagKnowledgeDocVO.from(requireExistingDoc(id));
    }

    /**
     * 上传医学知识文档落盘并登记元数据，按需投递后台异步切分入库后立即返回
     *
     * @param adminId 当前操作管理员 ID
     * @param file    上传文档文件（PDF / TXT / MD）
     * @param dto     表单元信息与自动入库标记
     * @return 新建后的知识库文档视图（开启自动入库时状态为 INDEXING）
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Override
    public RagKnowledgeDocVO createDoc(Long adminId, MultipartFile file, CreateKnowledgeDocDTO dto) {
        // 1、规范化入参并校验已归档与自动入库互斥规则
        dto.normalize();
        if (KnowledgeReviewStatus.ARCHIVED.getCode().equals(dto.getReviewStatus())
                && Boolean.TRUE.equals(dto.getAutoIndex())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "已归档文档不支持自动触发向量入库");
        }

        // 2、先保存原始文档至本地受保护目录（格式与大小不合法直接拒收）
        StoredKnowledgeFile stored = knowledgeFileStorageService.storeKnowledgeFile(file);

        // 3、通过 BeanCopyUtil 拷贝元信息后初始化存储与审计字段，写库失败立即回滚物理文件
        RagKnowledgeDoc doc = BeanCopyUtil.copy(dto, RagKnowledgeDoc::new);
        doc.initOnCreate(adminId, stored, LocalDateTime.now());

        try {
            ragKnowledgeDocMapper.insert(doc);
        } catch (RuntimeException ex) {
            knowledgeFileStorageService.deleteQuietly(stored.storageKey());
            throw ex;
        }

        // 4、按请求标志投递后台异步切分入库任务，立即响应前端不阻塞等待
        if (Boolean.TRUE.equals(dto.getAutoIndex())) {
            return dispatchAsyncIndex(doc);
        }
        return RagKnowledgeDocVO.from(doc);
    }

    /**
     * 更新知识库文档元信息与审校状态，归档时同步清理已有向量索引
     *
     * @param adminId 当前操作管理员 ID
     * @param id      知识库文档主键 ID
     * @param dto     更新参数对象
     * @return 更新后的知识库文档视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Override
    public RagKnowledgeDocVO updateDoc(Long adminId, Long id, UpdateKnowledgeDocDTO dto) {
        // 1、校验文档存在及更新入参枚举合法性
        RagKnowledgeDoc doc = requireExistingDoc(id);
        dto.normalize();
        String previousReviewStatus = doc.getReviewStatus();

        // 2、拷贝元信息属性并同步审校审计信息
        LocalDateTime now = LocalDateTime.now();
        BeanCopyUtil.copyProperties(dto, doc);
        doc.applyReviewAudit(adminId, previousReviewStatus, now);

        // 3、若切换为已归档且原文档已建立向量索引，清理远端索引并重置索引状态
        if (KnowledgeReviewStatus.ARCHIVED.getCode().equals(dto.getReviewStatus()) && hasActiveVectorIndex(doc)) {
            cleanupRemoteIndexOrThrowWhenStrict(id);
            doc.resetIndexToPending(now);
        }

        ragKnowledgeDocMapper.updateById(doc);
        return RagKnowledgeDocVO.from(doc);
    }

    /**
     * 触发或重建指定知识库文档的向量索引（标记为 INDEXING 后在后台线程池执行）
     *
     * @param id 知识库文档主键 ID
     * @return 提交后台入库后的文档视图（状态为 INDEXING）
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Override
    public RagKnowledgeDocVO reindexDoc(Long id) {
        // 1、校验文档存在及当前允许执行向量化入库的前置状态
        RagKnowledgeDoc doc = requireExistingDoc(id);
        if (KnowledgeReviewStatus.ARCHIVED.getCode().equals(doc.getReviewStatus())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "已归档文档不参与新召回，请先修改审校状态后再入库");
        }
        if (runningDocIds.contains(id)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该文档正在后台向量入库中，请勿重复提交");
        }

        // 2、切换状态并投递至后台专用线程池执行解析切片与入库
        return dispatchAsyncIndex(doc);
    }

    /**
     * 逻辑删除知识库文档并通知 AI 服务清理对应向量索引
     *
     * @param id 知识库文档主键 ID
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Override
    public void deleteDoc(Long id) {
        // 1、确认知识库文档存在
        RagKnowledgeDoc doc = requireExistingDoc(id);

        // 2、若存在已有向量索引则通知 AI 服务清理，再执行逻辑删除
        if (hasActiveVectorIndex(doc)) {
            cleanupRemoteIndexOrThrowWhenStrict(id);
        }
        ragKnowledgeDocMapper.deleteById(id);
    }

    /**
     * 抢占并发锁并投递异步切分入库任务，投递前即落库为 INDEXING 以保证前端即时反馈
     *
     * @param doc 已落库的知识库文档实体
     * @return 更新为 INDEXING 后的文档视图（队列满拒绝时返回 FAILED）
     * @author xiaoqi
     * @date 2026-12-05
     */
    private RagKnowledgeDocVO dispatchAsyncIndex(RagKnowledgeDoc doc) {
        Long docId = doc.getId();
        if (!runningDocIds.add(docId)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该文档正在后台向量入库中，请勿重复提交");
        }

        // 1、先落库 INDEXING 状态，使前端列表与轮询能立刻感知后台任务进度
        doc.markIndexing(LocalDateTime.now());
        ragKnowledgeDocMapper.updateById(doc);

        // 2、投递后台专用线程池；若队列饱和被拒绝则立即释放标记并回写 FAILED 状态
        try {
            knowledgeIndexExecutor.execute(() -> runBackgroundIndex(docId));
        } catch (RejectedExecutionException ex) {
            runningDocIds.remove(docId);
            log.warn("知识库后台入库线程池已满，任务被拒绝: docId={}", docId);
            doc.markIndexFailed("后台向量入库任务队列已满，请稍后点击入库重试", LocalDateTime.now());
            ragKnowledgeDocMapper.updateById(doc);
        } catch (RuntimeException ex) {
            runningDocIds.remove(docId);
            log.error("投递知识库后台入库任务异常: docId={}, reason={}", docId, ex.getMessage(), ex);
            doc.markIndexFailed(truncateErrorMsg("投递后台入库任务失败：" + ex.getMessage()), LocalDateTime.now());
            ragKnowledgeDocMapper.updateById(doc);
        }
        return RagKnowledgeDocVO.from(doc);
    }

    /**
     * 在后台线程中执行单份知识文档的切分解析、AI 网关入库与状态回写，处理删除/归档并发竞态
     *
     * @param docId 知识库文档主键 ID
     * @author xiaoqi
     * @date 2026-12-05
     */
    private void runBackgroundIndex(Long docId) {
        try {
            // 1、重新从数据库读取最新快照，若已被删除或归档则中止入库
            RagKnowledgeDoc doc = ragKnowledgeDocMapper.selectById(docId);
            if (doc == null || KnowledgeReviewStatus.ARCHIVED.getCode().equals(doc.getReviewStatus())) {
                log.info("文档已被删除或归档，跳过后台切分入库: docId={}", docId);
                return;
            }

            // 2、校验本地原始文件存在性，缺失时直接回写 FAILED
            if (!knowledgeFileStorageService.exists(doc.getStorageKey())) {
                doc.markIndexFailed("本地原始文档文件不存在，请重新上传后再入库", LocalDateTime.now());
                ragKnowledgeDocMapper.updateById(doc);
                return;
            }

            // 3、解析本地绝对路径并代理调用 Python ai-service 完成切分、向量化与入库
            Path absoluteFilePath = knowledgeFileStorageService.resolveAbsolutePath(doc.getStorageKey());
            RagDocIndexGatewayRequest request = new RagDocIndexGatewayRequest(
                    doc.getId(),
                    doc.getTitle(),
                    doc.getCategory(),
                    doc.getSource() == null ? "" : doc.getSource(),
                    doc.getVersion() == null ? "v1.0" : doc.getVersion(),
                    doc.getFileExt(),
                    absoluteFilePath.toString(),
                    null,
                    DateTimeUtil.formatDateTime(doc.getUpdatedAt())
            );
            RagDocIndexGatewayResponse response = aiKnowledgeGatewayClient.indexDoc(request);

            // 4、入库返回后二次核对最新状态，若期间被删除或归档则清理刚写入的向量防止脏召回
            RagKnowledgeDoc latest = ragKnowledgeDocMapper.selectById(docId);
            if (latest == null || KnowledgeReviewStatus.ARCHIVED.getCode().equals(latest.getReviewStatus())) {
                if (KnowledgeIndexStatus.INDEXED.getCode().equalsIgnoreCase(response.indexStatus())) {
                    aiKnowledgeGatewayClient.deleteDocIndex(docId);
                }
                log.info("后台入库完成前文档已被删除或归档，已回收向量索引: docId={}", docId);
                return;
            }

            // 5、根据 AI 服务返回更新最终索引状态与切片总数
            if (KnowledgeIndexStatus.INDEXED.getCode().equalsIgnoreCase(response.indexStatus())) {
                int count = response.chunkCount() == null ? 0 : response.chunkCount();
                latest.markIndexed(count, LocalDateTime.now());
            } else {
                latest.markIndexFailed(truncateErrorMsg(response.message()), LocalDateTime.now());
            }
            ragKnowledgeDocMapper.updateById(latest);
        } catch (Throwable ex) {
            log.error("后台执行知识库文档向量入库发生未预期异常: docId={}, reason={}", docId, ex.getMessage(), ex);
            markFailedSafely(docId, "后台向量入库发生异常：" + ex.getMessage());
        } finally {
            runningDocIds.remove(docId);
        }
    }

    /**
     * 后台异常兜底回写失败状态，避免前端长期停留在入库中状态
     *
     * @param docId  知识库文档主键 ID
     * @param reason 异常说明
     * @author xiaoqi
     * @date 2026-12-05
     */
    private void markFailedSafely(Long docId, String reason) {
        try {
            RagKnowledgeDoc latest = ragKnowledgeDocMapper.selectById(docId);
            if (latest != null && !KnowledgeReviewStatus.ARCHIVED.getCode().equals(latest.getReviewStatus())) {
                latest.markIndexFailed(truncateErrorMsg(reason), LocalDateTime.now());
                ragKnowledgeDocMapper.updateById(latest);
            }
        } catch (Exception innerEx) {
            log.warn("后台异常兜底更新 FAILED 状态失败: docId={}, reason={}", docId, innerEx.getMessage());
        }
    }

    /**
     * 清理远端向量索引，未开启降级时清理失败直接中断并返回可读异常
     *
     * @param docId 知识库文档主键 ID
     * @author xiaoqi
     * @date 2026-12-05
     */
    private void cleanupRemoteIndexOrThrowWhenStrict(Long docId) {
        AiKnowledgeGatewayClient.DeleteIndexResult deleteResult = aiKnowledgeGatewayClient.deleteDocIndex(docId);
        if (deleteResult.success()) {
            return;
        }
        if (!appProperties.getAi().isFallbackEnabled()) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "清理向量索引失败，请确认 AI 服务可用后重试");
        }
        log.warn("清理远端向量索引失败，按降级配置继续主流程: docId={}, reason={}", docId, deleteResult.message());
    }

    /**
     * 判断文档是否已建立或正在建立向量索引
     *
     * @param doc 知识库文档实体
     * @return true 表示存在需要清理的远端索引
     * @author xiaoqi
     * @date 2026-12-05
     */
    private boolean hasActiveVectorIndex(RagKnowledgeDoc doc) {
        return KnowledgeIndexStatus.INDEXED.getCode().equals(doc.getIndexStatus())
                || KnowledgeIndexStatus.INDEXING.getCode().equals(doc.getIndexStatus())
                || (doc.getChunkCount() != null && doc.getChunkCount() > 0);
    }

    /**
     * 根据主键查询知识库文档，不存在时抛出可读业务异常
     *
     * @param id 知识库文档主键 ID
     * @return 存在的知识库文档实体
     * @author xiaoqi
     * @date 2026-12-05
     */
    private RagKnowledgeDoc requireExistingDoc(Long id) {
        RagKnowledgeDoc doc = ragKnowledgeDocMapper.selectById(id);
        if (doc == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "知识库文档不存在或已被删除");
        }
        return doc;
    }

    /**
     * 截断入库失败错误说明，防止超长异常文本超出持久化上限
     *
     * @param raw 原始错误信息
     * @return 安全长度内的错误描述
     * @author xiaoqi
     * @date 2026-12-05
     */
    private String truncateErrorMsg(String raw) {
        if (raw == null || raw.isBlank()) {
            return "知识库文档解析或向量入库失败，请检查 AI 服务状态后重试";
        }
        String cleaned = raw.trim();
        if (cleaned.length() <= MAX_ERROR_MSG_LEN) {
            return cleaned;
        }
        return cleaned.substring(0, MAX_ERROR_MSG_LEN) + "...";
    }
}
