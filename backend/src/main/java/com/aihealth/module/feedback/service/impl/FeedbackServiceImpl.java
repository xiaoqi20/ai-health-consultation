package com.aihealth.module.feedback.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.feedback.dto.CreateFeedbackDTO;
import com.aihealth.module.feedback.entity.UserFeedback;
import com.aihealth.module.feedback.mapper.UserFeedbackMapper;
import com.aihealth.module.feedback.service.FeedbackService;
import com.aihealth.module.feedback.vo.FeedbackFileVO;
import com.aihealth.module.feedback.vo.UserFeedbackVO;
import com.aihealth.module.library.entity.HealthFile;
import com.aihealth.module.library.mapper.HealthFileMapper;
import com.aihealth.module.library.service.LocalFileStorageService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 患者端意见反馈业务实现
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
@Service
@RequiredArgsConstructor
public class FeedbackServiceImpl implements FeedbackService {

    /** 意见反馈附件业务归属标识 */
    private static final String BIZ_TYPE_FEEDBACK = "FEEDBACK";

    /** 单条反馈最多允许关联的图片数量 */
    private static final int MAX_FEEDBACK_IMAGES = 4;

    private final UserFeedbackMapper userFeedbackMapper;
    private final HealthFileMapper healthFileMapper;
    private final LocalFileStorageService localFileStorageService;

    /**
     * 上传单张意见反馈图片并登记受保护附件记录
     *
     * @param currentUserId 当前登录用户 ID
     * @param file          图片文件流
     * @param originalName  可选原始文件名
     * @return 上传成功的附件视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Override
    public FeedbackFileVO uploadFeedbackImage(Long currentUserId, MultipartFile file, String originalName) {
        // 1、校验图片大小与魔数头并落盘至受保护反馈目录
        LocalFileStorageService.StoredFileMeta stored =
                localFileStorageService.storeFeedbackImage(currentUserId, file, originalName);

        // 2、保存受鉴权管理的附件元数据记录，待提交反馈时再绑定归属记录
        HealthFile entity = new HealthFile();
        entity.setUserId(currentUserId);
        entity.setDocId(null);
        entity.setBizType(BIZ_TYPE_FEEDBACK);
        entity.setBizId(null);
        entity.setOriginalName(stored.originalName());
        entity.setStorageKey(stored.storageKey());
        entity.setFileExt(stored.fileExt());
        entity.setMimeType(stored.mimeType());
        entity.setFileSize(stored.fileSize());
        entity.setDeleted(0);
        entity.setCreatedAt(LocalDateTime.now());
        healthFileMapper.insert(entity);

        return new FeedbackFileVO(
                entity.getId(),
                entity.getOriginalName(),
                entity.getFileExt(),
                entity.getMimeType(),
                entity.getFileSize(),
                entity.getCreatedAt()
        );
    }

    /**
     * 提交患者意见反馈并事务绑定已上传的图片附件
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           意见反馈提交参数
     * @return 创建成功后的意见反馈视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserFeedbackVO createFeedback(Long currentUserId, CreateFeedbackDTO dto) {
        // 1、校验并清洗反馈正文与联系方式
        String trimmedContent = dto.getContent() == null ? "" : dto.getContent().trim();
        if (trimmedContent.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请填写您的反馈意见");
        }
        String trimmedContact = dto.getContact() == null ? "" : dto.getContact().trim();

        // 2、去重保序并逐一校验待绑定的反馈图片归属权与未占用状态
        List<Long> validFileIds = normalizeFileIds(dto.getImageFileIds());
        List<HealthFile> pendingFiles = validatePendingFeedbackFiles(currentUserId, validFileIds);

        // 3、保存意见反馈主记录
        LocalDateTime now = LocalDateTime.now();
        UserFeedback feedback = new UserFeedback();
        feedback.initOnCreate(currentUserId, trimmedContent, trimmedContact, now);
        userFeedbackMapper.insert(feedback);

        // 4、将待绑定图片关联至本次新增反馈主键
        for (HealthFile file : pendingFiles) {
            file.setBizId(feedback.getId());
            healthFileMapper.updateById(file);
        }

        return toFeedbackVO(feedback, validFileIds);
    }

    /**
     * 分页查询当前登录患者提交的意见反馈记录
     *
     * @param currentUserId 当前登录用户 ID
     * @param pageNum       页码（从 1 开始）
     * @param pageSize      每页条数
     * @return 分页反馈列表结果
     * @author xiaoqi
     * @date 2026-12-05
     */
    @Override
    public PageVO<UserFeedbackVO> listMyFeedbacks(Long currentUserId, int pageNum, int pageSize) {
        // 1、规范化分页参数并查询当前患者的反馈列表
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 50);

