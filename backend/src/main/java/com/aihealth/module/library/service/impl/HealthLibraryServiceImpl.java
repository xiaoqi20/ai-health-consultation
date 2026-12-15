package com.aihealth.module.library.service.impl;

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
import com.aihealth.module.library.enums.HealthDocType;
import com.aihealth.module.library.mapper.HealthDocMapper;
import com.aihealth.module.library.mapper.HealthFileMapper;
import com.aihealth.module.library.service.HealthLibraryService;
import com.aihealth.module.library.service.LocalFileStorageService;
import com.aihealth.module.library.vo.FileDownloadPayload;
import com.aihealth.module.library.vo.HealthDocDetailVO;
import com.aihealth.module.library.vo.HealthDocVO;
import com.aihealth.module.library.vo.HealthFileVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * 患者端健康资料库核心业务实现类
 *
 * @author xiaoqi
 * @date 2026-12-01
 */
@Slf4j
@Service
public class HealthLibraryServiceImpl implements HealthLibraryService {

    private static final String BIZ_TYPE_HEALTH_DOC = "HEALTH_DOC";
    private static final String BIZ_TYPE_CONSULT_TEMP = "CONSULT_TEMP";
    private static final String OCR_STATUS_NONE = "NONE";
    private static final String OCR_STATUS_PENDING = "PENDING";
    private static final String OCR_STATUS_SUCCESS = "SUCCESS";
    private static final String OCR_STATUS_FAILED = "FAILED";
    private static final int MAX_OCR_TEXT_LEN = 8000;
    private static final String OCR_DISCLAIMER = "以上文本仅用于个人资料辅助检索，不构成医生面诊、诊断或处方结论。";
    private static final LocalDate MIN_VISIT_DATE = LocalDate.of(1900, 1, 1);
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final HealthDocMapper healthDocMapper;
    private final HealthFileMapper healthFileMapper;
    private final LocalFileStorageService localFileStorageService;
    private final AiDocumentParseGatewayClient aiDocumentParseGatewayClient;
    private final AppProperties appProperties;
    private final Executor libraryOcrExecutor;

    /** 进程内正在执行后台解析的资料编号集合，防止同一资料被并发重复投递 */
    private final Set<Long> runningDocIds = ConcurrentHashMap.newKeySet();

    @Autowired
    public HealthLibraryServiceImpl(
            HealthDocMapper healthDocMapper,
            HealthFileMapper healthFileMapper,
            LocalFileStorageService localFileStorageService,
            AiDocumentParseGatewayClient aiDocumentParseGatewayClient,
            AppProperties appProperties,
            @Qualifier("libraryOcrExecutor") Executor libraryOcrExecutor
    ) {
        this.healthDocMapper = healthDocMapper;
        this.healthFileMapper = healthFileMapper;
        this.localFileStorageService = localFileStorageService;
        this.aiDocumentParseGatewayClient = aiDocumentParseGatewayClient;
        this.appProperties = appProperties;
        this.libraryOcrExecutor = libraryOcrExecutor;
    }

    public HealthLibraryServiceImpl(
            HealthDocMapper healthDocMapper,
            HealthFileMapper healthFileMapper,
            LocalFileStorageService localFileStorageService
    ) {
        this(healthDocMapper, healthFileMapper, localFileStorageService, null, null, null);
    }

