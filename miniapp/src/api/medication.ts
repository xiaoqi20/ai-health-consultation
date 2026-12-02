import type {
  BatchReminderUpdateVO,
  MedicationListVO,
  MedicationPlanVO,
  MedicationRemindLogVO,
  MedicationStatusFilter,
  SaveMedicationPlanRequest,
  UpdateMedicationReminderRequest,
} from '@/types/medication'
import { request } from '@/utils/http'

/** 获取本人用药计划列表及今日用药概览 */
export function getMedicationList(status: MedicationStatusFilter = 'ALL'): Promise<MedicationListVO> {
  return request<MedicationListVO>({
    url: '/api/app/medications',
    method: 'GET',
    data: { status },
  })
}

/** 获取单条用药计划详情 */
export function getMedicationDetail(id: number): Promise<MedicationPlanVO> {
  return request<MedicationPlanVO>({
    url: `/api/app/medications/${id}`,
    method: 'GET',
  })
}

/** 新增用药计划 */
export function createMedicationPlan(data: SaveMedicationPlanRequest): Promise<MedicationPlanVO> {
  return request<MedicationPlanVO>({
    url: '/api/app/medications',
    method: 'POST',
    data: data as unknown as Record<string, unknown>,
  })
}

/** 修改用药计划 */
export function updateMedicationPlan(
  id: number,
  data: SaveMedicationPlanRequest,
): Promise<MedicationPlanVO> {
  return request<MedicationPlanVO>({
    url: `/api/app/medications/${id}`,
    method: 'PUT',
    data: data as unknown as Record<string, unknown>,
  })
}

/** 删除用药计划 */
export function deleteMedicationPlan(id: number): Promise<void> {
  return request<void>({
    url: `/api/app/medications/${id}`,
    method: 'DELETE',
  })
}

/** 更新单条用药计划提醒开关或微信订阅状态 */
export function updateMedicationReminder(
  id: number,
  data: UpdateMedicationReminderRequest,
): Promise<MedicationPlanVO> {
  return request<MedicationPlanVO>({
    url: `/api/app/medications/${id}/reminder`,
    method: 'PUT',
    data: data as unknown as Record<string, unknown>,
  })
}

/** 批量更新全部当前用药计划提醒配置 */
export function batchUpdateMedicationReminder(
  data: UpdateMedicationReminderRequest,
): Promise<BatchReminderUpdateVO> {
  return request<BatchReminderUpdateVO>({
    url: '/api/app/medications/reminder/batch',
    method: 'POST',
    data: data as unknown as Record<string, unknown>,
  })
}

/** 查询本人近期用药提醒执行日志 */
export function getMedicationRemindLogs(limit = 20): Promise<MedicationRemindLogVO[]> {
  return request<MedicationRemindLogVO[]>({
    url: '/api/app/medications/remind-logs',
    method: 'GET',
    data: { limit },
  })
}
