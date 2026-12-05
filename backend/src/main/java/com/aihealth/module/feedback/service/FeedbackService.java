package com.aihealth.module.feedback.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.feedback.dto.CreateFeedbackDTO;
import com.aihealth.module.feedback.vo.FeedbackFileVO;
import com.aihealth.module.feedback.vo.UserFeedbackVO;
import org.springframework.web.multipart.MultipartFile;

/**
 * 患者端意见反馈业务接口
 *
 * @author xiaoqi
 * @date 2026-12-05
 */
public interface FeedbackService {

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
    FeedbackFileVO uploadFeedbackImage(Long currentUserId, MultipartFile file, String originalName);

    /**
     * 提交患者意见反馈并事务绑定已上传的图片附件
     *
     * @param currentUserId 当前登录用户 ID
     * @param dto           意见反馈提交参数
     * @return 创建成功后的意见反馈视图
     * @author xiaoqi
     * @date 2026-12-05
     */
    UserFeedbackVO createFeedback(Long currentUserId, CreateFeedbackDTO dto);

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
    PageVO<UserFeedbackVO> listMyFeedbacks(Long currentUserId, int pageNum, int pageSize);
}
