/**
 * 工作台概览接口（/api/admin/dashboard/**）
 */
import { getRequest } from '/@/lib/axios';

/**
 * 工作台概览统计
 */
export interface DashboardOverview {
  /** 注册用户总数 */
  totalUsers: number;
  /** AI 问诊会话总数 */
  totalConsultSessions: number;
  /** 待处理反馈数 */
  pendingFeedbackCount: number;
  /** 已入库知识库文档数 */
  indexedKnowledgeCount: number;
  /** 知识库文档总数 */
  totalKnowledgeCount: number;
  /** 在线专家数 */
  onlineExpertCount: number;
  /** 启用中的医院数 */
  enabledHospitalCount: number;
  /** 启用中的预警规则数 */
  enabledRuleCount: number;
}

export const dashboardApi = {
  /**
   * 获取工作台概览统计
   *
   * @returns 概览统计
   */
  getOverview(): Promise<DashboardOverview> {
    return getRequest<DashboardOverview>('/admin/dashboard/overview');
  },
};
