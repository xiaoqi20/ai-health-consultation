/**
 * 用药管理与提醒相关类型定义（严格对齐后端 DTO/VO）
 */

/** 服用频率类型 */
export type MedicationFreqType = 'DAILY' | 'WEEKLY' | 'MONTHLY' | 'CUSTOM'

/** 自定义周期单位 */
export type MedicationFreqUnit = 'DAY' | 'WEEK' | 'MONTH'

/** 用药计划状态 */
export type MedicationPlanStatus = 'ACTIVE' | 'EXPIRED' | 'STOPPED'

/** 微信订阅消息授权状态 */
export type WxSubscribeStatus = 'NOT_ASKED' | 'ACCEPTED' | 'REJECTED' | 'UNAVAILABLE'

/** 提醒发送日志状态 */
export type RemindSendStatus = 'PENDING' | 'SENT' | 'FAILED' | 'SKIPPED'

/** 列表状态筛选 */
export type MedicationStatusFilter = 'ALL' | 'ACTIVE' | 'EXPIRED'

/** 用药计划视图对象 */
export interface MedicationPlanVO {
  id: number
  drugName: string
  dosage: string
  startDate: string
  endDate: string | null
  freqType: MedicationFreqType
  freqInterval: number
  freqUnit: MedicationFreqUnit
  freqLabel: string
  remindTimes: string[]
  remark: string
  remindEnabled: boolean
  wxSubscribeStatus: WxSubscribeStatus
  wxSubscribeLabel: string
  status: MedicationPlanStatus
  statusLabel: string
  dueToday: boolean
  createdAt: string
  updatedAt: string
}

/** 今日用药摘要项 */
export interface TodayMedicationVO {
  planId: number
  drugName: string
  dosage: string
  remindTimes: string[]
  remindEnabled: boolean
  remark: string
}

/** 我的用药列表聚合视图 */
export interface MedicationListVO {
  activeCount: number
  expiredCount: number
  list: MedicationPlanVO[]
  todayPlans: TodayMedicationVO[]
}

/** 新增/编辑用药计划请求体 */
export interface SaveMedicationPlanRequest {
  drugName: string
  dosage: string
  startDate: string
  endDate?: string | null
  freqType: MedicationFreqType
  freqInterval?: number
  freqUnit?: MedicationFreqUnit
  remindTimes: string[]
  remark?: string
  remindEnabled?: boolean
  status?: MedicationPlanStatus
}

/** 更新用药提醒配置请求体 */
export interface UpdateMedicationReminderRequest {
  remindEnabled?: boolean
  wxSubscribeStatus?: WxSubscribeStatus
}

/** 批量更新提醒结果视图 */
export interface BatchReminderUpdateVO {
  updatedCount: number
  plans: MedicationPlanVO[]
}

/** 用药提醒发送日志视图对象 */
export interface MedicationRemindLogVO {
  id: number
  planId: number
  drugName: string
  scheduledDate: string
  scheduledTime: string
  channel: string
  sendStatus: RemindSendStatus
  sendStatusLabel: string
  failReason: string
  sentAt: string
  createdAt: string
}

/** 根据频率字段生成可读中文描述 */
export function getFreqLabel(
  freqType: MedicationFreqType,
  freqInterval = 1,
  freqUnit: MedicationFreqUnit = 'DAY',
): string {
  if (freqType === 'DAILY') return '每天'
  if (freqType === 'WEEKLY') return '每周'
  if (freqType === 'MONTHLY') return '每月'
  const unitMap: Record<MedicationFreqUnit, string> = {
    DAY: '天',
    WEEK: '周',
    MONTH: '月',
  }
  const safeInterval = Math.max(1, Math.trunc(freqInterval || 1))
  return `每 ${safeInterval} ${unitMap[freqUnit] ?? '天'}`
}

/** 获取用药计划状态中文标签 */
export function getPlanStatusLabel(status: MedicationPlanStatus): string {
  if (status === 'EXPIRED') return '已过期'
  if (status === 'STOPPED') return '已停用'
  return '当前用药'
}

/** 获取微信订阅授权状态中文标签 */
export function getWxSubscribeStatusLabel(status: WxSubscribeStatus): string {
  if (status === 'ACCEPTED') return '已授权'
  if (status === 'REJECTED') return '已拒绝'
  if (status === 'UNAVAILABLE') return '暂不可用'
  return '未授权'
}

/** 获取提醒发送日志状态中文标签 */
export function getRemindSendStatusLabel(status: RemindSendStatus): string {
  if (status === 'SENT') return '已触发'
  if (status === 'FAILED') return '发送失败'
  if (status === 'SKIPPED') return '已跳过'
  return '待触发'
}

/** 获取本地今日日期字符串（yyyy-MM-dd） */
export function formatTodayDate(): string {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  const d = String(now.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}
