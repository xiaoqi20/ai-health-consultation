import type { PageResult } from '@/types/common'
import type { CreateFeedbackRequest, FeedbackFileVO, UserFeedbackVO } from '@/types/feedback'
import { request, uploadFile } from '@/utils/http'

/**
 * 上传单张意见反馈图片（JPG / PNG / WEBP，单张上限 5MB）
 *
 * @param filePath 本地图片临时路径
 * @param originalName 可选原始文件名
 * @returns 上传成功的附件视图
 */
export function uploadFeedbackImage(filePath: string, originalName?: string): Promise<FeedbackFileVO> {
  return uploadFile<FeedbackFileVO>({
    url: '/api/app/feedback/files/upload',
    filePath,
    name: 'file',
    formData: originalName ? { originalName } : undefined,
    hideErrorToast: true,
  })
}

/**
 * 提交患者意见反馈并绑定已上传的图片附件
 *
 * @param payload 意见反馈提交载荷
 * @returns 提交成功后的反馈详情视图
 */
export function submitFeedback(payload: CreateFeedbackRequest): Promise<UserFeedbackVO> {
  return request<UserFeedbackVO, CreateFeedbackRequest>({
    url: '/api/app/feedback',
    method: 'POST',
    data: payload,
    showLoading: true,
  })
}

/**
 * 分页查询当前登录患者的历史意见反馈记录
 *
 * @param pageNum 页码，默认 1
 * @param pageSize 每页条数，默认 10
 * @returns 分页反馈结果
 */
export function getMyFeedbacks(pageNum = 1, pageSize = 10): Promise<PageResult<UserFeedbackVO>> {
  return request<PageResult<UserFeedbackVO>, { pageNum: number; pageSize: number }>({
    url: '/api/app/feedback',
    method: 'GET',
    data: { pageNum, pageSize },
    hideErrorToast: true,
  })
}
