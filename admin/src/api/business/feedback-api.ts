/**
 * 用户意见反馈契约模型定义（对齐后台反馈管理接口契约）
 */
import type { FeedbackStatus } from '/@/constants/business/medical-const';

/** 反馈视图模型 */
export interface AdminFeedback {
  /** 反馈主键 ID */
  id: number;
  /** 用户 ID */
  userId: number;
  /** 脱敏用户手机号 */
  userPhoneMasked: string;
  /** 反馈正文 */
  content: string;
  /** 可选联系方式 */
  contact: string;
  /** 关联反馈图片标识或预览地址列表 */
  imagePreviews: string[];
  /** 处理状态 */
  status: FeedbackStatus;
  /** 管理员回复内容 */
  adminReply: string;
  /** 处理时间 */
  handledAt: string | null;
  /** 提交时间 */
  createdAt: string;
}

/** 处理并回复反馈表单载荷 */
export interface HandleFeedbackForm {
  /** 目标状态 */
  status: Extract<FeedbackStatus, 'PROCESSING' | 'RESOLVED'>;
  /** 回复内容 */
  adminReply: string;
}
