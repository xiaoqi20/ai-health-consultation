import type { PageResult } from '@/types/common'
import type {
  CreateHealthMetricRequest,
  CreateHealthMetricResultVO,
  HealthMetricType,
  HealthTrendVO,
  HealthWarningDetailVO,
  HealthWarningVO,
  RealtimeHealthVO,
  WarningReadStatus,
} from '@/types/health'
import { request } from '@/utils/http'

/** 获取实时健康数据总览与最近同步记录 */
export function getRealtimeHealth(): Promise<RealtimeHealthVO> {
  return request<RealtimeHealthVO>({
    url: '/api/app/health/realtime',
    method: 'GET',
  })
}

/** 录入一条健康指标测量记录并返回是否命中预警 */
export function createHealthMetricRecord(data: CreateHealthMetricRequest): Promise<CreateHealthMetricResultVO> {
  return request<CreateHealthMetricResultVO>({
    url: '/api/app/health/records',
    method: 'POST',
    data: data as unknown as Record<string, unknown>,
  })
}

/** 查询指定指标的趋势图数据（近 7 天或近 30 天） */
export function getHealthTrend(metricType: HealthMetricType, days = 30): Promise<HealthTrendVO> {
  return request<HealthTrendVO>({
    url: '/api/app/health/trends',
    method: 'GET',
    data: { metricType, days },
  })
}

/** 分页获取本人健康预警列表 */
export function getHealthWarnings(
  pageNum = 1,
  pageSize = 20,
  readStatus?: WarningReadStatus,
): Promise<PageResult<HealthWarningVO>> {
  return request<PageResult<HealthWarningVO>>({
    url: '/api/app/health/warnings',
    method: 'GET',
    data: {
      pageNum,
      pageSize,
      ...(readStatus ? { readStatus } : {}),
    },
  })
}

/** 获取健康预警详情（后端同步将该条标为已读） */
export function getHealthWarningDetail(id: number): Promise<HealthWarningDetailVO> {
  return request<HealthWarningDetailVO>({
    url: `/api/app/health/warnings/${id}`,
    method: 'GET',
  })
}

/** 将本人所有未读健康预警标为已读 */
export function markAllWarningsRead(): Promise<void> {
  return request<void>({
    url: '/api/app/health/warnings/read-all',
    method: 'POST',
  })
}