    /**
     * 上传单个健康资料附件，保存到受保护的本地目录并写库
     *
     * @param currentUserId 当前登录用户 ID
     * @param file          上传文件
     * @param originalName  可选客户端传入的原始文件名
     * @return 附件视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public HealthFileVO uploadFile(Long currentUserId, MultipartFile file, String originalName) {
        LocalFileStorageService.StoredFileMeta stored =
                localFileStorageService.storeLibraryFile(currentUserId, file, originalName);
        return saveStoredFileEntity(currentUserId, BIZ_TYPE_HEALTH_DOC, stored);
    }

    /**
     * 上传 AI 问诊临时附件（PDF / JPG / PNG，最大 10MB）
     *
     * @param currentUserId 当前登录用户 ID
     * @param file          上传文件流
     * @param originalName  可选原始文件名
     * @return 附件信息视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public HealthFileVO uploadConsultTempFile(Long currentUserId, MultipartFile file, String originalName) {
        LocalFileStorageService.StoredFileMeta stored =
                localFileStorageService.storeConsultTempFile(currentUserId, file, originalName);
        return saveStoredFileEntity(currentUserId, BIZ_TYPE_CONSULT_TEMP, stored);
    }

    private HealthFileVO saveStoredFileEntity(
            Long currentUserId,
            String bizType,
            LocalFileStorageService.StoredFileMeta stored
    ) {
        HealthFile entity = new HealthFile();
        entity.setUserId(currentUserId);
        entity.setDocId(null);
        entity.setBizType(bizType);
        entity.setBizId(null);
        entity.setOriginalName(stored.originalName());
        entity.setStorageKey(stored.storageKey());
        entity.setFileExt(stored.fileExt());
        entity.setMimeType(stored.mimeType());
        entity.setFileSize(stored.fileSize());
        entity.setDeleted(0);
        entity.setCreatedAt(LocalDateTime.now());

        healthFileMapper.insert(entity);
        return toFileVO(entity);
    }

    /**
     * 新建健康资料记录并事务性绑定已上传的附件
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           新建资料入参
     * @return 创建后的资料视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public HealthDocVO createDoc(Long currentUserId, CreateHealthDocDTO dto) {
        // 1、校验资料类型与就诊日期范围（禁止未来日期）
        HealthDocType docType = HealthDocType.requireValid(dto.docType());
        LocalDate visitDate = dto.visitDate();
        LocalDate today = LocalDate.now();
        if (visitDate.isBefore(MIN_VISIT_DATE) || visitDate.isAfter(today)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "就诊日期须在 1900-01-01 至今天之间");
        }

        // 2、对附件 ID 去重并校验全部属于当前用户、未绑定其他资料
        List<Long> uniqueFileIds = new ArrayList<>(new LinkedHashSet<>(dto.fileIds()));
        if (uniqueFileIds.isEmpty() || uniqueFileIds.size() > 9) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请关联 1 至 9 个有效附件");
        }

        List<HealthFile> fetchedFiles = healthFileMapper.selectList(
                new LambdaQueryWrapper<HealthFile>().in(HealthFile::getId, uniqueFileIds)
        );
        Map<Long, HealthFile> fileMap = fetchedFiles.stream()
                .collect(Collectors.toMap(HealthFile::getId, Function.identity()));

        List<HealthFile> orderedFiles = new ArrayList<>(uniqueFileIds.size());
        for (Long fileId : uniqueFileIds) {
            HealthFile file = fileMap.get(fileId);
            if (file == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "存在无效或已删除的附件");
            }
            if (!Objects.equals(file.getUserId(), currentUserId)) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "无权绑定他人上传的附件");
            }
            if (!BIZ_TYPE_HEALTH_DOC.equals(file.getBizType()) || file.getDocId() != null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "部分附件已被其他资料使用，请重新上传");
            }
            orderedFiles.add(file);
        }

        // 3、保存健康资料主记录（标题留空时按类型和就诊日期生成）
        String trimmedTitle = dto.title() == null ? "" : dto.title().trim();
        String finalTitle = trimmedTitle.isEmpty()
                ? docType.getLabel() + "（" + visitDate + "）"
                : trimmedTitle;
        String finalRemark = dto.remark() == null ? "" : dto.remark().trim();

        boolean autoParseEnabled = isAutoDocParseReady();
        LocalDateTime now = LocalDateTime.now();
        HealthDoc doc = new HealthDoc();
        doc.setUserId(currentUserId);
        doc.setTitle(finalTitle);
        doc.setDocType(docType.getCode());
        doc.setVisitDate(visitDate);
        doc.setRemark(finalRemark);
        doc.setOcrStatus(autoParseEnabled ? OCR_STATUS_PENDING : OCR_STATUS_NONE);
        doc.setOcrText(null);
        doc.setDeleted(0);
        doc.setCreatedAt(now);
        doc.setUpdatedAt(now);
        healthDocMapper.insert(doc);

        // 4、原子绑定附件关联，防止并发重复绑定
        for (HealthFile file : orderedFiles) {
            int updated = healthFileMapper.update(
                    null,
                    new LambdaUpdateWrapper<HealthFile>()
                            .eq(HealthFile::getId, file.getId())
                            .eq(HealthFile::getUserId, currentUserId)
                            .isNull(HealthFile::getDocId)
                            .set(HealthFile::getDocId, doc.getId())
            );
            if (updated != 1) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "附件绑定冲突，请刷新后重试");
            }
            file.setDocId(doc.getId());
        }

        // 5、事务提交后投递后台异步解析任务，提取脱敏辅助参考文本
        if (autoParseEnabled) {
            dispatchBackgroundParseAfterCommit(doc.getId());
        }

        return toDocVO(doc, orderedFiles);
    }

    /**
     * 分页查询当前用户的健康资料列表
     *
     * @param currentUserId 当前登录用户 ID
     * @param keyword       可选关键词
     * @param docType       可选资料类型
     * @param recentMonths  可选近几个月筛选
     * @param pageNum       页码
     * @param pageSize      每页大小
     * @return 分页资料列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public PageVO<HealthDocVO> listDocs(
            Long currentUserId,
            String keyword,
            String docType,
            Integer recentMonths,
            int pageNum,
            int pageSize
    ) {
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.max(1, Math.min(50, pageSize));

        LambdaQueryWrapper<HealthDoc> wrapper = new LambdaQueryWrapper<HealthDoc>()
                .eq(HealthDoc::getUserId, currentUserId);

        if (docType != null && !docType.isBlank()) {
            HealthDocType validType = HealthDocType.requireValid(docType);
            wrapper.eq(HealthDoc::getDocType, validType.getCode());
        }
        if (recentMonths != null && recentMonths > 0) {
            LocalDate cutoff = LocalDate.now().minusMonths(recentMonths);
            wrapper.ge(HealthDoc::getVisitDate, cutoff);
        }
        if (keyword != null && !keyword.isBlank()) {
            String trimmedKw = keyword.trim();
            wrapper.and(w -> w.like(HealthDoc::getTitle, trimmedKw)
                    .or()
                    .like(HealthDoc::getRemark, trimmedKw));
        }

        wrapper.orderByDesc(HealthDoc::getVisitDate, HealthDoc::getId);

        Page<HealthDoc> pageReq = new Page<>(safePageNum, safePageSize);
        Page<HealthDoc> pageRes = healthDocMapper.selectPage(pageReq, wrapper);
        List<HealthDoc> docs = pageRes.getRecords();
        if (docs.isEmpty()) {
            return new PageVO<>(List.of(), pageRes.getTotal(), safePageNum, safePageSize);
        }

        // 批量查关联附件并按 docId 分组，避免 N+1 查询
        List<Long> docIds = docs.stream().map(HealthDoc::getId).toList();
        Map<Long, List<HealthFile>> filesByDocId = healthFileMapper.selectList(
                        new LambdaQueryWrapper<HealthFile>()
                                .eq(HealthFile::getUserId, currentUserId)
                                .in(HealthFile::getDocId, docIds)
                                .orderByAsc(HealthFile::getId)
                ).stream()
                .collect(Collectors.groupingBy(HealthFile::getDocId));

        List<HealthDocVO> voList = docs.stream()
                .map(doc -> toDocVO(doc, filesByDocId.getOrDefault(doc.getId(), Collections.emptyList())))
                .toList();

        return new PageVO<>(voList, pageRes.getTotal(), safePageNum, safePageSize);
    }

    /**
     * 查看指定健康资料详情（校验本人归属权）
     *
     * @param currentUserId 当前登录用户 ID
     * @param docId         资料 ID
     * @return 资料详情视图
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public HealthDocDetailVO getDocDetail(Long currentUserId, Long docId) {
        HealthDoc doc = requireOwnedDoc(currentUserId, docId);
        List<HealthFile> files = healthFileMapper.selectList(
                new LambdaQueryWrapper<HealthFile>()
                        .eq(HealthFile::getUserId, currentUserId)
                        .eq(HealthFile::getDocId, docId)
                        .orderByAsc(HealthFile::getId)
        );
        List<HealthFileVO> fileVOs = files.stream().map(this::toFileVO).toList();
        return new HealthDocDetailVO(
                doc.getId(),
                doc.getTitle(),
                doc.getDocType(),
                HealthDocType.labelOf(doc.getDocType()),
                doc.getVisitDate() != null ? doc.getVisitDate().toString() : "",
                doc.getRemark() == null ? "" : doc.getRemark(),
                doc.getOcrStatus() == null ? OCR_STATUS_NONE : doc.getOcrStatus(),
                formatDateTime(doc.getCreatedAt()),
                fileVOs,
                doc.getOcrText() == null ? "" : doc.getOcrText(),
                OCR_DISCLAIMER
        );
    }

    /**
     * 删除指定健康资料及其关联附件（事务提交后尽力清理本地磁盘文件）
     *
     * @param currentUserId 当前登录用户 ID
     * @param docId         资料 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDoc(Long currentUserId, Long docId) {
        HealthDoc doc = requireOwnedDoc(currentUserId, docId);

        List<HealthFile> attachedFiles = healthFileMapper.selectList(
                new LambdaQueryWrapper<HealthFile>()
                        .eq(HealthFile::getUserId, currentUserId)
                        .eq(HealthFile::getDocId, doc.getId())
        );

        healthDocMapper.deleteById(doc.getId());
        if (!attachedFiles.isEmpty()) {
            healthFileMapper.delete(
                    new LambdaQueryWrapper<HealthFile>()
                            .eq(HealthFile::getUserId, currentUserId)
                            .eq(HealthFile::getDocId, doc.getId())
            );
        }

        List<String> keysToDelete = attachedFiles.stream()
                .map(HealthFile::getStorageKey)
                .filter(k -> k != null && !k.isBlank())
                .toList();
        if (keysToDelete.isEmpty()) {
            return;
        }

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    keysToDelete.forEach(localFileStorageService::deleteQuietly);
                }
            });
        } else {
            keysToDelete.forEach(localFileStorageService::deleteQuietly);
        }
    }

    /**
     * 鉴权读取并下载指定资料附件
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileId        附件 ID
     * @return 文件下载流与响应头元数据
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public FileDownloadPayload downloadFile(Long currentUserId, Long fileId) {
        HealthFile file = healthFileMapper.selectById(fileId);
        if (file == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "附件不存在或已被删除");
        }
        if (!Objects.equals(file.getUserId(), currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权下载或查看他人健康资料附件");
        }

        Resource resource = localFileStorageService.loadAsResource(file.getStorageKey());
        return new FileDownloadPayload(
                resource,
                file.getOriginalName(),
                file.getMimeType(),
                file.getFileSize() == null ? 0L : file.getFileSize()
        );
    }

    /**
     * 统计当前用户个人中心展示的健康资料 4 个主分类计数
     *
     * @param currentUserId 当前登录用户 ID
     * @return 分类计数标签列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public List<LibraryTagSummaryVO> getUserLibraryTagSummary(Long currentUserId) {
        List<HealthDoc> docs = healthDocMapper.selectList(
                new LambdaQueryWrapper<HealthDoc>()
                        .select(HealthDoc::getDocType)
                        .eq(HealthDoc::getUserId, currentUserId)
        );
        Map<String, Long> countMap = docs.stream()
                .filter(d -> d.getDocType() != null)
                .collect(Collectors.groupingBy(HealthDoc::getDocType, Collectors.counting()));

        return HealthDocType.mainProfileCategories().stream()
                .map(type -> new LibraryTagSummaryVO(
                        type.getCode(),
                        type.getLabel(),
                        countMap.getOrDefault(type.getCode(), 0L)
                ))
                .toList();
    }

    /**
     * 删除未关联提问消息的 AI 问诊临时附件（校验本人归属权并清理磁盘文件）
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileId        附件 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public void deleteConsultTempFile(Long currentUserId, Long fileId) {
        HealthFile file = healthFileMapper.selectById(fileId);
        if (file == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "临时附件不存在或已被清理");
        }
        if (!Objects.equals(file.getUserId(), currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权删除他人上传的附件");
        }
        if (!BIZ_TYPE_CONSULT_TEMP.equals(file.getBizType())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该附件不属于问诊临时附件");
        }
        if (file.getBizId() != null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "已发送的问诊附件不可删除");
        }

        healthFileMapper.deleteById(file.getId());
        localFileStorageService.deleteQuietly(file.getStorageKey());
    }

    /**
     * 按 ID 列表批量校验并读取当前用户拥有的健康资料列表
     *
     * @param currentUserId 当前登录用户 ID
     * @param docIds        资料 ID 列表
     * @return 校验通过且按入参顺序排列的资料列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public List<HealthDocVO> listOwnedDocsByIds(Long currentUserId, List<Long> docIds) {
        if (docIds == null || docIds.isEmpty()) {
            return List.of();
        }
        List<Long> uniqueIds = new ArrayList<>(new LinkedHashSet<>(docIds));
        List<HealthDoc> docs = healthDocMapper.selectList(
                new LambdaQueryWrapper<HealthDoc>().in(HealthDoc::getId, uniqueIds)
        );
        Map<Long, HealthDoc> docMap = docs.stream()
                .collect(Collectors.toMap(HealthDoc::getId, Function.identity()));

        List<HealthDocVO> result = new ArrayList<>(uniqueIds.size());
        for (Long docId : uniqueIds) {
            HealthDoc doc = docMap.get(docId);
            if (doc == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "所选健康资料不存在或已被删除");
            }
            if (!Objects.equals(doc.getUserId(), currentUserId)) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "无权引用他人的健康资料");
            }
            result.add(toDocVO(doc, Collections.emptyList()));
        }
        return result;
    }

    /**
     * 按 ID 列表批量校验并读取当前用户拥有的 AI 问诊临时附件列表
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileIds       附件 ID 列表
     * @return 校验通过且按入参顺序排列的附件列表
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public List<HealthFileVO> listOwnedConsultFilesByIds(Long currentUserId, List<Long> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            return List.of();
        }
        List<Long> uniqueIds = new ArrayList<>(new LinkedHashSet<>(fileIds));
        List<HealthFile> files = healthFileMapper.selectList(
                new LambdaQueryWrapper<HealthFile>().in(HealthFile::getId, uniqueIds)
        );
        Map<Long, HealthFile> fileMap = files.stream()
                .collect(Collectors.toMap(HealthFile::getId, Function.identity()));

        List<HealthFileVO> result = new ArrayList<>(uniqueIds.size());
        for (Long fileId : uniqueIds) {
            HealthFile file = fileMap.get(fileId);
            if (file == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "所选问诊附件不存在或已被删除");
            }
            if (!Objects.equals(file.getUserId(), currentUserId)) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "无权引用他人上传的问诊附件");
            }
            if (!BIZ_TYPE_CONSULT_TEMP.equals(file.getBizType())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "附件类型不匹配，请重新上传");
            }
            result.add(toFileVO(file));
        }
        return result;
    }

    /**
     * 将已用于提问的 AI 问诊临时附件标记为已关联指定消息
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileIds       附件 ID 列表
     * @param messageId     关联的用户提问消息 ID
     * @author xiaoqi
     * @date 2026-12-01
     */
    @Override
    public void markConsultFilesBound(Long currentUserId, List<Long> fileIds, Long messageId) {
        if (fileIds == null || fileIds.isEmpty() || messageId == null) {
            return;
        }
        List<Long> uniqueIds = new ArrayList<>(new LinkedHashSet<>(fileIds));
        healthFileMapper.update(
                null,
                new LambdaUpdateWrapper<HealthFile>()
                        .eq(HealthFile::getUserId, currentUserId)
                        .eq(HealthFile::getBizType, BIZ_TYPE_CONSULT_TEMP)
                        .in(HealthFile::getId, uniqueIds)
                        .isNull(HealthFile::getBizId)
                        .set(HealthFile::getBizId, messageId)
        );
    }

