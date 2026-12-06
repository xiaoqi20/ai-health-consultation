package com.aihealth.module.feedback.service;

import com.aihealth.common.result.PageVO;
import com.aihealth.module.feedback.dto.HandleFeedbackDTO;
import com.aihealth.module.feedback.vo.AdminFeedbackVO;
import com.aihealth.module.library.vo.FileDownloadPayload;

/**
 * 管理端用户意见反馈运营服务接口
 *
 * @author xiaoqi
 * @date 2026-12-06
 */
public interface AdminFeedbackService {

    /**
     * 分页查询用户意见反馈列表
     *
     * @param keyword  可选关键词（反馈正文或联系方式）
     * @param status   可选处理状态（PENDING / PROCESSING / RESOLVED）
     * @param pageNum  页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 反馈工单分页视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    PageVO<AdminFeedbackVO> pageFeedbacks(String keyword, String status, int pageNum, int pageSize);

    /**
     * 查询单条用户意见反馈详情
     *
     * @param id 反馈主键 ID
     * @return 用户意见反馈视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminFeedbackVO getFeedbackDetail(Long id);

    /**
     * 处理并回复指定用户意见反馈
     *
     * @param id             反馈主键 ID
     * @param dto            处理状态与回复内容
     * @param currentAdminId 当前操作管理员 ID
     * @return 更新后的用户意见反馈视图
     * @author xiaoqi
     * @date 2026-12-06
     */
    AdminFeedbackVO handleFeedback(Long id, HandleFeedbackDTO dto, Long currentAdminId);

    /**
     * 受管理员鉴权保护读取反馈关联图片文件流
     *
     * @param fileId 附件主键 ID
     * @return 文件下载流载荷
     * @author xiaoqi
     * @date 2026-12-06
     */
    FileDownloadPayload previewFeedbackFile(Long fileId);
}
