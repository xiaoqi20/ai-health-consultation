import type { PageResult } from '@/types/common'
import type {
  CreateSubscriptionOrderRequest,
  PointsLedgerItemVO,
  PointsSummaryVO,
  QueryPointsLedgerParams,
  RestoreSubscriptionResultVO,
  SubscriptionOrderResultVO,
  SubscriptionOverviewVO,
  UserSubscriptionVO,
} from '@/types/subscription'
import { request } from '@/utils/http'

/** 获取会员订阅方案与当前权益状态总览 */
export function getSubscriptionOverview(): Promise<SubscriptionOverviewVO> {
  return request<SubscriptionOverviewVO>({
    url: '/api/app/subscription/overview',
    method: 'GET',
  })
}

/** 确认支付开通或续订会员订阅（携带防重幂等标识） */
export function createSubscriptionOrder(
  data: CreateSubscriptionOrderRequest,
): Promise<SubscriptionOrderResultVO> {
  return request<SubscriptionOrderResultVO>({
    url: '/api/app/subscription/orders',
    method: 'POST',
    data: data as unknown as Record<string, unknown>,
  })
}

/** 查询当前用户的历史订阅订单列表 */
export function getSubscriptionOrders(): Promise<UserSubscriptionVO[]> {
  return request<UserSubscriptionVO[]>({
    url: '/api/app/subscription/orders',
    method: 'GET',
  })
}

/** 取消当前生效中的连续订阅 */
export function cancelSubscription(): Promise<SubscriptionOverviewVO> {
  return request<SubscriptionOverviewVO>({
    url: '/api/app/subscription/cancel',
    method: 'POST',
  })
}

/** 核验已支付记录并恢复有效会员状态（不产生扣费） */
export function restoreSubscription(): Promise<RestoreSubscriptionResultVO> {
  return request<RestoreSubscriptionResultVO>({
    url: '/api/app/subscription/restore',
    method: 'POST',
  })
}

/** 查询当前用户的积分可用余额与累计收支汇总 */
export function getPointsSummary(): Promise<PointsSummaryVO> {
  return request<PointsSummaryVO>({
    url: '/api/app/points/summary',
    method: 'GET',
  })
}

/** 分页查询当前用户的权威积分变动流水明细 */
export function getPointsLedger(
  params: QueryPointsLedgerParams = {},
): Promise<PageResult<PointsLedgerItemVO>> {
  return request<PageResult<PointsLedgerItemVO>>({
    url: '/api/app/points/ledger',
    method: 'GET',
    data: {
      direction: params.direction ?? 'ALL',
      page: params.page ?? 1,
      pageSize: params.pageSize ?? 20,
    },
  })
}