    /**
     * 手动触发重新解析指定健康资料（校验本人归属权并防并发重复投递）
     *
     * @param currentUserId 当前登录用户 ID
     * @param docId         健康资料 ID
     * @return 更新状态后的资料详情视图
     * @author xiaoqi
     * @date 2026-12-15
     */
    @Override
    public HealthDocDetailVO reparseDoc(Long currentUserId, Long docId) {
        requireOwnedDoc(currentUserId, docId);
        if (aiDocumentParseGatewayClient == null || libraryOcrExecutor == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "文档解析服务暂不可用，请稍后重试");
        }
        if (runningDocIds.contains(docId)) {
            return getDocDetail(currentUserId, docId);
        }

        List<HealthFile> files = healthFileMapper.selectList(
                new LambdaQueryWrapper<HealthFile>()
                        .eq(HealthFile::getUserId, currentUserId)
                        .eq(HealthFile::getDocId, docId)
                        .orderByAsc(HealthFile::getId)
        );
        if (files == null || files.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "当前资料未绑定可解析附件");
        }

        updateDocOcrState(docId, OCR_STATUS_PENDING, null);
        dispatchBackgroundParse(docId);
        return getDocDetail(currentUserId, docId);
    }

    /**
     * 批量校验资料归属权并返回提取摘要及关联附件受控路径，供问诊链路实时或缓存复用
     *
     * @param currentUserId 当前登录用户 ID
     * @param docIds        资料 ID 列表
     * @return 校验通过且含提取文本与受控文件路径的资料上下文列表
     * @author xiaoqi
     * @date 2026-12-15
     */
    @Override
    public List<OwnedDocConsultContext> listOwnedDocContextsByIds(Long currentUserId, List<Long> docIds) {
        if (docIds == null || docIds.isEmpty()) {
            return List.of();
        }
        List<Long> uniqueIds = new ArrayList<>(new LinkedHashSet<>(docIds));
        List<HealthDoc> docs = healthDocMapper.selectList(
                new LambdaQueryWrapper<HealthDoc>().in(HealthDoc::getId, uniqueIds)
        );
        Map<Long, HealthDoc> docMap = docs.stream()
                .collect(Collectors.toMap(HealthDoc::getId, Function.identity()));

        for (Long docId : uniqueIds) {
            HealthDoc doc = docMap.get(docId);
            if (doc == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "所选健康资料不存在或已被删除");
            }
            if (!Objects.equals(doc.getUserId(), currentUserId)) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "无权引用他人的健康资料");
            }
        }

        // 批量查询全部关联附件并分组，避免循环逐条查询
        Map<Long, List<HealthFile>> filesByDocId = healthFileMapper.selectList(
                        new LambdaQueryWrapper<HealthFile>()
                                .eq(HealthFile::getUserId, currentUserId)
                                .in(HealthFile::getDocId, uniqueIds)
                                .orderByAsc(HealthFile::getId)
                ).stream()
                .collect(Collectors.groupingBy(HealthFile::getDocId));

        List<OwnedDocConsultContext> result = new ArrayList<>(uniqueIds.size());
        for (Long docId : uniqueIds) {
            HealthDoc doc = docMap.get(docId);
            List<OwnedFileConsultContext> fileContexts = filesByDocId.getOrDefault(docId, List.of()).stream()
                    .map(this::toOwnedFileContext)
                    .toList();
            String safeOcrText = OCR_STATUS_SUCCESS.equalsIgnoreCase(doc.getOcrStatus()) ? doc.getOcrText() : null;
            result.add(new OwnedDocConsultContext(
                    doc.getId(),
                    doc.getTitle(),
                    HealthDocType.labelOf(doc.getDocType()),
                    doc.getVisitDate() != null ? doc.getVisitDate().toString() : "",
                    doc.getRemark() == null ? "" : doc.getRemark(),
                    safeOcrText,
                    fileContexts
            ));
        }
        return result;
    }

    /**
     * 批量校验临时问诊附件归属权并返回受控本机路径上下文
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileIds       临时附件 ID 列表
     * @return 校验通过且含受控本机路径的附件上下文列表
     * @author xiaoqi
     * @date 2026-12-15
     */
    @Override
    public List<OwnedFileConsultContext> listOwnedConsultFileContextsByIds(Long currentUserId, List<Long> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            return List.of();
        }
        List<Long> uniqueIds = new ArrayList<>(new LinkedHashSet<>(fileIds));
        List<HealthFile> files = healthFileMapper.selectList(
                new LambdaQueryWrapper<HealthFile>().in(HealthFile::getId, uniqueIds)
        );
        Map<Long, HealthFile> fileMap = files.stream()
                .collect(Collectors.toMap(HealthFile::getId, Function.identity()));

        List<OwnedFileConsultContext> result = new ArrayList<>(uniqueIds.size());
        for (Long fileId : uniqueIds) {
            HealthFile file = fileMap.get(fileId);
            if (file == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "所选问诊附件不存在或已被删除");
            }
            if (!Objects.equals(file.getUserId(), currentUserId)) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "无权引用他人上传的问诊附件");
            }
            if (!BIZ_TYPE_CONSULT_TEMP.equals(file.getBizType())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "附件类型不匹配，请重新上传");
            }
            result.add(toOwnedFileContext(file));
        }
        return result;
    }

    private OwnedFileConsultContext toOwnedFileContext(HealthFile file) {
        String resolvedPath = localFileStorageService.exists(file.getStorageKey())
                ? localFileStorageService.resolveSafeAbsolutePath(file.getStorageKey()).toString()
                : null;
        return new OwnedFileConsultContext(
                file.getId(),
                file.getOriginalName(),
                file.getFileExt(),
                resolvedPath,
                file.getMimeType()
        );
    }

    private boolean isAutoDocParseReady() {
        return appProperties != null
                && appProperties.getAi().isDocParseEnabled()
                && aiDocumentParseGatewayClient != null
                && libraryOcrExecutor != null;
    }

    private void dispatchBackgroundParseAfterCommit(Long docId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchBackgroundParse(docId);
                }
            });
        } else {
            dispatchBackgroundParse(docId);
        }
    }

    private void dispatchBackgroundParse(Long docId) {
        if (aiDocumentParseGatewayClient == null || libraryOcrExecutor == null) {
            return;
        }
        if (!runningDocIds.add(docId)) {
            return;
        }
        try {
            libraryOcrExecutor.execute(() -> runBackgroundParse(docId));
        } catch (RejectedExecutionException ex) {
            runningDocIds.remove(docId);
            log.warn("后台解析队列已满，暂标记解析失败: docId={}", docId);
            updateDocOcrState(docId, OCR_STATUS_FAILED, "后台解析任务队列繁忙，请稍后点击重新解析");
        } catch (RuntimeException ex) {
            runningDocIds.remove(docId);
            log.warn("投递后台解析任务异常: docId={}, reason={}", docId, ex.getMessage());
            updateDocOcrState(docId, OCR_STATUS_FAILED, "文档后台解析启动失败，请点击重新解析或直接查看原件");
        }
    }

    private void runBackgroundParse(Long docId) {
        try {
            HealthDoc doc = healthDocMapper.selectById(docId);
            if (doc == null) {
                return;
            }
            List<HealthFile> attachedFiles = healthFileMapper.selectList(
                    new LambdaQueryWrapper<HealthFile>()
                            .eq(HealthFile::getUserId, doc.getUserId())
                            .eq(HealthFile::getDocId, docId)
                            .orderByAsc(HealthFile::getId)
            );
            List<DocumentParseGatewayRequest.FileInput> fileInputs = new ArrayList<>();
            if (attachedFiles != null) {
                for (HealthFile file : attachedFiles) {
                    if (!localFileStorageService.exists(file.getStorageKey())) {
                        continue;
                    }
                    String absPath = localFileStorageService.resolveSafeAbsolutePath(file.getStorageKey()).toString();
                    fileInputs.add(new DocumentParseGatewayRequest.FileInput(
                            file.getId(),
                            file.getOriginalName(),
                            absPath,
                            file.getMimeType(),
                            file.getFileExt()
                    ));
                }
            }
            if (fileInputs.isEmpty()) {
                updateDocOcrState(docId, OCR_STATUS_FAILED, "本地原始附件不存在或已被清理，请重新上传后再解析");
                return;
            }

            DocumentParseGatewayRequest req = new DocumentParseGatewayRequest(
                    doc.getUserId(),
                    doc.getId(),
                    doc.getTitle(),
                    HealthDocType.labelOf(doc.getDocType()),
                    doc.getVisitDate() != null ? doc.getVisitDate().toString() : null,
                    fileInputs,
                    null
            );
            DocumentParseGatewayResponse resp = aiDocumentParseGatewayClient.parseDocuments(req);

            HealthDoc latest = healthDocMapper.selectById(docId);
            if (latest == null) {
                return;
            }

            if ("SUCCESS".equalsIgnoreCase(resp.status()) || "BLOCKED".equalsIgnoreCase(resp.status())) {
                String textToSave = truncateOcrText(resp.formattedText());
                updateDocOcrState(docId, OCR_STATUS_SUCCESS, textToSave);
            } else {
                String fallbackMsg = (resp.warnings() != null && !resp.warnings().isEmpty())
                        ? String.join("；", resp.warnings())
                        : resp.formattedText();
                if (fallbackMsg == null || fallbackMsg.isBlank()) {
                    fallbackMsg = "文档自动解析暂未成功，请点击重新解析或直接查看原件";
                }
                updateDocOcrState(docId, OCR_STATUS_FAILED, truncateOcrText(fallbackMsg));
            }
        } catch (Throwable ex) {
            log.warn("后台执行健康资料解析发生异常: docId={}, reason={}", docId, ex.getMessage());
            updateDocOcrState(docId, OCR_STATUS_FAILED, "文档自动解析暂时不可用，请点击重新解析或直接查看原件");
        } finally {
            runningDocIds.remove(docId);
        }
    }

    private void updateDocOcrState(Long docId, String status, String ocrText) {
        healthDocMapper.update(
                null,
                new LambdaUpdateWrapper<HealthDoc>()
                        .eq(HealthDoc::getId, docId)
                        .set(HealthDoc::getOcrStatus, status)
                        .set(HealthDoc::getOcrText, ocrText)
                        .set(HealthDoc::getUpdatedAt, LocalDateTime.now())
        );
    }

    private String truncateOcrText(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.length() <= MAX_OCR_TEXT_LEN) {
            return trimmed;
        }
        return trimmed.substring(0, MAX_OCR_TEXT_LEN - 20) + "\n...(内容过长已截断)";
    }

    private HealthDoc requireOwnedDoc(Long currentUserId, Long docId) {
        HealthDoc doc = healthDocMapper.selectById(docId);
        if (doc == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "健康资料记录不存在");
        }
        if (!Objects.equals(doc.getUserId(), currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问他人的健康资料");
        }
        return doc;
    }

    private HealthDocVO toDocVO(HealthDoc doc, List<HealthFile> files) {
        List<HealthFileVO> fileVOs = files.stream().map(this::toFileVO).toList();
        return new HealthDocVO(
                doc.getId(),
                doc.getTitle(),
                doc.getDocType(),
                HealthDocType.labelOf(doc.getDocType()),
                doc.getVisitDate() != null ? doc.getVisitDate().toString() : "",
                doc.getRemark() == null ? "" : doc.getRemark(),
                doc.getOcrStatus() == null ? OCR_STATUS_NONE : doc.getOcrStatus(),
                formatDateTime(doc.getCreatedAt()),
                fileVOs
        );
    }

    private HealthFileVO toFileVO(HealthFile file) {
        return new HealthFileVO(
                file.getId(),
                file.getOriginalName(),
                file.getFileExt(),
                file.getMimeType(),
                file.getFileSize() == null ? 0L : file.getFileSize(),
                "/api/app/library/files/" + file.getId() + "/download"
        );
    }

    private String formatDateTime(LocalDateTime dateTime) {
        return dateTime == null ? "" : dateTime.format(DATE_TIME_FORMATTER);
    }
}
