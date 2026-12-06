/**
 * 用户意见反馈契约模型与管理端接口封装（/api/admin/feedbacks/**）
 */
import { getBlobRequest, getRequest, putRequest } from '/@/lib/axios';
import type { PageParamModel } from '/@/api/base-model/page-param-model';
import type { PageResultModel } from '/@/api/base-model/page-result-model';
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
  /** 关联反馈图片附件主键 ID 列表 */
  imageFileIds: number[];
  /** 处理状态 */
  status: FeedbackStatus;
  /** 管理员回复内容 */
  adminReply: string;
  /** 处理管理员 ID */
  handledBy?: number | null;
  /** 处理时间 */
  handledAt: string | null;
  /** 提交时间 */
  createdAt: string;
  /** 更新时间 */
  updatedAt?: string;
}

/** 分页查询用户反馈参数 */
export interface FeedbackPageQuery extends PageParamModel {
  /** 关键词（反馈内容 / 联系方式） */
  keyword?: string;
  /** 处理状态 */
  status?: FeedbackStatus;
}

/** 处理并回复反馈表单载荷 */
export interface HandleFeedbackForm {
  /** 目标状态 */
  status: Extract<FeedbackStatus, 'PROCESSING' | 'RESOLVED'>;
  /** 回复内容 */
  adminReply: string;
}

/**
 * 清理用户反馈分页查询中的空白筛选字段
 *
 * @param query 分页与筛选条件
 * @returns 规范化后的查询参数对象
 */
function buildQueryParams(query: FeedbackPageQuery): Record<string, unknown> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
  };
  const trimmedKeyword = query.keyword?.trim();
  if (trimmedKeyword) {
    params.keyword = trimmedKeyword;
  }
  if (query.status) {
    params.status = query.status;
  }
  return params;
}

export const feedbackApi = {
  /**
   * 分页查询用户意见反馈列表
   *
   * @param query 查询与分页参数
   * @returns 用户反馈分页结果
   */
  pageFeedbacks(query: FeedbackPageQuery): Promise<PageResultModel<AdminFeedback>> {
    return getRequest<PageResultModel<AdminFeedback>>('/admin/feedbacks', buildQueryParams(query));
  },

  /**
   * 获取指定用户反馈详情
   *
   * @param id 反馈主键 ID
   * @returns 用户反馈详情视图
   */
  getFeedbackDetail(id: number): Promise<AdminFeedback> {
    return getRequest<AdminFeedback>(`/admin/feedbacks/${id}`);
  },

  /**
   * 处理并回复用户意见反馈
   *
   * @param id 反馈主键 ID
   * @param payload 处理状态与回复内容
   * @returns 更新后的用户反馈视图
   */
  handleFeedback(id: number, payload: HandleFeedbackForm): Promise<AdminFeedback> {
    return putRequest<AdminFeedback>(`/admin/feedbacks/${id}/handle`, payload);
  },

  /**
   * 带管理员 JWT 鉴权加载反馈图片二进制流
   *
   * @param fileId 附件主键 ID
   * @returns 图片 Blob 二进制流
   */
  fetchImagePreviewBlob(fileId: number): Promise<Blob> {
    return getBlobRequest(`/admin/feedbacks/files/${fileId}/preview`);
  },
};
