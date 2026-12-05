/**
 * 患者端意见反馈模块接口契约类型定义
 */

/** 反馈处理状态编码 */
export type FeedbackStatus = 'PENDING' | 'PROCESSING' | 'RESOLVED'

/** 反馈图片附件上传结果 */
export interface FeedbackFileVO {
  /** 附件主键 ID */
  fileId: number
  /** 原始文件名 */
  originalName: string
  /** 文件扩展名 */
  fileExt: string
  /** 媒体类型 */
  mimeType: string
  /** 文件大小（字节） */
  fileSize: number
  /** 上传时间 */
  createdAt: string
}

/** 提交意见反馈请求参数 */
export interface CreateFeedbackRequest {
  /** 反馈正文内容 */
  content: string
  /** 可选联系方式 */
  contact?: string
  /** 已上传的反馈图片附件 ID 列表（最多 4 张） */
  imageFileIds?: number[]
}

/** 患者端意见反馈记录视图 */
export interface UserFeedbackVO {
  /** 反馈主键 ID */
  id: number
  /** 反馈正文内容 */
  content: string
  /** 可选联系方式 */
  contact: string
  /** 处理状态编码 */
  status: FeedbackStatus
  /** 处理状态中文名称 */
  statusLabel: string
  /** 管理员处理回复 */
  adminReply: string | null
  /** 关联图片附件 ID 列表 */
  imageFileIds: number[]
  /** 处理完成时间 */
  handledAt: string | null
  /** 提交时间 */
  createdAt: string
}