        Page<UserFeedback> page = userFeedbackMapper.selectPage(
                new Page<>(safePageNum, safePageSize),
                new LambdaQueryWrapper<UserFeedback>()
                        .eq(UserFeedback::getUserId, currentUserId)
                        .orderByDesc(UserFeedback::getCreatedAt)
                        .orderByDesc(UserFeedback::getId)
        );

        List<UserFeedback> records = page.getRecords();
        if (records.isEmpty()) {
            return new PageVO<>(List.of(), page.getTotal(), page.getCurrent(), page.getSize());
        }

        // 2、批量回查反馈关联的图片附件 ID，避免 N+1 查询
        Map<Long, List<Long>> fileMap = loadFeedbackImageMap(currentUserId, records);
        List<UserFeedbackVO> voList = records.stream()
                .map(item -> toFeedbackVO(item, fileMap.getOrDefault(item.getId(), List.of())))
                .toList();
        return new PageVO<>(voList, page.getTotal(), page.getCurrent(), page.getSize());
    }

    /**
     * 对上传附件 ID 列表去重保序并校验数量上限
     *
     * @param rawIds 原始附件 ID 列表
     * @return 去重后的合法附件 ID 列表
     * @author xiaoqi
     * @date 2026-12-05
     */
    private List<Long> normalizeFileIds(List<Long> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            return List.of();
        }
        Set<Long> uniqueIds = new LinkedHashSet<>();
        for (Long id : rawIds) {
            if (id == null || id <= 0) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "存在非法的图片附件标识");
            }
            uniqueIds.add(id);
        }
        if (uniqueIds.size() > MAX_FEEDBACK_IMAGES) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "最多上传 4 张反馈图片");
        }
        return new ArrayList<>(uniqueIds);
    }

    /**
     * 校验待绑定的图片附件均存在、属于当前用户且未绑定到其他业务记录
     *
     * @param currentUserId 当前登录用户 ID
     * @param fileIds       去重后的附件 ID 列表
     * @return 通过校验的附件实体列表
     * @author xiaoqi
     * @date 2026-12-05
     */
    private List<HealthFile> validatePendingFeedbackFiles(Long currentUserId, List<Long> fileIds) {
        List<HealthFile> pendingFiles = new ArrayList<>();
        for (Long fileId : fileIds) {
            HealthFile file = healthFileMapper.selectById(fileId);
            if (file == null || !currentUserId.equals(file.getUserId())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "所选图片不存在或无权使用");
            }
            if (!BIZ_TYPE_FEEDBACK.equals(file.getBizType()) || file.getBizId() != null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持绑定本人刚上传的反馈图片");
            }
            pendingFiles.add(file);
        }
        return pendingFiles;
    }

    /**
     * 批量加载多条意见反馈对应的图片附件 ID 映射
     *
     * @param currentUserId 当前登录用户 ID
     * @param records       反馈实体列表
     * @return 反馈主键到图片附件 ID 列表的映射
     * @author xiaoqi
     * @date 2026-12-05
     */
    private Map<Long, List<Long>> loadFeedbackImageMap(Long currentUserId, List<UserFeedback> records) {
        List<Long> feedbackIds = records.stream().map(UserFeedback::getId).toList();
        List<HealthFile> files = healthFileMapper.selectList(
                new LambdaQueryWrapper<HealthFile>()
                        .eq(HealthFile::getUserId, currentUserId)
                        .eq(HealthFile::getBizType, BIZ_TYPE_FEEDBACK)
                        .in(HealthFile::getBizId, feedbackIds)
                        .orderByAsc(HealthFile::getId)
        );
        return files.stream().collect(Collectors.groupingBy(
                HealthFile::getBizId,
                Collectors.mapping(HealthFile::getId, Collectors.toList())
        ));
    }

    /**
     * 将意见反馈实体转换为对外视图对象
     *
     * @param entity       反馈实体
     * @param imageFileIds 关联图片附件 ID 列表
     * @return 患者端意见反馈视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    private UserFeedbackVO toFeedbackVO(UserFeedback entity, List<Long> imageFileIds) {
        return new UserFeedbackVO(
                entity.getId(),
                entity.getContent(),
                entity.getContact(),
                entity.getStatus(),
                resolveStatusLabel(entity.getStatus()),
                entity.getAdminReply(),
                imageFileIds,
                entity.getHandledAt(),
                entity.getCreatedAt()
        );
    }

    /**
     * 映射反馈处理状态为中文展示文案
     *
     * @param status 状态编码
     * @return 中文状态说明
     * @author xiaoqi
     * @date 2026-12-05
     */
    private String resolveStatusLabel(String status) {
        if ("PROCESSING".equals(status)) {
            return "处理中";
        }
        if ("RESOLVED".equals(status)) {
            return "已处理";
        }
        return "待处理";
    }
}
