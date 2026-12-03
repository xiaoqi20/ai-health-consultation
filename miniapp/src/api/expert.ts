import type { PageResult } from '@/types/common'
import type {
  CreateExpertOrderRequest,
  ExpertDetailVO,
  ExpertFilterOptionsVO,
  ExpertOrderDetailVO,
  ExpertOrderVO,
  ExpertSummaryVO,
  QueryExpertsParams,
  SendExpertMessageRequest,
  SendExpertMessageResultVO,
} from '@/types/expert'
import { request } from '@/utils/http'

/** 获取在线专家列表筛选可选项 */
export function getExpertFilterOptions(): Promise<ExpertFilterOptionsVO> {
  return request<ExpertFilterOptionsVO>({
    url: '/api/app/experts/filters',
    method: 'GET',
  })
}

/** 按条件分页检索在线专家列表 */
export function getExpertList(params: QueryExpertsParams = {}): Promise<PageResult<ExpertSummaryVO>> {
  return request<PageResult<ExpertSummaryVO>>({
    url: '/api/app/experts',
    method: 'GET',
    data: {
      city: params.city ?? '',
      department: params.department ?? '',
      sort: params.sort ?? 'COMPREHENSIVE',
      keyword: (params.keyword ?? '').trim(),
      page: params.page ?? 1,
      pageSize: params.pageSize ?? 10,
    },
  })
}

/** 获取指定在线专家详情 */
export function getExpertDetail(expertId: number): Promise<ExpertDetailVO> {
  return request<ExpertDetailVO>({
    url: `/api/app/experts/${expertId}`,
    method: 'GET',
  })
}

/** 确认消耗积分并发起（或复用进行中的）专家文字咨询会话 */
export function createExpertConsultOrder(
  expertId: number,
  data: CreateExpertOrderRequest,
): Promise<ExpertOrderVO> {
  return request<ExpertOrderVO>({
    url: `/api/app/experts/${expertId}/orders`,
    method: 'POST',
    data: data as unknown as Record<string, unknown>,
  })
}

/** 分页查询当前用户的专家咨询订单列表 */
export function getMyExpertOrders(page = 1, pageSize = 20): Promise<PageResult<ExpertOrderVO>> {
  return request<PageResult<ExpertOrderVO>>({
    url: '/api/app/experts/orders',
    method: 'GET',
    data: { page, pageSize },
  })
}

/** 获取指定专家咨询会话的完整对话上下文 */
export function getExpertOrderDetail(orderId: number): Promise<ExpertOrderDetailVO> {
  return request<ExpertOrderDetailVO>({
    url: `/api/app/experts/orders/${orderId}`,
    method: 'GET',
  })
}

/** 在指定专家咨询会话中发送文字消息并获取回复 */
export function sendExpertMessage(
  orderId: number,
  data: SendExpertMessageRequest,
): Promise<SendExpertMessageResultVO> {
  return request<SendExpertMessageResultVO>({
    url: `/api/app/experts/orders/${orderId}/messages`,
    method: 'POST',
    data: data as unknown as Record<string, unknown>,
  })
}

/** 主动结束进行中的专家咨询会话 */
export function endExpertOrder(orderId: number): Promise<ExpertOrderVO> {
  return request<ExpertOrderVO>({
    url: `/api/app/experts/orders/${orderId}/end`,
    method: 'POST',
  })
}
