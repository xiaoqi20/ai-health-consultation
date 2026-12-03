import type {
  CreateHealthMetricResultVO,
  HealthMetricRecordVO,
  HealthWarningVO,
} from '@/types/health'

/** 兼容设备类别编码 */
export type DeviceCategoryCode =
  | 'SMART_WATCH'
  | 'SCALE'
  | 'BLOOD_PRESSURE'
  | 'GLUCOMETER'
  | 'OXIMETER'

/** 添加设备页顶部筛选页签编码 */
export type DeviceCatalogTabKey =
  | 'RECOMMENDED'
  | 'SMART_WATCH'
  | 'SCALE'
  | 'BLOOD_PRESSURE'
  | 'OTHER'

/** 用户绑定设备连接状态编码 */
export type DeviceConnectStatus =
  | 'DISCONNECTED'
  | 'CONNECTING'
  | 'CONNECTED'
  | 'FAILED'

/** 设备连接状态切换动作编码 */
export type DeviceConnectionAction = 'CONNECT' | 'DISCONNECT'

/** 指标数据来源编码 */
export type MetricSourceTypeCode = 'DEVICE_SYNC' | 'MANUAL' | 'SIMULATED'

/** 真实蓝牙设备单条实测指标上报明细 */
export interface SyncMetricItemRequest {
  metricType: string
  valuePrimary: number
  valueSecondary?: number
  measuredAt?: string
}

/** 兼容智能监测设备目录条目视图 */
export interface DeviceCatalogVO {
  id: number
  category: DeviceCategoryCode | string
  categoryLabel: string
  brand: string
  modelName: string
  iconUrl: string
  supportedMetrics: string[]
  connectGuide: string
  recommended: boolean
  boundByCurrentUser: boolean
  boundDeviceId: number | null
  boundConnectStatus: DeviceConnectStatus | ''
}

/** 用户已绑定监测设备视图 */
export interface UserDeviceVO {
  id: number
  catalogId: number
  category: DeviceCategoryCode | string
  categoryLabel: string
  brand: string
  modelName: string
  iconUrl: string
  deviceSn: string
  aliasName: string
  connectStatus: DeviceConnectStatus
  connectStatusLabel: string
  supportedMetrics: string[]
  connectGuide: string
  lastSyncAt: string
  createdAt: string
  updatedAt: string
}

/** 设备同步完成结果视图 */
export interface DeviceSyncResultVO {
  device: UserDeviceVO
  syncedAt: string
  syncSummary: string
  syncedMetrics: HealthMetricRecordVO[]
  triggeredWarnings: HealthWarningVO[]
  latestResult?: CreateHealthMetricResultVO
}

/** 绑定并尝试连接设备请求参数 */
export interface BindDeviceRequest {
  catalogId: number
  aliasName?: string
  deviceSn?: string
  permissionGranted: boolean
  simulateFailure?: boolean
}

/** 重命名已绑定设备请求参数 */
export interface RenameDeviceRequest {
  aliasName: string
}

/** 更新已绑定设备连接状态请求参数 */
export interface UpdateDeviceConnectionRequest {
  action: DeviceConnectionAction
  permissionGranted?: boolean
  simulateFailure?: boolean
  deviceSn?: string
}

/** 触发已连接设备同步请求参数（支持模拟或真实蓝牙实测明细上报） */
export interface SyncDeviceRequest {
  simulateAbnormal?: boolean
  metrics?: SyncMetricItemRequest[]
  sourceType?: MetricSourceTypeCode
}

/** 添加设备页分类页签配置（严格对应原型 47/48 五个页签） */
export const DEVICE_CATALOG_TABS: ReadonlyArray<{
  key: DeviceCatalogTabKey
  label: string
}> = [
  { key: 'RECOMMENDED', label: '推荐' },
  { key: 'SMART_WATCH', label: '手表' },
  { key: 'SCALE', label: '体重秤' },
  { key: 'BLOOD_PRESSURE', label: '血压计' },
  { key: 'OTHER', label: '其他' },
]

/** 设备支持采集中文指标名称映射 */
export const DEVICE_METRIC_LABEL_MAP: Readonly<Record<string, string>> = {
  BLOOD_PRESSURE: '血压',
  HEART_RATE: '心率',
  BLOOD_GLUCOSE: '血糖',
  BLOOD_OXYGEN: '血氧',
  WEIGHT: '体重',
}

/** 兼容设备与操作系统已验证基线清单（DEV-04） */
export const VERIFIED_COMPATIBILITY_LIST: ReadonlyArray<{
  categoryLabel: string
  models: string
  platforms: string
}> = [
  {
    categoryLabel: '智能手环（真实 BLE）',
    models: '小米手环 9 Pro（Xiaomi Smart Band 9 Pro）',
    platforms: '标准 0x180D 心率广播 · Chrome/Edge H5 (localhost/HTTPS) 与微信小程序真机',
  },
  {
    categoryLabel: '智能手表',
    models: 'Apple Watch Series 8 / SE、HUAWEI WATCH GT 4',
    platforms: 'iOS 15+ / Android 10+ / 微信基础库 2.25+',
  },
  {
    categoryLabel: '电子血压计',
    models: '欧姆龙 U32、鱼跃 YE680A',
    platforms: 'BLE 4.2+ 低功耗蓝牙及微信蓝牙适配层',
  },
  {
    categoryLabel: '智能体重秤',
    models: '小米体重秤 2、华为智能体脂秤 3',
    platforms: '支持广播唤醒与手机 1 米内近场识别',
  },
  {
    categoryLabel: '血糖/血氧仪',
    models: '鱼跃 580 血糖仪、鱼跃 YX306 指夹式血氧仪',
    platforms: '需开启蓝牙权限并在设备亮屏配对态连接',
  },
]

/** 判断设备型号是否支持标准 BLE 心率广播真实直连 */
export function isRealBleHeartRateDevice(modelName: string): boolean {
  const normalized = (modelName || '').trim().toLowerCase()
  return (
    normalized.includes('xiaomi smart band 9 pro')
    || normalized.includes('小米手环 9 pro')
    || normalized.includes('小米手环9pro')
  )
}
