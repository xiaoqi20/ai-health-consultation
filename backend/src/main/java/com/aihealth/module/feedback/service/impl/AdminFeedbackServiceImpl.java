package com.aihealth.module.feedback.service.impl;

import com.aihealth.common.exception.BusinessException;
import com.aihealth.common.result.ErrorCode;
import com.aihealth.common.result.PageVO;
import com.aihealth.module.auth.service.UserService;
import com.aihealth.module.feedback.dto.HandleFeedbackDTO;
import com.aihealth.module.feedback.entity.UserFeedback;
import com.aihealth.module.feedback.enums.FeedbackStatus;
import com.aihealth.module.feedback.mapper.UserFeedbackMapper;
import com.aihealth.module.feedback.service.AdminFeedbackService;
import com.aihealth.module.feedback.vo.AdminFeedbackVO;
import com.aihealth.module.library.entity.HealthFile;
import com.aihealth.module.library.mapper.HealthFileMapper;
import com.aihealth.module.library.service.LocalFileStorageService;
import com.aihealth.module.library.vo.FileDownloadPayload;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 管理端用户意见反馈运营服务实现
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class AdminFeedbackServiceImpl implements AdminFeedbackService {

    /** 意见反馈图片附件业务归属标识 */
    private static final String BIZ_TYPE_FEEDBACK = "FEEDBACK";

    private final UserFeedbackMapper userFeedbackMapper;
    private final HealthFileMapper healthFileMapper;
    private final LocalFileStorageService localFileStorageService;
    private final UserService userService;

    /**
     * 分页查询用户意见反馈列表并批量组装提交者脱敏手机号与图片附件列表
     *
     * @param keyword  可选关键词
     * @param status   可选处理状态
     * @param pageNum  页码
     * @param pageSize 每页条数
     * @return 用户意见反馈分页视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public PageVO<AdminFeedbackVO> pageFeedbacks(String keyword, String status, int pageNum, int pageSize) {
        // 1、规范化分页参数并校验可选处理状态枚举
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(100, Math.max(1, pageSize));
        FeedbackStatus statusEnum = status == null || status.isBlank() ? null : FeedbackStatus.fromCode(status);
        String trimmedKeyword = keyword == null ? "" : keyword.trim();

        // 2、构造筛选与排序条件并执行分页查询
        LambdaQueryWrapper<UserFeedback> wrapper = new LambdaQueryWrapper<UserFeedback>()
                .eq(statusEnum != null, UserFeedback::getStatus, statusEnum == null ? null : statusEnum.name());

        if (!trimmedKeyword.isEmpty()) {
            wrapper.and(q -> q.like(UserFeedback::getContent, trimmedKeyword)
                    .or()
                    .like(UserFeedback::getContact, trimmedKeyword));
        }
        wrapper.orderByDesc(UserFeedback::getCreatedAt)
                .orderByDesc(UserFeedback::getId);

        Page<UserFeedback> pageResult = userFeedbackMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<UserFeedback> records = pageResult.getRecords();
        if (records.isEmpty()) {
            return new PageVO<>(List.of(), pageResult.getTotal(), safePageNum, safePageSize);
        }

        // 3、批量加载提交者脱敏手机号与关联图片附件 ID 映射，避免循环查库
        Set<Long> userIds = records.stream()
                .map(UserFeedback::getUserId)
                .filter(uid -> uid != null && uid > 0)
                .collect(Collectors.toSet());
        Map<Long, String> phoneMap = userService.getMaskedPhoneMapByIds(userIds);

        List<Long> feedbackIds = records.stream().map(UserFeedback::getId).toList();
        Map<Long, List<Long>> imageMap = loadFeedbackImageMap(feedbackIds);

        List<AdminFeedbackVO> items = records.stream()
                .map(item -> AdminFeedbackVO.from(
                        item,
                        phoneMap.getOrDefault(item.getUserId(), ""),
                        imageMap.getOrDefault(item.getId(), List.of())
                ))
                .toList();

        return new PageVO<>(items, pageResult.getTotal(), safePageNum, safePageSize);
    }

    /**
     * 查询单条用户意见反馈详情
     *
     * @param id 反馈主键 ID
     * @return 用户意见反馈视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public AdminFeedbackVO getFeedbackDetail(Long id) {
        UserFeedback feedback = requireFeedback(id);
        return buildSingleFeedbackVO(feedback);
    }

    /**
     * 处理并回复用户意见反馈
     *
     * @param id             反馈主键 ID
     * @param dto            处理状态与回复内容
     * @param currentAdminId 当前操作管理员 ID
     * @return 更新后的用户意见反馈视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminFeedbackVO handleFeedback(Long id, HandleFeedbackDTO dto, Long currentAdminId) {
        UserFeedback feedback = requireFeedback(id);
        FeedbackStatus targetStatus = FeedbackStatus.fromHandleCode(dto.getStatus());

        LocalDateTime now = LocalDateTime.now();
        feedback.setStatus(targetStatus.name());
        feedback.setAdminReply(dto.getAdminReply().trim());
        feedback.setHandledBy(currentAdminId);
        feedback.setHandledAt(now);
        feedback.setUpdatedAt(now);
        userFeedbackMapper.updateById(feedback);

        return buildSingleFeedbackVO(feedback);
    }

    /**
     * 受管理员权限校验后流式读取反馈关联图片，禁止越权访问其他业务附件
     *
     * @param fileId 附件主键 ID
     * @return 二进制文件载荷
     * @author xiaoqi
     * @date 2026-12-06
     */
    @Override
    public FileDownloadPayload previewFeedbackFile(Long fileId) {
        HealthFile file = healthFileMapper.selectById(fileId);
        if (file == null || !BIZ_TYPE_FEEDBACK.equals(file.getBizType()) || file.getBizId() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "反馈图片不存在或无权访问");
        }
        Resource resource = localFileStorageService.loadAsResource(file.getStorageKey());
        String mimeType = (file.getMimeType() == null || file.getMimeType().isBlank())
                ? "application/octet-stream"
                : file.getMimeType();
        String fileName = (file.getOriginalName() == null || file.getOriginalName().isBlank())
                ? "feedback-image." + (file.getFileExt() == null ? "png" : file.getFileExt())
                : file.getOriginalName();
        long fileSize = file.getFileSize() == null ? 0L : file.getFileSize();
        return new FileDownloadPayload(resource, fileName, mimeType, fileSize);
    }

    /**
     * 校验反馈主键是否存在
     *
     * @param id 反馈主键 ID
     * @return 用户意见反馈实体
     * @author xiaoqi
     * @date 2026-12-06
     */
    private UserFeedback requireFeedback(Long id) {
        UserFeedback entity = userFeedbackMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "未找到对应的用户反馈工单");
        }
        return entity;
    }

    /**
     * 组装单条反馈的脱敏手机号与图片附件清单
     *
     * @param feedback 反馈实体
     * @return 管理端反馈视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    private AdminFeedbackVO buildSingleFeedbackVO(UserFeedback feedback) {
        String maskedPhone = feedback.getUserId() == null
                ? ""
                : userService.getMaskedPhoneMapByIds(List.of(feedback.getUserId()))
                        .getOrDefault(feedback.getUserId(), "");
        Map<Long, List<Long>> imageMap = loadFeedbackImageMap(List.of(feedback.getId()));
        return AdminFeedbackVO.from(
                feedback,
                maskedPhone,
                imageMap.getOrDefault(feedback.getId(), List.of())
        );
    }

    /**
     * 批量加载反馈工单关联的图片附件主键列表
     *
     * @param feedbackIds 反馈主键集合
     * @return 反馈主键到图片附件 ID 列表的映射
     * @author xiaoqi
     * @date 2026-12-06
     */
    private Map<Long, List<Long>> loadFeedbackImageMap(List<Long> feedbackIds) {
        if (feedbackIds == null || feedbackIds.isEmpty()) {
            return Map.of();
        }
        List<HealthFile> files = healthFileMapper.selectList(
                new LambdaQueryWrapper<HealthFile>()
                        .eq(HealthFile::getBizType, BIZ_TYPE_FEEDBACK)
                        .in(HealthFile::getBizId, feedbackIds)
                        .orderByAsc(HealthFile::getId)
        );
        return files.stream()
                .filter(file -> file.getBizId() != null)
                .collect(Collectors.groupingBy(
                        HealthFile::getBizId,
                        Collectors.mapping(HealthFile::getId, Collectors.toList())
                ));
    }
}
