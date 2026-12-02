/** 健康指标类型 */
export type HealthMetricType = 'BLOOD_PRESSURE' | 'HEART_RATE' | 'BLOOD_GLUCOSE' | 'BLOOD_OXYGEN'

/** 测量数据来源类型 */
export type MetricSourceType = 'DEVICE_SYNC' | 'MANUAL' | 'SIMULATED'

/** 预警风险级别 */
export type WarningRiskLevel = 'LOW' | 'MEDIUM' | 'HIGH'

/** 预警阅读状态 */
export type WarningReadStatus = 'UNREAD' | 'READ'

/** 单项实时健康指标视图 */
export interface RealtimeMetricVO {
  metricType: HealthMetricType
  metricLabel: string
  unit: string
  hasData: boolean
  displayValue: string
  valuePrimary: number | null
  valueSecondary: number | null
  trendLabel: string
  trendDirection: 'UP' | 'DOWN' | 'STABLE' | 'NONE'
  sourceType: MetricSourceType | ''
  sourceLabel: string
  measuredAt: string
  syncedAt: string
}

/** 实时健康数据总览视图 */
export interface RealtimeHealthVO {
  lastSyncAt: string
  unreadWarningCount: number
  metrics: RealtimeMetricVO[]
  recentRecords: HealthMetricRecordVO[]
}

/** 录入健康指标请求参数 */
export interface CreateHealthMetricRequest {
  metricType: HealthMetricType
  valuePrimary: number
  valueSecondary?: number | null
  measuredAt?: string
}

/** 健康指标测量记录视图 */
export interface HealthMetricRecordVO {
  id: number
  metricType: HealthMetricType
  metricLabel: string
  displayValue: string
  valuePrimary: number
  valueSecondary: number | null
  unit: string
  sourceType: MetricSourceType
  sourceLabel: string
  measuredAt: string
  syncedAt: string
}

/** 趋势图序列 */
export interface HealthTrendSeriesVO {
  name: string
  color: string
  values: Array<number | null>
}

/** 指标趋势图数据视图（缺失测量日期对应值保持 null，前端不连线伪造数据） */
export interface HealthTrendVO {
  metricType: HealthMetricType
  metricLabel: string
  unit: string
  days: number
  latestValue: string
  latestTrendLabel: string
  averageValue: string
  averageTrendLabel: string
  categories: string[]
  series: HealthTrendSeriesVO[]
  hasAnyData: boolean
}

/** 预警列表项视图 */
export interface HealthWarningVO {
  id: number
  metricType: HealthMetricType
  metricLabel: string
  riskLevel: WarningRiskLevel
  riskLevelLabel: string
  title: string
  detailText: string
  triggerValue: string
  readStatus: WarningReadStatus
  triggeredAt: string
  dateGroup: string
}

/** 预警详情中的关键关注与建议卡片 */
export interface WarningInsightVO {
  title: string
  description: string
  theme: 'blue' | 'green'
}

/** 健康预警详情视图 */
export interface HealthWarningDetailVO {
  warning: HealthWarningVO
  ruleVersion: string
  trend: HealthTrendVO
  analysisLead: string
  insights: WarningInsightVO[]
  disclaimer: string
}

/** 录入指标后的返回视图（含可选新生成预警） */
export interface CreateHealthMetricResultVO {
  record: HealthMetricRecordVO
  triggeredWarning: HealthWarningVO | null
}

/** 指标中文名称 */
export function getMetricTypeLabel(metricType: HealthMetricType): string {
  switch (metricType) {
    case 'BLOOD_PRESSURE':
      return '血压'
    case 'HEART_RATE':
      return '心率'
    case 'BLOOD_GLUCOSE':
      return '血糖'
    case 'BLOOD_OXYGEN':
      return '血氧'
  }
}

/** 指标默认单位 */
export function getMetricUnit(metricType: HealthMetricType): string {
  switch (metricType) {
    case 'BLOOD_PRESSURE':
      return 'mmHg'
    case 'HEART_RATE':
      return '次/分'
    case 'BLOOD_GLUCOSE':
      return 'mmol/L'
    case 'BLOOD_OXYGEN':
      return '%'
  }
}

/** 风险等级中文显示 */
export function getRiskLevelLabel(riskLevel: WarningRiskLevel): string {
  switch (riskLevel) {
    case 'HIGH':
      return '高风险'
    case 'MEDIUM':
      return '中度风险'
    case 'LOW':
      return '轻度关注'
  }
}

/** 支持的指标选项列表 */
export const HEALTH_METRIC_OPTIONS: Array<{
  type: HealthMetricType
  label: string
  unit: string
  dualValue: boolean
  primaryLabel: string
  primaryPlaceholder: string
  secondaryLabel?: string
  secondaryPlaceholder?: string
}> = [
  {
    type: 'BLOOD_PRESSURE',
    label: '血压',
    unit: 'mmHg',
    dualValue: true,
    primaryLabel: '收缩压（高压）',
    primaryPlaceholder: '如 125',
    secondaryLabel: '舒张压（低压）',
    secondaryPlaceholder: '如 80',
  },
  {
    type: 'HEART_RATE',
    label: '心率',
    unit: '次/分',
    dualValue: false,
    primaryLabel: '心率值',
    primaryPlaceholder: '如 74',
  },
  {
    type: 'BLOOD_GLUCOSE',
    label: '血糖',
    unit: 'mmol/L',
    dualValue: false,
    primaryLabel: '血糖值',
    primaryPlaceholder: '如 5.6',
  },
  {
    type: 'BLOOD_OXYGEN',
    label: '血氧',
    unit: '%',
    dualValue: false,
    primaryLabel: '血氧饱和度',
    primaryPlaceholder: '如 98',
  },
]
