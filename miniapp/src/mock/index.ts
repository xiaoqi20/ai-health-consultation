import type {
  AgreementInfoVO,
  LoginResponse,
  PasswordLoginRequest,
  RegisterRequest,
  ResetPasswordRequest,
  SendSmsRequest,
  SendSmsResponse,
  SmsLoginRequest,
  UpdatePasswordRequest,
  VerifyResetPasswordRequest,
  WechatBindLoginRequest,
  WechatBindRequest,
  WechatLoginRequest,
  WechatLoginResponse,
} from '@/types/auth'
import type { ApiResult, HttpMethod, PageResult } from '@/types/common'
import type {
  ConsultAskRequest,
  ConsultAttachmentVO,
  ConsultCancelRequest,
  ConsultCancelVO,
  ConsultHomeVO,
  ConsultMessageVO,
  ConsultReferenceVO,
  ConsultReplyType,
  ConsultReplyVO,
  ConsultSessionType,
  ConsultSessionVO,
  ConsultSummaryCardVO,
} from '@/types/consult'
import type {
  CreateHealthMetricRequest,
  CreateHealthMetricResultVO,
  HealthMetricRecordVO,
  HealthMetricType,
  HealthTrendVO,
  HealthWarningDetailVO,
  HealthWarningVO,
  RealtimeHealthVO,
  RealtimeMetricVO,
  WarningReadStatus,
  WarningRiskLevel,
} from '@/types/health'
import { getMetricTypeLabel, getMetricUnit, getRiskLevelLabel } from '@/types/health'
import type {
  CreateHealthDocRequest,
  HealthDocDetailVO,
  HealthDocType,
  HealthDocVO,
  HealthFileVO,
  QueryHealthDocsParams,
} from '@/types/library'
import { getDocTypeLabel, HEALTH_DOC_TYPE_OPTIONS } from '@/types/library'
import type {
  BatchReminderUpdateVO,
  MedicationFreqType,
  MedicationFreqUnit,
  MedicationListVO,
  MedicationPlanStatus,
  MedicationPlanVO,
  MedicationRemindLogVO,
  SaveMedicationPlanRequest,
  TodayMedicationVO,
  UpdateMedicationReminderRequest,
} from '@/types/medication'
import {
  formatTodayDate,
  getFreqLabel,
  getPlanStatusLabel,
  getWxSubscribeStatusLabel,
} from '@/types/medication'
import type {
  AllergyItemVO,
  ChronicDiseaseVO,
  CreateAllergyRequest,
  FamilyHistoryVO,
  HealthArchiveVO,
  SaveChronicDiseaseRequest,
  SaveFamilyHistoryRequest,
  UpdateBasicInfoRequest,
} from '@/types/profile'
import type {
  CreateExpertOrderRequest,
  ExpertDetailVO,
  ExpertFilterOptionsVO,
  ExpertMessageVO,
  ExpertOrderDetailVO,
  ExpertOrderVO,
  ExpertSortCode,
  ExpertSummaryVO,
  QueryExpertsParams,
  SendExpertMessageRequest,
  SendExpertMessageResultVO,
} from '@/types/expert'
import type { HospitalListVO, HospitalVO, QueryHospitalsParams } from '@/types/hospital'
import type {
  CreateSubscriptionOrderRequest,
  PointsLedgerDirection,
  PointsLedgerItemVO,
  PointsSummaryVO,
  QueryPointsLedgerParams,
  RestoreSubscriptionResultVO,
  SubscriptionOrderResultVO,
  SubscriptionOverviewVO,
  SubscriptionPayChannel,
  SubscriptionPlanVO,
  UserSubscriptionVO,
} from '@/types/subscription'
import type { FeedbackFileVO, UserFeedbackVO } from '@/types/feedback'
import type { LibraryTagSummary, UpdateUserProfileRequest, UserProfileVO } from '@/types/user'

interface SmsRecord {
  code: string
  expiresAt: number
  lastSentAt: number
  attempts: number
}

/** 内存模拟短信验证码存储（带 5 分钟 TTL、60 秒冷却、5 次错误限制） */
const smsStore = new Map<string, SmsRecord>()

/** 内存模拟用户资料（中性演示占位，脱敏手机号） */
let mockProfile: UserProfileVO = {
  userId: 10001,
  phoneMasked: '159****9998',
  nickname: '健康演示用户',
  avatarUrl: '/static/avatar.png',
  memberStatus: 'FREE',
  pointsBalance: 0,
  hasPassword: false,
  wxBound: false,
  libraryTags: [
    { docType: 'OUTPATIENT', label: '门诊病历', count: 0 },
    { docType: 'INPATIENT', label: '住院病历', count: 0 },
    { docType: 'EXAM_REPORT', label: '检查报告', count: 0 },
    { docType: 'LAB_REPORT', label: '检验报告', count: 0 },
  ],
}

/** 内存模拟健康资料库存储（默认空态，严禁预填原型虚假病历数据） */
let mockLibrarySeq = 1
const mockLibraryFiles = new Map<number, { file: HealthFileVO; docId: number | null }>()
const mockLibraryDocs: HealthDocDetailVO[] = []

function syncMockLibraryTags(): LibraryTagSummary[] {
  const mainTypes: HealthDocType[] = ['OUTPATIENT', 'INPATIENT', 'EXAM_REPORT', 'LAB_REPORT']
  const tags = mainTypes.map((docType) => ({
    docType,
    label: getDocTypeLabel(docType),
    count: mockLibraryDocs.filter((doc) => doc.docType === docType).length,
  }))
  mockProfile = {
    ...mockProfile,
    libraryTags: tags,
  }
  return tags
}

/** 内存模拟健康档案（默认空态，严禁预填原型虚假示例数据） */
let mockArchiveIdSeq = 1
const mockArchive: HealthArchiveVO = {
  basicInfo: {
    realName: '',
    gender: 'UNKNOWN',
    bloodType: 'UNKNOWN',
    heightCm: null,
    weightKg: null,
    aiReadAuthorized: false,
  },
  allergies: [],
  chronicDiseases: [],
  familyHistories: [],
}

/** 内存模拟 AI 问诊会话与临时附件存储 */
let mockConsultSeq = 1
const mockConsultFiles = new Map<number, { file: HealthFileVO; bound: boolean }>()
const mockConsultSessions: ConsultSessionVO[] = []
const mockConsultMessages = new Map<number, ConsultMessageVO[]>()

/** 内存模拟健康指标与预警记录（默认严格空态，不预置虚假演示预警） */
let mockHealthSeq = 1
const mockHealthRecords: HealthMetricRecordVO[] = []
const mockHealthWarnings: HealthWarningVO[] = []

function formatMetricDisplay(type: HealthMetricType, primary: number, secondary: number | null): string {
  if (type === 'BLOOD_PRESSURE' && secondary !== null) {
    return `${Math.round(primary)}/${Math.round(secondary)}`
  }
  if (type === 'BLOOD_GLUCOSE') {
    return primary.toFixed(1)
  }
  return String(Math.round(primary))
}

function buildMockTrend(metricType: HealthMetricType, days: number): HealthTrendVO {
  const safeDays = Math.max(7, Math.min(days, 90))
  const today = new Date()
  const categories: string[] = []
  const primaryValues: Array<number | null> = []
  const secondaryValues: Array<number | null> = []

  const filtered = mockHealthRecords
    .filter((r) => r.metricType === metricType)
    .sort((a, b) => a.measuredAt.localeCompare(b.measuredAt))

  const dayLatestMap = new Map<string, HealthMetricRecordVO>()
  for (const item of filtered) {
    dayLatestMap.set(item.measuredAt.slice(0, 10), item)
  }

  for (let i = safeDays - 1; i >= 0; i--) {
    const d = new Date(today)
    d.setDate(today.getDate() - i)
    const isoDate = d.toISOString().slice(0, 10)
    const label = `${d.getMonth() + 1}/${d.getDate()}`
    categories.push(label)
    const hit = dayLatestMap.get(isoDate)
    if (hit) {
      primaryValues.push(hit.valuePrimary)
      secondaryValues.push(hit.valueSecondary)
    } else {
      primaryValues.push(null)
      secondaryValues.push(null)
    }
  }

  const hasAnyData = filtered.length > 0
  const latest = hasAnyData ? filtered[filtered.length - 1] : null
  const prev = filtered.length > 1 ? filtered[filtered.length - 2] : null

  let latestValue = '--'
  let latestTrendLabel = '暂无对比数据'
  let averageValue = '--'
  let averageTrendLabel = '暂无均值'

  if (latest) {
    latestValue = latest.displayValue
    if (prev) {
      const diff = latest.valuePrimary - prev.valuePrimary
      latestTrendLabel = diff > 0 ? '↑ 较上次升高' : diff < 0 ? '↓ 较上次下降' : '与上次持平'
    } else {
      latestTrendLabel = '首次测量记录'
    }
    const avgP = filtered.reduce((acc, cur) => acc + cur.valuePrimary, 0) / filtered.length
    if (metricType === 'BLOOD_PRESSURE') {
      const secList = filtered.filter((r) => r.valueSecondary !== null)
      const avgS =
        secList.length > 0
          ? secList.reduce((acc, cur) => acc + (cur.valueSecondary ?? 0), 0) / secList.length
          : 0
      averageValue = `${Math.round(avgP)}/${Math.round(avgS)}`
    } else if (metricType === 'BLOOD_GLUCOSE') {
      averageValue = avgP.toFixed(1)
    } else {
      averageValue = String(Math.round(avgP))
    }
    averageTrendLabel = latest.valuePrimary > avgP ? '↑ 近期偏高' : '波动平稳'
  }

  const series =
    metricType === 'BLOOD_PRESSURE'
      ? [
          { name: '收缩压', color: '#D14338', values: primaryValues },
          { name: '舒张压', color: '#2C6AE3', values: secondaryValues },
        ]
      : [{ name: getMetricTypeLabel(metricType), color: '#165DFF', values: primaryValues }]

  return {
    metricType,
    metricLabel: getMetricTypeLabel(metricType),
    unit: getMetricUnit(metricType),
    days: safeDays,
    latestValue,
    latestTrendLabel,
    averageValue,
    averageTrendLabel,
    categories,
    series,
    hasAnyData,
  }
}

function evaluateMockWarning(record: HealthMetricRecordVO): HealthWarningVO | null {
  const { metricType, valuePrimary, valueSecondary } = record
  let riskLevel: WarningRiskLevel | null = null
  let title = ''
  let detailText = ''

  if (metricType === 'BLOOD_PRESSURE' && valueSecondary !== null) {
    if (valuePrimary >= 160 || valueSecondary >= 100) {
      riskLevel = 'HIGH'
      title = '血压明显升高提示'
      detailText = '本次测得血压显著高于常规参考区间，建议静坐休息后复测，如有不适请及时线下就诊评估。'
    } else if (valuePrimary >= 140 || valueSecondary >= 90) {
      riskLevel = 'MEDIUM'
      title = '血压偏高关注提示'
      detailText = '本次血压高于常规参考范围，建议保持规律监测并关注近期波动情况，必要时咨询执业医师。'
    }
  } else if (metricType === 'HEART_RATE') {
    if (valuePrimary > 100) {
      riskLevel = 'MEDIUM'
      title = '静息心率偏快提示'
      detailText = '本次心率高于静息参考区间，建议平稳休息 10 分钟后复测，若持续偏快请结合症状咨询医生。'
    } else if (valuePrimary < 50) {
      riskLevel = 'MEDIUM'
      title = '心率偏慢关注提示'
      detailText = '本次心率低于常规参考区间，如伴有头晕或乏力，请及时前往医疗机构进一步检查。'
    }
  } else if (metricType === 'BLOOD_GLUCOSE' && valuePrimary >= 7.0) {
    riskLevel = 'MEDIUM'
    title = '血糖偏高关注提示'
    detailText = '本次血糖数值偏高，建议结合空腹或餐后状态持续记录，规律监测后向医生咨询饮食与管理建议。'
  } else if (metricType === 'BLOOD_OXYGEN' && valuePrimary < 94) {
    riskLevel = 'HIGH'
    title = '血氧饱和度偏低提示'
    detailText = '本次血氧饱和度低于 94%，建议重新规范测量确认；若伴随胸闷或呼吸不适请立即就医。'
  }

  if (!riskLevel) return null
  const warning: HealthWarningVO = {
    id: mockHealthSeq++,
    metricType,
    metricLabel: getMetricTypeLabel(metricType),
    riskLevel,
    riskLevelLabel: getRiskLevelLabel(riskLevel),
    title,
    detailText,
    triggerValue: `${record.displayValue} ${record.unit}`,
    readStatus: 'UNREAD',
    triggeredAt: record.measuredAt,
    dateGroup: '今天',
  }
  mockHealthWarnings.unshift(warning)
  return warning
}

const MOCK_DISCLAIMER = '以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。'

/** 内存模拟用药计划列表与提醒发送日志（默认空态，由用户新增操作驱动） */
let mockMedicationSeq = 1
const mockMedicationPlans: MedicationPlanVO[] = []
const mockMedicationRemindLogs: MedicationRemindLogVO[] = []

function resolveMockPlanStatus(plan: MedicationPlanVO, today: string): MedicationPlanStatus {
  if (plan.status === 'STOPPED') return 'STOPPED'
  if (plan.endDate && plan.endDate < today) return 'EXPIRED'
  return 'ACTIVE'
}

function isMockPlanDueToday(plan: MedicationPlanVO, today: string): boolean {
  if (resolveMockPlanStatus(plan, today) !== 'ACTIVE') return false
  if (today < plan.startDate) return false
  if (plan.endDate && today > plan.endDate) return false
  const start = new Date(`${plan.startDate}T00:00:00`)
  const target = new Date(`${today}T00:00:00`)
  const diffDays = Math.round((target.getTime() - start.getTime()) / 86_400_000)
  if (diffDays < 0) return false
  if (plan.freqType === 'DAILY') return true
  if (plan.freqType === 'WEEKLY') return diffDays % 7 === 0
  if (plan.freqType === 'MONTHLY') return start.getDate() === target.getDate()
  if (plan.freqUnit === 'WEEK') return diffDays % (7 * plan.freqInterval) === 0
  if (plan.freqUnit === 'MONTH') {
    const monthDiff =
      (target.getFullYear() - start.getFullYear()) * 12 + (target.getMonth() - start.getMonth())
    return monthDiff >= 0 && monthDiff % plan.freqInterval === 0 && start.getDate() === target.getDate()
  }
  return diffDays % plan.freqInterval === 0
}

function normalizeMockPlan(plan: MedicationPlanVO): MedicationPlanVO {
  const today = formatTodayDate()
  const status = resolveMockPlanStatus(plan, today)
  return {
    ...plan,
    status,
    statusLabel: getPlanStatusLabel(status),
    freqLabel: getFreqLabel(plan.freqType, plan.freqInterval, plan.freqUnit),
    wxSubscribeLabel: getWxSubscribeStatusLabel(plan.wxSubscribeStatus),
    dueToday: isMockPlanDueToday({ ...plan, status }, today),
  }
}

function buildMockMedicationList(statusFilter: string): MedicationListVO {
  const normalized = mockMedicationPlans.map(normalizeMockPlan)
  const activeList = normalized.filter((item) => item.status === 'ACTIVE')
  const expiredList = normalized.filter((item) => item.status !== 'ACTIVE')
  const list =
    statusFilter === 'ACTIVE'
      ? activeList
      : statusFilter === 'EXPIRED'
        ? expiredList
        : normalized
  const todayPlans: TodayMedicationVO[] = activeList
    .filter((item) => item.dueToday)
    .map((item) => ({
      planId: item.id,
      drugName: item.drugName,
      dosage: item.dosage,
      remindTimes: item.remindTimes,
      remindEnabled: item.remindEnabled,
      remark: item.remark,
    }))
  return {
    activeCount: activeList.length,
    expiredCount: expiredList.length,
    list,
    todayPlans,
  }
}

function validateAndNormalizeMockSave(body: SaveMedicationPlanRequest): {
  error?: string
  freqType: MedicationFreqType
  freqInterval: number
  freqUnit: MedicationFreqUnit
  remindTimes: string[]
} {
  const freqType = body.freqType
  const freqInterval =
    freqType === 'CUSTOM' ? Math.trunc(Number(body.freqInterval ?? 0)) : 1
  const freqUnit: MedicationFreqUnit =
    freqType === 'WEEKLY'
      ? 'WEEK'
      : freqType === 'MONTHLY'
        ? 'MONTH'
        : freqType === 'CUSTOM'
          ? (body.freqUnit ?? 'DAY')
          : 'DAY'
  if (freqType === 'CUSTOM' && (!Number.isInteger(freqInterval) || freqInterval < 1 || freqInterval > 365)) {
    return { error: '自定义间隔必须为 1~365 的正整数', freqType, freqInterval: 1, freqUnit: 'DAY', remindTimes: [] }
  }
  const timePattern = /^([01]\d|2[0-3]):[0-5]\d$/
  const times = Array.from(new Set((body.remindTimes ?? []).map((t) => t.trim()).filter(Boolean))).sort()
  if (times.length === 0 || times.length > 8 || !times.every((t) => timePattern.test(t))) {
    return { error: '请填写 1~8 个合法服药时间点（HH:mm）', freqType, freqInterval, freqUnit, remindTimes: [] }
  }
  return { freqType, freqInterval, freqUnit, remindTimes: times }
}

function nowFormatted(): string {
  return new Date().toISOString().replace('T', ' ').slice(0, 19)
}

function hasUrgentSymptom(question: string): boolean {
  const keywords = ['胸痛', '胸闷', '呼吸困难', '喘不上气', '昏迷', '意识模糊', '抽搐', '咯血', '大出血', '剧烈头痛']
  return keywords.some((kw) => question.includes(kw))
}

const mockExperts: ExpertDetailVO[] = [
  {
    id: 1,
    name: '张志明',
    initial: '张',
    avatarUrl: '',
    title: '主任医师',
    department: '内科',
    hospitalName: '北京协和医院',
    province: '北京',
    city: '北京',
    rating: 4.95,
    consultCount: 2860,
    consultCountText: '2800+',
    specialtyTags: ['高血压管理', '冠心病随访', '糖尿病慢病管理', '内分泌代谢'],
    bio: '从事大内科与心血管慢病管理临床工作 15 年，擅长高血压分层评估、糖脂代谢异常综合干预及老年多病共存用药梳理。',
    textConsultPoints: 10,
    voiceEnabled: false,
    videoEnabled: false,
    status: 'ONLINE',
    userPointsBalance: 0,
    activeOrderId: null,
    serviceRules: [],
    voiceVideoNotice: '语音/视频咨询将在服务商、排班与计费规则确认后开放，当前请使用线上文字咨询。',
  },
  {
    id: 2,
    name: '陈思远',
    initial: '陈',
    avatarUrl: '',
    title: '副主任医师',
    department: '儿科',
    hospitalName: '复旦大学附属华山医院',
    province: '上海',
    city: '上海',
    rating: 4.98,
    consultCount: 3120,
    consultCountText: '3100+',
    specialtyTags: ['儿童发热护理', '小儿呼吸道', '生长发育评估', '过敏防护'],
    bio: '从事儿科门急诊临床工作 16 年，擅长儿童急性发热居家物理降温评估、呼吸道感染护理及过敏体质日常防护指导。',
    textConsultPoints: 10,
    voiceEnabled: false,
    videoEnabled: false,
    status: 'ONLINE',
    userPointsBalance: 0,
    activeOrderId: null,
    serviceRules: [],
    voiceVideoNotice: '语音/视频咨询将在服务商、排班与计费规则确认后开放，当前请使用线上文字咨询。',
  },
  {
    id: 3,
    name: '吴清扬',
    initial: '吴',
    avatarUrl: '',
    title: '主任医师',
    department: '中医科',
    hospitalName: '浙江大学医学院附属第一医院',
    province: '浙江',
    city: '杭州',
    rating: 4.96,
    consultCount: 2560,
    consultCountText: '2500+',
    specialtyTags: ['失眠调理', '脾胃养护', '体质辨识', '慢病调理'],
    bio: '从事中医内科临床 20 年，擅长亚健康疲劳、失眠多梦、脾胃虚弱的中医体质辨识与四季膳食作息调护建议。',
    textConsultPoints: 10,
    voiceEnabled: false,
    videoEnabled: false,
    status: 'ONLINE',
    userPointsBalance: 0,
    activeOrderId: null,
    serviceRules: [],
    voiceVideoNotice: '语音/视频咨询将在服务商、排班与计费规则确认后开放，当前请使用线上文字咨询。',
  },
]

let mockExpertOrderSeq = 100
let mockExpertMessageSeq = 500
const mockExpertOrders: ExpertOrderVO[] = []
const mockExpertMessagesMap = new Map<number, ExpertMessageVO[]>()

interface MockHospitalSeed extends Omit<HospitalVO, 'distanceKm' | 'distanceText' | 'bookingAvailable' | 'bookingUrl' | 'bookingNotice'> {}

const mockHospitals: MockHospitalSeed[] = [
  {
    id: 1,
    name: '北京协和医院（东单院区）',
    levelTag: '三级甲等',
    province: '北京',
    city: '北京',
    address: '北京市东城区帅府园一号',
    phone: '010-69156114',
    businessHours: '门诊 08:00-17:00（急诊 24 小时）',
    latitude: 39.91231,
    longitude: 116.41602,
  },
  {
    id: 2,
    name: '首都医科大学附属北京同仁医院（崇文门院区）',
    levelTag: '三级甲等',
    province: '北京',
    city: '北京',
    address: '北京市东城区东交民巷1号',
    phone: '010-58266699',
    businessHours: '门诊 08:00-17:00（急诊 24 小时）',
    latitude: 39.90328,
    longitude: 116.41668,
  },
  {
    id: 3,
    name: '上海交通大学医学院附属瑞金医院',
    levelTag: '三级甲等',
    province: '上海',
    city: '上海',
    address: '上海市黄浦区瑞金二路197号',
    phone: '021-64370045',
    businessHours: '门诊 08:00-17:00（急诊 24 小时）',
    latitude: 31.21164,
    longitude: 121.46752,
  },
]

function calcMockHaversineKm(lat1: number, lng1: number, lat2: number, lng2: number): number {
  const toRad = (deg: number) => (deg * Math.PI) / 180
  const dLat = toRad(lat2 - lat1)
  const dLng = toRad(lng2 - lng1)
  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2)
  return 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
}

let mockMemberExpireAt: string | null = null
let mockSubscriptionSeq = 1
const mockSubscriptionOrders: UserSubscriptionVO[] = []
const mockSubRequestOrderMap = new Map<string, number>()
let mockPointsLedgerSeq = 1
const mockPointsLedgers: PointsLedgerItemVO[] = []
let mockFeedbackSeq = 1
let mockFeedbackFileSeq = 1
const mockFeedbackList: UserFeedbackVO[] = []

const mockSubscriptionPlans: SubscriptionPlanVO[] = [
  {
    id: 1,
    planCode: 'MONTHLY_VIP_300',
    planName: '连续包月会员',
    priceAmount: 19.9,
    originPriceAmount: 39.9,
    durationDays: 30,
    monthlyPointsGrant: 300,
    autoRenew: true,
    benefits: [
      'AI 智能问诊，不限次数健康咨询参考',
      '个性化健康趋势建议与风险预警',
      '每月赠送 300 积分，专业医生一对一文字咨询',
      '智能病历健康资料云端归档管理',
    ],
    promoTag: '首月特惠',
  },
]

function formatDateTime(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

function resolveMockPayChannelLabel(channel: SubscriptionPayChannel): string {
  if (channel === 'MOCK_WECHAT') return '微信支付'
  if (channel === 'MOCK_ALIPAY') return '支付宝'
  if (channel === 'MOCK_BANK') return '银行卡支付'
  return '模拟支付'
}

function buildMockSubscriptionOverview(): SubscriptionOverviewVO {
  const nowMs = Date.now()
  const activeOrder =
    mockSubscriptionOrders.find((item) => item.status === 'ACTIVE' && new Date(item.expireAt).getTime() > nowMs) ??
    mockSubscriptionOrders.find((item) => item.payStatus === 'PAID' && new Date(item.expireAt).getTime() > nowMs) ??
    null
  const isVipActive = Boolean(mockMemberExpireAt && new Date(mockMemberExpireAt).getTime() > nowMs)
  return {
    memberStatus: isVipActive ? 'VIP' : 'FREE',
    isVipActive,
    memberExpireAt: isVipActive ? mockMemberExpireAt : null,
    pointsBalance: mockProfile.pointsBalance,
    accountDisplay: `${mockProfile.nickname} (${mockProfile.phoneMasked})`,
    activeSubscription: activeOrder,
    plans: mockSubscriptionPlans,
    renewNotice: '连续包月到期自动续费，支持随时在本页取消连续订阅',
    mockPayNotice: '当前处于本地演示环境，确认支付将生成模拟支付回执并实时同步 300 积分到账',
    agreementSummary:
      '开通即代表同意《会员服务协议》与《自动扣费协议》，虚拟会员及赠送积分一经发放不支持无故退款，可随时取消下期续费。',
  }
}

function maskPhone(phone: string): string {
  if (phone.length !== 11) return '159****9998'
  return `${phone.slice(0, 3)}****${phone.slice(7)}`
}

function ok<T>(data: T): ApiResult<T> {
  return { code: 0, msg: 'ok', data }
}

function fail<T>(code: number, msg: string): ApiResult<T> {
  return { code, msg, data: null as unknown as T }
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => {
    setTimeout(resolve, ms)
  })
}

/**
 * 本地开发 Mock 请求处理器
 * 严格遵循 docs/dev/03-用户端接口契约草案.md 返回同构 Result<T>
 */
export async function handleMockRequest<T, D = Record<string, unknown>>(
  method: HttpMethod,
  url: string,
  data?: D,
): Promise<ApiResult<T>> {
  await sleep(220)

  if (method === 'POST' && url === '/api/app/auth/sms/send') {
    const body = (data ?? {}) as unknown as SendSmsRequest
    const phone = (body.phone ?? '').trim()
    if (!/^1\d{10}$/.test(phone)) {
      return fail(40000, '请输入正确的 11 位手机号')
    }
    const now = Date.now()
    const existing = smsStore.get(phone)
    if (existing && now - existing.lastSentAt < 60_000) {
      const waitSec = Math.ceil((60_000 - (now - existing.lastSentAt)) / 1000)
      return fail(40000, `发送过于频繁，请 ${waitSec} 秒后再试`)
    }
    const randomCode = String(Math.floor(100000 + Math.random() * 900000))
    smsStore.set(phone, {
      code: randomCode,
      expiresAt: now + 300_000,
      lastSentAt: now,
      attempts: 0,
    })
    const res: SendSmsResponse = {
      expireSeconds: 300,
      cooldownSeconds: 60,
      mockCode: randomCode,
    }
    return ok(res as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/auth/login/sms') {
    const body = (data ?? {}) as unknown as SmsLoginRequest
    const phone = (body.phone ?? '').trim()
    const code = (body.code ?? '').trim()
    if (!body.agreedTerms) {
      return fail(40000, '请先阅读并勾选同意用户协议与隐私政策')
    }
    if (!/^1\d{10}$/.test(phone)) {
      return fail(40000, '请输入正确的 11 位手机号')
    }
    const record = smsStore.get(phone)
    if (!record) {
      return fail(40000, '请先获取短信验证码')
    }
    if (Date.now() > record.expiresAt) {
      smsStore.delete(phone)
      return fail(40000, '验证码已过期，请重新获取')
    }
    if (record.attempts >= 5) {
      return fail(40000, '验证码错误次数过多，请重新获取')
    }
    if (record.code !== code) {
      record.attempts += 1
      return fail(40000, '验证码不正确，请核对后重试')
    }

    smsStore.delete(phone)
    mockProfile = {
      ...mockProfile,
      phoneMasked: maskPhone(phone),
    }
    const res: LoginResponse = {
      token: `mock-jwt-${phone}-${Date.now()}`,
      expiresIn: 86400,
      isNewUser: false,
      user: mockProfile,
    }
    return ok(res as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/auth/logout') {
    return ok(null as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/auth/register') {
    const body = (data ?? {}) as unknown as RegisterRequest
    mockProfile = { ...mockProfile, phoneMasked: maskPhone(body.phone), hasPassword: true }
    const res: LoginResponse = {
      token: `mock-jwt-${body.phone}-${Date.now()}`,
      expiresIn: 86400,
      isNewUser: true,
      user: mockProfile,
    }
    return ok(res as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/auth/login/password') {
    const body = (data ?? {}) as unknown as PasswordLoginRequest
    mockProfile = { ...mockProfile, phoneMasked: maskPhone(body.phone), hasPassword: true }
    const res: LoginResponse = {
      token: `mock-jwt-${body.phone}-${Date.now()}`,
      expiresIn: 86400,
      isNewUser: false,
      user: mockProfile,
    }
    return ok(res as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/auth/password/reset/verify') {
    const body = (data ?? {}) as unknown as VerifyResetPasswordRequest
    return ok({ resetTicket: `mock-reset-${body.phone}`, expiresIn: 300 } as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/auth/password/reset') {
    const body = (data ?? {}) as unknown as ResetPasswordRequest
    if (body.newPassword) {
      mockProfile = { ...mockProfile, hasPassword: true }
    }
    return ok(null as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/auth/login/wechat') {
    const body = (data ?? {}) as unknown as WechatLoginRequest
    const res: WechatLoginResponse = mockProfile.wxBound
      ? {
          needBindPhone: false,
          loginData: {
            token: `mock-jwt-wx-${Date.now()}`,
            expiresIn: 86400,
            isNewUser: false,
            user: mockProfile,
          },
        }
      : {
          needBindPhone: true,
          bindTicket: `mock-bind-${body.code}`,
        }
    return ok(res as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/auth/login/wechat/bind') {
    const body = (data ?? {}) as unknown as WechatBindLoginRequest
    mockProfile = { ...mockProfile, phoneMasked: maskPhone(body.phone), wxBound: true }
    const res: LoginResponse = {
      token: `mock-jwt-${body.phone}-${Date.now()}`,
      expiresIn: 86400,
      isNewUser: false,
      user: mockProfile,
    }
    return ok(res as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/auth/agreements') {
    const agreements: AgreementInfoVO[] = [
      {
        type: 'TERMS',
        version: 'v1.0',
        title: '服务条款',
        summary: '本服务提供的健康问答、症状与病历分析仅供健康科普与就医参考，不替代执业医师线下面诊、临床诊断或处方。',
      },
      {
        type: 'PRIVACY',
        version: 'v1.0',
        title: '隐私政策',
        summary: '个人健康档案、检查资料与问诊记录严格按本人账户隔离存储，未经您的明确授权不会向第三方共享。',
      },
      {
        type: 'CHILDREN_PRIVACY',
        version: 'v1.0',
        title: '儿童个人信息保护政策',
        summary: '若涉及未满十四周岁未成年人的健康信息录入，须由监护人阅读并同意本保护政策后在监护下使用。',
      },
    ]
    return ok(agreements as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/user/me') {
    syncMockLibraryTags()
    return ok({ ...mockProfile } as unknown as T)
  }

  if (method === 'PUT' && url === '/api/app/user/me') {
    const body = (data ?? {}) as unknown as UpdateUserProfileRequest
    mockProfile = {
      ...mockProfile,
      ...(body.nickname !== undefined ? { nickname: body.nickname.trim() } : {}),
      ...(body.avatarUrl !== undefined ? { avatarUrl: body.avatarUrl } : {}),
    }
    return ok({ ...mockProfile } as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/user/avatar') {
    const body = (data ?? {}) as unknown as { filePath?: string }
    const filePath = (body.filePath ?? '').trim()
    if (!filePath) {
      return fail(40000, '请选择需要上传的头像图片')
    }
    mockProfile = {
      ...mockProfile,
      avatarUrl: filePath,
    }
    return ok({ ...mockProfile } as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/user/password/sms/send') {
    const randomCode = String(Math.floor(100000 + Math.random() * 900000))
    const res: SendSmsResponse = {
      expireSeconds: 300,
      cooldownSeconds: 60,
      mockCode: randomCode,
    }
    return ok(res as unknown as T)
  }

  if (method === 'PUT' && url === '/api/app/user/password') {
    const body = (data ?? {}) as unknown as UpdatePasswordRequest
    if (body.newPassword) {
      mockProfile = { ...mockProfile, hasPassword: true }
    }
    return ok(null as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/user/wechat/bind') {
    const body = (data ?? {}) as unknown as WechatBindRequest
    if (body.code) {
      mockProfile = { ...mockProfile, wxBound: true }
    }
    return ok({ ...mockProfile } as unknown as T)
  }

  if (method === 'DELETE' && url === '/api/app/user/wechat/bind') {
    mockProfile = { ...mockProfile, wxBound: false }
    return ok({ ...mockProfile } as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/consult/voice/transcribe') {
    return ok({
      text: '最近空腹血糖偏高，请问二甲双胍需要调整剂量吗？',
      durationSec: 3,
      provider: 'mock',
      degraded: true,
    } as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/consult/home') {
    const firstUnread = mockHealthWarnings.find((w) => w.readStatus === 'UNREAD')
    const homeData: ConsultHomeVO = {
      warningText: firstUnread ? `健康预警：${firstUnread.title}（${firstUnread.triggerValue}）` : '',
      dailyTip: {
        id: 1,
        title: '合理用药小贴士：避免同类退热镇痛药叠加使用',
        content: '服用复方感冒药或解热镇痛药前请仔细核对成分表，避免重复摄入相同成分增加胃肠或肝肾负担。',
        source: '科普资料库（健康参考）',
      },
      quickPrompts: [
        '出现咽喉不适时居家护理需要注意什么？',
        '如何看懂血常规检查单里的常见指标？',
        '日常测量家庭血压有哪些规范步骤？',
      ],
      aiReadAuthorized: mockArchive.basicInfo.aiReadAuthorized,
    }
    return ok(homeData as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/consult/files/upload') {
    const body = (data ?? {}) as unknown as { filePath?: string; originalName?: string }
    const filePath = (body.filePath ?? '').trim()
    if (!filePath) {
      return fail(40000, '请选择需要上传的附件')
    }
    const rawName = (body.originalName ?? '').trim() || filePath.split(/[\\/]/).pop() || `consult_${Date.now()}.jpg`
    const ext = rawName.split('.').pop()?.toLowerCase() ?? 'jpg'
    const normalizedExt: 'pdf' | 'jpg' | 'png' =
      ext === 'pdf' ? 'pdf' : ext === 'png' ? 'png' : 'jpg'
    const fileId = mockConsultSeq++
    const uploaded: HealthFileVO = {
      fileId,
      fileName: rawName,
      fileType: normalizedExt,
      mimeType:
        normalizedExt === 'pdf'
          ? 'application/pdf'
          : normalizedExt === 'png'
            ? 'image/png'
            : 'image/jpeg',
      fileSize: 204800,
      previewUrl: `/api/app/library/files/${fileId}/download`,
    }
    mockConsultFiles.set(fileId, { file: uploaded, bound: false })
    return ok(uploaded as unknown as T)
  }

  const consultFileDelMatch = url.match(/^\/api\/app\/consult\/files\/(\d+)$/)
  if (method === 'DELETE' && consultFileDelMatch) {
    const fileId = Number(consultFileDelMatch[1])
    const entry = mockConsultFiles.get(fileId)
    if (!entry) return fail(40000, '临时附件不存在或已被清理')
    if (entry.bound) return fail(40000, '已发送的问诊附件不可删除')
    mockConsultFiles.delete(fileId)
    return ok(null as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/consult/ask') {
    const body = (data ?? {}) as unknown as ConsultAskRequest
    const question = (body.question ?? '').trim()
    if (!question) {
      return fail(40000, '请输入您的健康问题')
    }
    const docIds = Array.from(new Set(body.attachedDocIds ?? []))
    const fileIds = Array.from(new Set(body.attachedFileIds ?? []))
    if (docIds.length + fileIds.length > 5) {
      return fail(40000, '单次提问最多关联 5 份资料或附件')
    }

    const attachments: ConsultAttachmentVO[] = []
    const references: ConsultReferenceVO[] = []
    for (const did of docIds) {
      const doc = mockLibraryDocs.find((item) => item.id === did)
      if (!doc) return fail(40000, '所选健康资料不存在')
      attachments.push({ attachType: 'LIBRARY_DOC', docId: did, fileId: null, title: doc.title })
      references.push({ sourceType: 'LIBRARY_DOC', sourceId: did, title: doc.title })
    }
    for (const fid of fileIds) {
      const entry = mockConsultFiles.get(fid)
      if (!entry) return fail(40000, '所选临时附件不存在或已过期')
      entry.bound = true
      attachments.push({ attachType: 'UPLOAD_FILE', docId: null, fileId: fid, title: entry.file.fileName })
      references.push({ sourceType: 'UPLOAD_FILE', sourceId: fid, title: entry.file.fileName })
    }
    const hasMeaningfulArchive =
      (mockArchive.basicInfo.gender && mockArchive.basicInfo.gender !== 'UNKNOWN') ||
      (mockArchive.basicInfo.bloodType && mockArchive.basicInfo.bloodType !== 'UNKNOWN') ||
      mockArchive.basicInfo.heightCm !== null ||
      mockArchive.basicInfo.weightKg !== null ||
      mockArchive.allergies.length > 0 ||
      mockArchive.chronicDiseases.length > 0 ||
      mockArchive.familyHistories.length > 0
    if (mockArchive.basicInfo.aiReadAuthorized && hasMeaningfulArchive) {
      references.push({ sourceType: 'PROFILE', sourceId: null, title: '本人健康档案（已授权参考）' })
    }

    const now = nowFormatted()
    const sessionType: ConsultSessionType = body.sessionType ?? 'GENERAL_QA'
    let session = body.sessionId ? mockConsultSessions.find((s) => s.id === body.sessionId) : undefined
    if (body.sessionId && !session) {
      return fail(40000, '问诊会话不存在')
    }
    if (!session) {
      const sid = mockConsultSeq++
      session = {
        id: sid,
        title: question.length > 22 ? `${question.slice(0, 22)}...` : question,
        sessionType,
        lastMessagePreview: '',
        messageCount: 0,
        lastActiveAt: now,
        createdAt: now,
      }
      mockConsultSessions.unshift(session)
      mockConsultMessages.set(sid, [])
    }

    const userMsgId = mockConsultSeq++
    const aiMsgId = mockConsultSeq++
    const urgent = hasUrgentSymptom(question)
    const existingList = mockConsultMessages.get(session.id) ?? []
    const hasUserHistory = existingList.some((m) => m.role === 'USER')
    const explicitAnalysis = ['综合分析', '帮我分析', '分析一下', '梳理一下', '重新总结'].some((k) =>
      question.includes(k),
    )
    const symptomDetailHit = ['天', '周', '小时', '开始', '持续', '太阳穴', '伴有', '发烧', '头晕'].some((k) =>
      question.includes(k),
    )
    const refNames = references.map((r) => r.title).join('、')

    let replyType: ConsultReplyType = 'TEXT'
    let answerText = ''
    let summaryCard: ConsultSummaryCardVO | null = null
    let urgentNotice = ''

    if (urgent) {
      replyType = 'URGENT'
      urgentNotice = '检测到急危重症风险提示词，请立即前往附近医院急诊或拨打 120 急救！'
      answerText = `您描述的情况可能提示需要尽快线下排查的风险信号。${refNames ? `已结合参考范围（${refNames}）进行提示，` : ''}请避免独自等待或剧烈活动，尽快前往附近医院急诊科或拨打急救电话，由执业医师进行面诊评估。`
    } else if (sessionType === 'RECORD_ANALYSIS') {
      if (docIds.length === 0 && fileIds.length === 0) {
        replyType = 'CLARIFICATION'
        answerText =
          '当前尚未关联需要分析的病历或检查报告。请先点击左下角上传清晰的化验单或从健康资料库选择记录后再发送。'
      } else {
        replyType = 'ANALYSIS'
        answerText = `已围绕您的提问“${question}”对关联资料（${refNames || '已传附件'}）完成初步参考梳理。具体检验指标与影像结论需由接诊医生结合报告原件评估。`
        summaryCard = {
          title: '病历资料参考梳理',
          focusPoints: [
            '复诊时请按时间顺序携带完整化验单与报告原件供医生对比评估',
            '记录异常指标伴随的日常症状及近期用药清单',
          ],
          references,
          nextStepActions: ['NEARBY_HOSPITAL', 'EXP_CONSULT'],
          visitAdvice: '涉及临界值或持续异常项目，建议预约对应专科门诊由接诊医生结合原件评估。',
        }
      }
    } else if (sessionType === 'SYMPTOM_ANALYSIS') {
      if (!explicitAnalysis && !hasUserHistory && !symptomDetailHit && question.length < 24) {
        replyType = 'CLARIFICATION'
        answerText =
          '为了更好地了解您的情况，想进一步确认几个问题：\n1. 从什么时候开始的？持续还是阵发？\n2. 主要是哪个部位不适，程度如何？\n3. 是否伴随发烧、头晕、恶心等其他不适？'
      } else {
        replyType = 'ANALYSIS'
        answerText = `根据您目前提供的信息，为您整理了以下健康参考内容。${refNames ? `本次参考了：${refNames}。` : ''}`
        summaryCard = {
          title: '健康参考分析',
          focusPoints: [
            '记录主要不适的发生时间、部位变化及诱因',
            '注意休息与合理补水，避免自行叠加多种对症药物',
          ],
          references,
          nextStepActions: ['NEARBY_HOSPITAL', 'EXP_CONSULT'],
          visitAdvice: '如症状持续超过 3 天未见好转或反复加重，建议预约相关科室面诊评估。',
        }
      }
    } else if (
      explicitAnalysis ||
      ((docIds.length > 0 || fileIds.length > 0 || references.some((r) => r.sourceType === 'PROFILE')) &&
        ['血压', '血糖', '档案', '体检', '指标', '记录'].some((k) => question.includes(k)))
    ) {
      replyType = 'ANALYSIS'
      answerText = `已结合您提供的健康信息（${refNames || '本次对话'}）为您梳理参考建议。`
      summaryCard = {
        title: '健康参考分析',
        focusPoints: [
          '结合近期记录持续观察身体状态变化趋势',
          '如有明确不适或指标波动，可携记录向执业医师咨询',
        ],
        references,
        nextStepActions: ['EXP_CONSULT'],
        visitAdvice: '',
      }
    } else {
      replyType = 'TEXT'
      answerText = `针对您咨询的“${question}”：一般健康科普问题建议结合自身作息、饮食耐受度与既往体质综合判断；若身体存在持续不适或用药疑问，请咨询专业医师。`
    }

    const list = mockConsultMessages.get(session.id) ?? []
    const userMsg: ConsultMessageVO = {
      id: userMsgId,
      sessionId: session.id,
      role: 'USER',
      content: question,
      replyType: null,
      attachments,
      summaryCard: null,
      urgentNotice: '',
      disclaimer: '',
      status: 'SUCCESS',
      createdAt: now,
    }
    const aiMsg: ConsultMessageVO = {
      id: aiMsgId,
      sessionId: session.id,
      role: 'ASSISTANT',
      content: answerText,
      replyType,
      attachments: [],
      summaryCard,
      urgentNotice,
      disclaimer: MOCK_DISCLAIMER,
      status: 'SUCCESS',
      createdAt: now,
    }
    list.push(userMsg, aiMsg)
    mockConsultMessages.set(session.id, list)
    session.messageCount = list.length
    session.lastMessagePreview = answerText.slice(0, 60)
    session.lastActiveAt = now

    const quickReplies =
      replyType === 'URGENT'
        ? []
        : replyType === 'CLARIFICATION'
          ? ['持续两三天了，阵发加重', '部位比较固定，休息后无明显缓解', '暂时没有发热或恶心等伴随症状']
          : ['日常饮食和作息要注意什么？', '什么情况需要尽快去医院？']

    const reply: ConsultReplyVO = {
      sessionId: session.id,
      userMessageId: userMsgId,
      messageId: aiMsgId,
      sessionTitle: session.title,
      sessionType: session.sessionType,
      replyType,
      answerText,
      summaryCard,
      urgentNotice,
      disclaimer: MOCK_DISCLAIMER,
      degraded: false,
      createdAt: now,
      requestId: body.clientRequestId ?? '',
      quickReplies,
    }
    return ok(reply as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/consult/ask/cancel') {
    const body = (data ?? {}) as unknown as ConsultCancelRequest
    const cancelRes: ConsultCancelVO = {
      requestId: body.clientRequestId ?? '',
      status: 'CANCELLED',
    }
    return ok(cancelRes as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/consult/sessions') {
    const body = (data ?? {}) as { pageNum?: number; pageSize?: number }
    const pageNum = Math.max(1, Number(body.pageNum ?? 1))
    const pageSize = Math.max(1, Number(body.pageSize ?? 20))
    const start = (pageNum - 1) * pageSize
    const page: PageResult<ConsultSessionVO> = {
      list: mockConsultSessions.slice(start, start + pageSize),
      total: mockConsultSessions.length,
      pageNum,
      pageSize,
    }
    return ok(page as unknown as T)
  }

  const consultMsgMatch = url.match(/^\/api\/app\/consult\/sessions\/(\d+)\/messages$/)
  if (method === 'GET' && consultMsgMatch) {
    const sid = Number(consultMsgMatch[1])
    if (!mockConsultSessions.some((s) => s.id === sid)) {
      return fail(40000, '问诊会话不存在')
    }
    return ok([...(mockConsultMessages.get(sid) ?? [])] as unknown as T)
  }

  const consultSessionDelMatch = url.match(/^\/api\/app\/consult\/sessions\/(\d+)$/)
  if (method === 'DELETE' && consultSessionDelMatch) {
    const sid = Number(consultSessionDelMatch[1])
    const idx = mockConsultSessions.findIndex((s) => s.id === sid)
    if (idx < 0) return fail(40000, '问诊会话不存在')
    mockConsultSessions.splice(idx, 1)
    mockConsultMessages.delete(sid)
    return ok(null as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/profile') {
    return ok({
      basicInfo: { ...mockArchive.basicInfo },
      allergies: [...mockArchive.allergies],
      chronicDiseases: [...mockArchive.chronicDiseases],
      familyHistories: [...mockArchive.familyHistories],
    } as unknown as T)
  }

  if (method === 'PUT' && url === '/api/app/profile/basic') {
    const body = (data ?? {}) as unknown as UpdateBasicInfoRequest
    if (body.realName !== undefined) {
      const trimmed = body.realName.trim()
      if (!trimmed) {
        return fail(40000, '姓名不能为空')
      }
      mockArchive.basicInfo.realName = trimmed
    }
    if (body.gender !== undefined) mockArchive.basicInfo.gender = body.gender
    if (body.bloodType !== undefined) mockArchive.basicInfo.bloodType = body.bloodType
    if (body.heightCm !== undefined) mockArchive.basicInfo.heightCm = body.heightCm
    if (body.weightKg !== undefined) mockArchive.basicInfo.weightKg = body.weightKg
    if (body.aiReadAuthorized !== undefined) mockArchive.basicInfo.aiReadAuthorized = body.aiReadAuthorized
    return ok({ ...mockArchive.basicInfo } as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/profile/allergies') {
    const body = (data ?? {}) as unknown as CreateAllergyRequest
    const allergenName = (body.allergenName ?? '').trim()
    if (!allergenName) return fail(40000, '过敏原名称不能为空')
    if (mockArchive.allergies.some((item) => item.allergenName === allergenName)) {
      return fail(40000, '该过敏史标签已存在')
    }
    const created: AllergyItemVO = { id: mockArchiveIdSeq++, allergenName }
    mockArchive.allergies.push(created)
    return ok(created as unknown as T)
  }

  const allergyDelMatch = url.match(/^\/api\/app\/profile\/allergies\/(\d+)$/)
  if (method === 'DELETE' && allergyDelMatch) {
    const id = Number(allergyDelMatch[1])
    const idx = mockArchive.allergies.findIndex((item) => item.id === id)
    if (idx < 0) return fail(40000, '过敏史记录不存在')
    mockArchive.allergies.splice(idx, 1)
    return ok(null as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/profile/chronic') {
    const body = (data ?? {}) as unknown as SaveChronicDiseaseRequest
    const diseaseName = (body.diseaseName ?? '').trim()
    const currentYear = new Date().getFullYear()
    if (!diseaseName) return fail(40000, '慢性病名称不能为空')
    if (!body.diagnosedYear || body.diagnosedYear < 1900 || body.diagnosedYear > currentYear) {
      return fail(40000, `确诊年份须在 1900 至 ${currentYear} 之间`)
    }
    const created: ChronicDiseaseVO = {
      id: mockArchiveIdSeq++,
      diseaseName,
      diagnosedYear: body.diagnosedYear,
      remark: (body.remark ?? '').trim(),
    }
    mockArchive.chronicDiseases.unshift(created)
    return ok(created as unknown as T)
  }

  const chronicMatch = url.match(/^\/api\/app\/profile\/chronic\/(\d+)$/)
  if (chronicMatch) {
    const id = Number(chronicMatch[1])
    const idx = mockArchive.chronicDiseases.findIndex((item) => item.id === id)
    if (idx < 0) return fail(40000, '慢性病史记录不存在')
    if (method === 'PUT') {
      const body = (data ?? {}) as unknown as SaveChronicDiseaseRequest
      const diseaseName = (body.diseaseName ?? '').trim()
      const currentYear = new Date().getFullYear()
      if (!diseaseName) return fail(40000, '慢性病名称不能为空')
      if (!body.diagnosedYear || body.diagnosedYear < 1900 || body.diagnosedYear > currentYear) {
        return fail(40000, `确诊年份须在 1900 至 ${currentYear} 之间`)
      }
      const updated: ChronicDiseaseVO = {
        id,
        diseaseName,
        diagnosedYear: body.diagnosedYear,
        remark: (body.remark ?? '').trim(),
      }
      mockArchive.chronicDiseases[idx] = updated
      return ok(updated as unknown as T)
    }
    if (method === 'DELETE') {
      mockArchive.chronicDiseases.splice(idx, 1)
      return ok(null as unknown as T)
    }
  }

  if (method === 'POST' && url === '/api/app/profile/family') {
    const body = (data ?? {}) as unknown as SaveFamilyHistoryRequest
    const diseaseName = (body.diseaseName ?? '').trim()
    if (!diseaseName) return fail(40000, '家族病史名称不能为空')
    const created: FamilyHistoryVO = {
      id: mockArchiveIdSeq++,
      relation: body.relation ?? 'OTHER',
      diseaseName,
      note: (body.note ?? '').trim(),
    }
    mockArchive.familyHistories.unshift(created)
    return ok(created as unknown as T)
  }

  const familyMatch = url.match(/^\/api\/app\/profile\/family\/(\d+)$/)
  if (familyMatch) {
    const id = Number(familyMatch[1])
    const idx = mockArchive.familyHistories.findIndex((item) => item.id === id)
    if (idx < 0) return fail(40000, '家族病史记录不存在')
    if (method === 'PUT') {
      const body = (data ?? {}) as unknown as SaveFamilyHistoryRequest
      const diseaseName = (body.diseaseName ?? '').trim()
      if (!diseaseName) return fail(40000, '家族病史名称不能为空')
      const updated: FamilyHistoryVO = {
        id,
        relation: body.relation ?? 'OTHER',
        diseaseName,
        note: (body.note ?? '').trim(),
      }
      mockArchive.familyHistories[idx] = updated
      return ok(updated as unknown as T)
    }
    if (method === 'DELETE') {
      mockArchive.familyHistories.splice(idx, 1)
      return ok(null as unknown as T)
    }
  }

  if (method === 'POST' && url === '/api/app/library/files/upload') {
    const body = (data ?? {}) as unknown as { filePath?: string; originalName?: string }
    const filePath = (body.filePath ?? '').trim()
    if (!filePath) {
      return fail(40000, '请选择需要上传的资料文件')
    }
    const rawName = (body.originalName ?? '').trim() || filePath.split(/[\\/]/).pop() || 'document.jpg'
    const lowerName = rawName.toLowerCase()
    let fileType: 'pdf' | 'jpg' | 'png' = 'jpg'
    let mimeType = 'image/jpeg'
    if (lowerName.endsWith('.pdf')) {
      fileType = 'pdf'
      mimeType = 'application/pdf'
    } else if (lowerName.endsWith('.png')) {
      fileType = 'png'
      mimeType = 'image/png'
    } else if (!lowerName.endsWith('.jpg') && !lowerName.endsWith('.jpeg')) {
      // H5/小程序部分临时路径无后缀时默认当作 JPG
      if (filePath.startsWith('http') || filePath.startsWith('wxfile') || filePath.startsWith('blob:')) {
        fileType = 'jpg'
        mimeType = 'image/jpeg'
      } else {
        return fail(40000, '仅支持上传 PDF、JPG、PNG 格式文件')
      }
    }
    const fileId = mockLibrarySeq++
    const fileVO: HealthFileVO = {
      fileId,
      fileName: rawName,
      fileType,
      mimeType,
      fileSize: 256 * 1024,
      previewUrl: filePath,
    }
    mockLibraryFiles.set(fileId, { file: fileVO, docId: null })
    return ok(fileVO as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/library/docs') {
    const params = (data ?? {}) as unknown as QueryHealthDocsParams
    const keyword = (params.keyword ?? '').trim().toLowerCase()
    const docType = params.docType
    const recentMonths = Number(params.recentMonths ?? 0)
    const pageNum = Math.max(1, Number(params.pageNum ?? 1))
    const pageSize = Math.max(1, Math.min(50, Number(params.pageSize ?? 10)))

    let cutoffDate = ''
    if (recentMonths > 0) {
      const now = new Date()
      now.setMonth(now.getMonth() - recentMonths)
      const y = now.getFullYear()
      const m = String(now.getMonth() + 1).padStart(2, '0')
      const d = String(now.getDate()).padStart(2, '0')
      cutoffDate = `${y}-${m}-${d}`
    }

    const filtered = mockLibraryDocs.filter((doc) => {
      if (docType && doc.docType !== docType) return false
      if (cutoffDate && doc.visitDate < cutoffDate) return false
      if (keyword) {
        const hitTitle = doc.title.toLowerCase().includes(keyword)
        const hitRemark = doc.remark.toLowerCase().includes(keyword)
        const hitType = doc.docTypeLabel.toLowerCase().includes(keyword)
        if (!hitTitle && !hitRemark && !hitType) return false
      }
      return true
    })

    const start = (pageNum - 1) * pageSize
    const list: HealthDocVO[] = filtered.slice(start, start + pageSize).map((doc) => ({
      id: doc.id,
      title: doc.title,
      docType: doc.docType,
      docTypeLabel: doc.docTypeLabel,
      visitDate: doc.visitDate,
      remark: doc.remark,
      ocrStatus: doc.ocrStatus,
      createdAt: doc.createdAt,
      files: doc.files,
    }))

    const page: PageResult<HealthDocVO> = {
      list,
      total: filtered.length,
      pageNum,
      pageSize,
    }
    return ok(page as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/library/docs') {
    const body = (data ?? {}) as unknown as CreateHealthDocRequest
    const validType = HEALTH_DOC_TYPE_OPTIONS.some((opt) => opt.value === body.docType)
    if (!validType) {
      return fail(40000, '请选择有效的资料类型')
    }
    if (!body.visitDate || !/^\d{4}-\d{2}-\d{2}$/.test(body.visitDate)) {
      return fail(40000, '请选择有效的就诊日期')
    }
    const todayStr = new Date().toISOString().slice(0, 10)
    if (body.visitDate > todayStr) {
      return fail(40000, '就诊日期不能晚于今天')
    }
    const fileIds = Array.from(new Set(body.fileIds ?? []))
    if (fileIds.length === 0 || fileIds.length > 9) {
      return fail(40000, '请上传 1 至 9 个资料附件')
    }
    const attachedFiles: HealthFileVO[] = []
    for (const fid of fileIds) {
      const record = mockLibraryFiles.get(fid)
      if (!record || record.docId !== null) {
        return fail(40000, '所选附件不存在或已被其他资料绑定')
      }
      attachedFiles.push(record.file)
    }

    const docId = mockLibrarySeq++
    const docTypeLabel = getDocTypeLabel(body.docType)
    const title = (body.title ?? '').trim() || `${docTypeLabel}（${body.visitDate}）`
    const created: HealthDocDetailVO = {
      id: docId,
      title,
      docType: body.docType,
      docTypeLabel,
      visitDate: body.visitDate,
      remark: (body.remark ?? '').trim(),
      ocrStatus: 'NONE',
      createdAt: new Date().toISOString().replace('T', ' ').slice(0, 19),
      files: attachedFiles,
      ocrText: '',
      ocrDisclaimer: '以上文本仅用于个人资料辅助检索，不构成医疗诊断或治疗建议。',
    }
    for (const fid of fileIds) {
      const record = mockLibraryFiles.get(fid)
      if (record) {
        record.docId = docId
      }
    }
    mockLibraryDocs.unshift(created)
    syncMockLibraryTags()
    return ok(created as unknown as T)
  }

  const libraryDocMatch = url.match(/^\/api\/app\/library\/docs\/(\d+)$/)
  if (libraryDocMatch) {
    const docId = Number(libraryDocMatch[1])
    const idx = mockLibraryDocs.findIndex((item) => item.id === docId)
    if (idx < 0) return fail(40000, '健康资料记录不存在')
    if (method === 'GET') {
      return ok({ ...mockLibraryDocs[idx] } as unknown as T)
    }
    if (method === 'DELETE') {
      mockLibraryDocs.splice(idx, 1)
      syncMockLibraryTags()
      return ok(null as unknown as T)
    }
  }

  if (method === 'GET' && url === '/api/app/health/realtime') {
    const metricOrder: HealthMetricType[] = ['BLOOD_PRESSURE', 'HEART_RATE', 'BLOOD_GLUCOSE', 'BLOOD_OXYGEN']
    const metrics: RealtimeMetricVO[] = metricOrder.map((type) => {
      const list = mockHealthRecords
        .filter((r) => r.metricType === type)
        .sort((a, b) => b.measuredAt.localeCompare(a.measuredAt))
      const latest = list[0]
      const prev = list[1]
      if (!latest) {
        return {
          metricType: type,
          metricLabel: getMetricTypeLabel(type),
          unit: getMetricUnit(type),
          hasData: false,
          displayValue: '--',
          valuePrimary: null,
          valueSecondary: null,
          trendLabel: '暂无对比数据',
          trendDirection: 'NONE',
          sourceType: '',
          sourceLabel: '暂无数据',
          measuredAt: '',
          syncedAt: '',
        }
      }
      let trendDirection: 'UP' | 'DOWN' | 'STABLE' = 'STABLE'
      let trendLabel = '首次测量'
      if (prev) {
        const diff = Number((latest.valuePrimary - prev.valuePrimary).toFixed(1))
        if (diff > 0) {
          trendDirection = 'UP'
          trendLabel = `↑ 较上次 +${diff}`
        } else if (diff < 0) {
          trendDirection = 'DOWN'
          trendLabel = `↓ 较上次 ${diff}`
        } else {
          trendDirection = 'STABLE'
          trendLabel = '与上次持平'
        }
      }
      return {
        metricType: type,
        metricLabel: latest.metricLabel,
        unit: latest.unit,
        hasData: true,
        displayValue: latest.displayValue,
        valuePrimary: latest.valuePrimary,
        valueSecondary: latest.valueSecondary,
        trendLabel,
        trendDirection,
        sourceType: latest.sourceType,
        sourceLabel: latest.sourceLabel,
        measuredAt: latest.measuredAt,
        syncedAt: latest.syncedAt,
      }
    })
    const sortedRecent = [...mockHealthRecords].sort((a, b) => b.measuredAt.localeCompare(a.measuredAt))
    const resp: RealtimeHealthVO = {
      lastSyncAt: sortedRecent[0]?.syncedAt ?? '',
      unreadWarningCount: mockHealthWarnings.filter((w) => w.readStatus === 'UNREAD').length,
      metrics,
      recentRecords: sortedRecent.slice(0, 10),
    }
    return ok(resp as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/health/records') {
    const body = (data ?? {}) as unknown as CreateHealthMetricRequest
    if (!body.metricType || body.valuePrimary === undefined || body.valuePrimary === null) {
      return fail(40000, '请完整填写测量指标与数值')
    }
    if (body.metricType === 'BLOOD_PRESSURE') {
      if (body.valueSecondary === undefined || body.valueSecondary === null) {
        return fail(40000, '录入血压时请同时填写收缩压和舒张压')
      }
      if (body.valuePrimary <= body.valueSecondary) {
        return fail(40000, '收缩压必须大于舒张压')
      }
    }
    const now = nowFormatted()
    const measuredAt = (body.measuredAt ?? '').trim() || now
    const secondary = body.metricType === 'BLOOD_PRESSURE' ? (body.valueSecondary ?? null) : null
    const record: HealthMetricRecordVO = {
      id: mockHealthSeq++,
      metricType: body.metricType,
      metricLabel: getMetricTypeLabel(body.metricType),
      displayValue: formatMetricDisplay(body.metricType, body.valuePrimary, secondary),
      valuePrimary: body.valuePrimary,
      valueSecondary: secondary,
      unit: getMetricUnit(body.metricType),
      sourceType: 'MANUAL',
      sourceLabel: '手动录入',
      measuredAt,
      syncedAt: now,
    }
    mockHealthRecords.unshift(record)
    const triggeredWarning = evaluateMockWarning(record)
    const result: CreateHealthMetricResultVO = { record, triggeredWarning }
    return ok(result as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/health/trends') {
    const q = (data ?? {}) as Record<string, unknown>
    const metricType = (String(q.metricType ?? 'BLOOD_PRESSURE') as HealthMetricType) || 'BLOOD_PRESSURE'
    const days = Number(q.days ?? 30) || 30
    return ok(buildMockTrend(metricType, days) as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/health/warnings') {
    const q = (data ?? {}) as Record<string, unknown>
    const pageNum = Math.max(1, Number(q.pageNum ?? 1))
    const pageSize = Math.max(1, Number(q.pageSize ?? 20))
    const readStatus = q.readStatus ? (String(q.readStatus) as WarningReadStatus) : undefined
    const filtered = readStatus
      ? mockHealthWarnings.filter((w) => w.readStatus === readStatus)
      : mockHealthWarnings
    const start = (pageNum - 1) * pageSize
    const page: PageResult<HealthWarningVO> = {
      list: filtered.slice(start, start + pageSize),
      total: filtered.length,
      pageNum,
      pageSize,
    }
    return ok(page as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/health/warnings/read-all') {
    mockHealthWarnings.forEach((w) => {
      w.readStatus = 'READ'
    })
    return ok(null as unknown as T)
  }

  const warningDetailMatch = url.match(/^\/api\/app\/health\/warnings\/(\d+)$/)
  if (method === 'GET' && warningDetailMatch) {
    const id = Number(warningDetailMatch[1])
    const found = mockHealthWarnings.find((w) => w.id === id)
    if (!found) {
      return fail(40400, '健康预警记录不存在')
    }
    found.readStatus = 'READ'
    const trend = buildMockTrend(found.metricType, 30)
    const detail: HealthWarningDetailVO = {
      warning: { ...found },
      ruleVersion: 'v1.0',
      trend,
      analysisLead: `根据您近期的${found.metricLabel}测量数据变化，整理以下健康监测参考要点：`,
      insights: [
        {
          title: `${found.metricLabel}出现波动`,
          description: `最近一次测量结果为 ${found.triggerValue}，建议在静息状态下间隔复测并记录测量前活动情况。`,
          theme: 'blue',
        },
        {
          title: '日常复测与就医参考',
          description: '请保持规律作息与按医嘱管理，如连续多次偏离参考范围或伴随身体不适，请及时前往医院就诊。',
          theme: 'green',
        },
      ],
      disclaimer: MOCK_DISCLAIMER,
    }
    return ok(detail as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/medications') {
    const q = (data ?? {}) as Record<string, unknown>
    const statusFilter = String(q.status ?? 'ALL').toUpperCase()
    return ok(buildMockMedicationList(statusFilter) as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/medications/remind-logs') {
    const q = (data ?? {}) as Record<string, unknown>
    const limit = Math.min(50, Math.max(1, Number(q.limit ?? 20) || 20))
    return ok(mockMedicationRemindLogs.slice(0, limit) as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/medications/reminder/batch') {
    const body = (data ?? {}) as unknown as UpdateMedicationReminderRequest
    const today = formatTodayDate()
    let updatedCount = 0
    for (let i = 0; i < mockMedicationPlans.length; i += 1) {
      const current = mockMedicationPlans[i]
      if (resolveMockPlanStatus(current, today) !== 'ACTIVE') continue
      mockMedicationPlans[i] = normalizeMockPlan({
        ...current,
        remindEnabled: body.remindEnabled ?? current.remindEnabled,
        wxSubscribeStatus: body.wxSubscribeStatus ?? current.wxSubscribeStatus,
        updatedAt: nowFormatted(),
      })
      updatedCount += 1
    }
    const result: BatchReminderUpdateVO = {
      updatedCount,
      plans: mockMedicationPlans.map(normalizeMockPlan).filter((p) => p.status === 'ACTIVE'),
    }
    return ok(result as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/medications') {
    const body = (data ?? {}) as unknown as SaveMedicationPlanRequest
    if (!body.drugName?.trim() || !body.dosage?.trim() || !body.startDate?.trim()) {
      return fail(40000, '请完整填写药物名称、开始日期与单次剂量')
    }
    if (body.endDate && body.endDate < body.startDate) {
      return fail(40000, '结束日期不能早于开始日期')
    }
    const checked = validateAndNormalizeMockSave(body)
    if (checked.error) {
      return fail(40000, checked.error)
    }
    const now = nowFormatted()
    const created = normalizeMockPlan({
      id: mockMedicationSeq++,
      drugName: body.drugName.trim(),
      dosage: body.dosage.trim(),
      startDate: body.startDate.trim(),
      endDate: body.endDate?.trim() || null,
      freqType: checked.freqType,
      freqInterval: checked.freqInterval,
      freqUnit: checked.freqUnit,
      freqLabel: '',
      remindTimes: checked.remindTimes,
      remark: (body.remark ?? '').trim(),
      remindEnabled: body.remindEnabled ?? true,
      wxSubscribeStatus: 'NOT_ASKED',
      wxSubscribeLabel: '',
      status: 'ACTIVE',
      statusLabel: '',
      dueToday: false,
      createdAt: now,
      updatedAt: now,
    })
    mockMedicationPlans.unshift(created)
    return ok(created as unknown as T)
  }

  const medReminderMatch = url.match(/^\/api\/app\/medications\/(\d+)\/reminder$/)
  if (method === 'PUT' && medReminderMatch) {
    const id = Number(medReminderMatch[1])
    const idx = mockMedicationPlans.findIndex((item) => item.id === id)
    if (idx < 0) return fail(40000, '用药记录不存在')
    const body = (data ?? {}) as unknown as UpdateMedicationReminderRequest
    const updated = normalizeMockPlan({
      ...mockMedicationPlans[idx],
      remindEnabled: body.remindEnabled ?? mockMedicationPlans[idx].remindEnabled,
      wxSubscribeStatus: body.wxSubscribeStatus ?? mockMedicationPlans[idx].wxSubscribeStatus,
      updatedAt: nowFormatted(),
    })
    mockMedicationPlans[idx] = updated
    return ok(updated as unknown as T)
  }

  const medDetailMatch = url.match(/^\/api\/app\/medications\/(\d+)$/)
  if (medDetailMatch) {
    const id = Number(medDetailMatch[1])
    const idx = mockMedicationPlans.findIndex((item) => item.id === id)
    if (idx < 0) return fail(40000, '用药记录不存在')
    if (method === 'GET') {
      return ok(normalizeMockPlan(mockMedicationPlans[idx]) as unknown as T)
    }
    if (method === 'PUT') {
      const body = (data ?? {}) as unknown as SaveMedicationPlanRequest
      if (!body.drugName?.trim() || !body.dosage?.trim() || !body.startDate?.trim()) {
        return fail(40000, '请完整填写药物名称、开始日期与单次剂量')
      }
      if (body.endDate && body.endDate < body.startDate) {
        return fail(40000, '结束日期不能早于开始日期')
      }
      const checked = validateAndNormalizeMockSave(body)
      if (checked.error) {
        return fail(40000, checked.error)
      }
      const nextEnd = body.endDate?.trim() || null
      const nextStatus: MedicationPlanStatus =
        body.status === 'STOPPED' ? 'STOPPED' : 'ACTIVE'
      const updated = normalizeMockPlan({
        ...mockMedicationPlans[idx],
        drugName: body.drugName.trim(),
        dosage: body.dosage.trim(),
        startDate: body.startDate.trim(),
        endDate: nextEnd,
        freqType: checked.freqType,
        freqInterval: checked.freqInterval,
        freqUnit: checked.freqUnit,
        remindTimes: checked.remindTimes,
        remark: (body.remark ?? '').trim(),
        remindEnabled: body.remindEnabled ?? mockMedicationPlans[idx].remindEnabled,
        status: nextStatus,
        updatedAt: nowFormatted(),
      })
      mockMedicationPlans[idx] = updated
      return ok(updated as unknown as T)
    }
    if (method === 'DELETE') {
      mockMedicationPlans.splice(idx, 1)
      return ok(null as unknown as T)
    }
  }

  if (method === 'GET' && url === '/api/app/experts/filters') {
    const filterVO: ExpertFilterOptionsVO = {
      cities: ['全国', '北京', '上海', '杭州'],
      departments: ['全部科室', '内科', '外科', '妇产科', '儿科', '皮肤科', '眼科', '口腔科', '中医科'],
      sorts: [
        { code: 'COMPREHENSIVE', label: '综合排序' },
        { code: 'CONSULT_COUNT', label: '问诊量' },
        { code: 'RATING', label: '评分从高到低' },
      ],
    }
    return ok(filterVO as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/experts') {
    const params = (data ?? {}) as unknown as QueryExpertsParams
    const city = (params.city ?? '').trim()
    const dept = (params.department ?? '').trim()
    const sort = (params.sort ?? 'COMPREHENSIVE') as ExpertSortCode
    const kw = (params.keyword ?? '').trim().toLowerCase()
    const pageNum = Math.max(1, Number(params.page ?? 1))
    const pageSize = Math.max(1, Number(params.pageSize ?? 10))

    const filtered = mockExperts
      .filter((item) => {
        if (city && city !== '全国' && item.city !== city) return false
        if (dept && dept !== '全部科室' && dept !== '科室' && item.department !== dept) return false
        if (kw) {
          const text = `${item.name}${item.title}${item.department}${item.hospitalName}${item.specialtyTags.join('')}`.toLowerCase()
          if (!text.includes(kw)) return false
        }
        return true
      })
      .slice()
      .sort((a, b) => {
        if (sort === 'CONSULT_COUNT') return b.consultCount - a.consultCount
        if (sort === 'RATING') return b.rating - a.rating
        return b.rating * 100 + b.consultCount / 100 - (a.rating * 100 + a.consultCount / 100)
      })

    const start = (pageNum - 1) * pageSize
    const page: PageResult<ExpertSummaryVO> = {
      list: filtered.slice(start, start + pageSize),
      total: filtered.length,
      pageNum,
      pageSize,
    }
    return ok(page as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/experts/orders') {
    const params = (data ?? {}) as unknown as { page?: number; pageSize?: number }
    const pageNum = Math.max(1, Number(params.page ?? 1))
    const pageSize = Math.max(1, Number(params.pageSize ?? 20))
    const start = (pageNum - 1) * pageSize
    const page: PageResult<ExpertOrderVO> = {
      list: mockExpertOrders.slice(start, start + pageSize),
      total: mockExpertOrders.length,
      pageNum,
      pageSize,
    }
    return ok(page as unknown as T)
  }

  const expertDetailMatch = url.match(/^\/api\/app\/experts\/(\d+)$/)
  if (expertDetailMatch && method === 'GET') {
    const expertId = Number(expertDetailMatch[1])
    const found = mockExperts.find((item) => item.id === expertId)
    if (!found) return fail(40000, '该专家暂不可用')
    const active = mockExpertOrders.find((o) => o.expertId === expertId && o.status === 'ACTIVE')
    const detail: ExpertDetailVO = {
      ...found,
      userPointsBalance: mockProfile.pointsBalance,
      activeOrderId: active ? active.id : null,
      serviceRules: [
        `当前仅开放线上图文文字咨询，确认发起后将扣减 ${found.textConsultPoints} 积分/次。`,
        '专家回复仅供健康科普与就医分诊参考，不构成临床确诊或电子处方。',
        '对话开启后可随时继续追问或主动结束会话，历史记录支持随时回看。',
      ],
    }
    return ok(detail as unknown as T)
  }

  const createExpertOrderMatch = url.match(/^\/api\/app\/experts\/(\d+)\/orders$/)
  if (createExpertOrderMatch && method === 'POST') {
    const expertId = Number(createExpertOrderMatch[1])
    const body = (data ?? {}) as unknown as CreateExpertOrderRequest
    if (!body.confirmConsume) {
      return fail(40000, '请先确认本次咨询消耗积分与服务规则')
    }
    const found = mockExperts.find((item) => item.id === expertId)
    if (!found) return fail(40000, '该专家暂不可用')
    const existingActive = mockExpertOrders.find((o) => o.expertId === expertId && o.status === 'ACTIVE')
    if (existingActive) {
      return ok({ ...existingActive, userPointsBalance: mockProfile.pointsBalance } as unknown as T)
    }
    if (mockProfile.pointsBalance < found.textConsultPoints) {
      return fail(40000, '当前可用积分不足，开通连续包月订阅每月赠送 300 积分')
    }
    mockProfile = { ...mockProfile, pointsBalance: mockProfile.pointsBalance - found.textConsultPoints }
    const orderId = mockExpertOrderSeq++
    const now = nowFormatted()
    mockPointsLedgers.unshift({
      id: mockPointsLedgerSeq++,
      changeType: 'EXPERT_CONSUME',
      changeTypeLabel: '专家咨询消耗',
      pointsDelta: -found.textConsultPoints,
      balanceAfter: mockProfile.pointsBalance,
      bizType: 'EXPERT_CONSULT',
      bizId: orderId,
      remark: `发起${found.name}医生文字咨询`,
      createdAt: now,
    })
    const created: ExpertOrderVO = {
      id: orderId,
      orderNo: `ECO${Date.now()}`,
      expertId: found.id,
      expertName: found.name,
      expertInitial: found.initial,
      expertAvatarUrl: found.avatarUrl,
      expertTitle: found.title,
      expertDepartment: found.department,
      expertHospitalName: found.hospitalName,
      consultType: 'TEXT',
      pointsCost: found.textConsultPoints,
      ledgerId: orderId + 1000,
      status: 'ACTIVE',
      statusLabel: '进行中',
      startedAt: now,
      endedAt: '',
      userPointsBalance: mockProfile.pointsBalance,
    }
    mockExpertOrders.unshift(created)
    mockExpertMessagesMap.set(orderId, [
      {
        id: mockExpertMessageSeq++,
        orderId,
        senderRole: 'SYSTEM',
        msgType: 'TEXT',
        content: `服务说明：本次线上文字咨询已确认扣除 ${found.textConsultPoints} 积分，专家建议仅供健康参考，不作为临床诊断或处方依据。`,
        sendStatus: 'SENT',
        createdAt: now,
      },
      {
        id: mockExpertMessageSeq++,
        orderId,
        senderRole: 'EXPERT',
        msgType: 'TEXT',
        content: `您好！我是${found.department}的${found.name}医生。请尽量描述您的主要不适症状及持续时间，我将为您提供健康评估参考与就诊建议。`,
        sendStatus: 'SENT',
        createdAt: now,
      },
    ])
    return ok(created as unknown as T)
  }

  const expertOrderDetailMatch = url.match(/^\/api\/app\/experts\/orders\/(\d+)$/)
  if (expertOrderDetailMatch && method === 'GET') {
    const orderId = Number(expertOrderDetailMatch[1])
    const order = mockExpertOrders.find((o) => o.id === orderId)
    if (!order) return fail(40000, '咨询会话不存在')
    const expert = mockExperts.find((e) => e.id === order.expertId) ?? mockExperts[0]
    const detail: ExpertOrderDetailVO = {
      order: { ...order, userPointsBalance: mockProfile.pointsBalance },
      expert,
      messages: mockExpertMessagesMap.get(orderId) ?? [],
      quickQuestions: ['感冒发烧怎么办？', '高血压饮食建议', '糖尿病注意事项', '失眠如何改善？'],
      serviceNotice:
        order.status === 'ACTIVE'
          ? `本次文字咨询已消耗 ${order.pointsCost} 积分，回复仅供健康参考。`
          : '本次咨询已结束，当前处于历史记录回看模式。',
      userPointsBalance: mockProfile.pointsBalance,
    }
    return ok(detail as unknown as T)
  }

  const sendExpertMsgMatch = url.match(/^\/api\/app\/experts\/orders\/(\d+)\/messages$/)
  if (sendExpertMsgMatch && method === 'POST') {
    const orderId = Number(sendExpertMsgMatch[1])
    const order = mockExpertOrders.find((o) => o.id === orderId)
    if (!order) return fail(40000, '咨询会话不存在')
    if (order.status !== 'ACTIVE') return fail(40000, '该咨询会话已结束，无法继续发送消息')
    const body = (data ?? {}) as unknown as SendExpertMessageRequest
    const content = (body.content ?? '').trim()
    if (!content) return fail(40000, '咨询消息内容不能为空')
    const now = nowFormatted()
    const userMessage: ExpertMessageVO = {
      id: mockExpertMessageSeq++,
      orderId,
      senderRole: 'USER',
      msgType: 'TEXT',
      content,
      sendStatus: 'SENT',
      createdAt: now,
    }
    const expertMessage: ExpertMessageVO = {
      id: mockExpertMessageSeq++,
      orderId,
      senderRole: 'EXPERT',
      msgType: 'TEXT',
      content: hasUrgentSymptom(content)
        ? '您描述的症状属于需要高度警惕的急症信号，请立即停止活动并尽快前往附近医院急诊或拨打 120。'
        : `感谢您的描述，建议先留意症状变化并保留近期监测数据，必要时携带记录前往线下医院${order.expertDepartment}进一步面诊评估。以上建议仅供健康参考。`,
      sendStatus: 'SENT',
      createdAt: now,
    }
    const list = mockExpertMessagesMap.get(orderId) ?? []
    list.push(userMessage, expertMessage)
    mockExpertMessagesMap.set(orderId, list)
    const result: SendExpertMessageResultVO = { userMessage, expertMessage }
    return ok(result as unknown as T)
  }

  const endExpertOrderMatch = url.match(/^\/api\/app\/experts\/orders\/(\d+)\/end$/)
  if (endExpertOrderMatch && method === 'POST') {
    const orderId = Number(endExpertOrderMatch[1])
    const order = mockExpertOrders.find((o) => o.id === orderId)
    if (!order) return fail(40000, '咨询会话不存在')
    if (order.status === 'ACTIVE') {
      order.status = 'COMPLETED'
      order.statusLabel = '已结束'
      order.endedAt = nowFormatted()
      const list = mockExpertMessagesMap.get(orderId) ?? []
      list.push({
        id: mockExpertMessageSeq++,
        orderId,
        senderRole: 'SYSTEM',
        msgType: 'TEXT',
        content: '您已结束本次在线文字咨询，对话记录已保存，可随时进入详情查看。',
        sendStatus: 'SENT',
        createdAt: order.endedAt,
      })
      mockExpertMessagesMap.set(orderId, list)
    }
    return ok({ ...order, userPointsBalance: mockProfile.pointsBalance } as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/hospitals') {
    const params = (data ?? {}) as unknown as QueryHospitalsParams
    const hasLocation =
      typeof params.latitude === 'number' &&
      typeof params.longitude === 'number' &&
      !(params.latitude === 0 && params.longitude === 0)
    const city = (params.city ?? '').trim()
    const kw = (params.keyword ?? '').trim().toLowerCase()
    const pageNum = Math.max(1, Number(params.page ?? 1))
    const pageSize = Math.max(1, Number(params.pageSize ?? 10))

    const list: HospitalVO[] = mockHospitals
      .filter((item) => {
        if (city && city !== '全部' && item.city !== city) return false
        if (kw && !`${item.name}${item.address}${item.city}`.toLowerCase().includes(kw)) return false
        return true
      })
      .map((item) => {
        let distanceKm: number | null = null
        let distanceText = '距离暂不可用'
        if (hasLocation) {
          const raw = calcMockHaversineKm(params.latitude!, params.longitude!, item.latitude, item.longitude)
          distanceKm = Math.round(raw * 10) / 10
          distanceText = raw < 1 ? `${Math.max(10, Math.round(raw * 1000))}m` : `${distanceKm}KM`
        }
        return {
          ...item,
          distanceKm,
          distanceText,
          bookingAvailable: false,
          bookingUrl: '',
          bookingNotice: '第三方在线挂号服务暂未接入，请拨打医院官方电话或通过医院官方渠道预约挂号。',
        }
      })
      .sort((a, b) => (hasLocation ? (a.distanceKm ?? 99999) - (b.distanceKm ?? 99999) : a.id - b.id))

    const start = (pageNum - 1) * pageSize
    const result: HospitalListVO = {
      total: list.length,
      pageNum,
      pageSize,
      distanceAvailable: hasLocation,
      locationHint: hasLocation
        ? '已根据当前位置按距离由近及远排序'
        : '未获取有效定位，当前暂不计算距离；您可授权定位或按城市筛选医院',
      availableCities: ['全部', '北京', '上海'],
      list: list.slice(start, start + pageSize),
    }
    return ok(result as unknown as T)
  }

  // ==================== 订阅与 300 积分账本 Mock（Phase 3.1） ====================
  if (method === 'GET' && url === '/api/app/subscription/overview') {
    return ok(buildMockSubscriptionOverview() as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/subscription/orders') {
    const body = (data ?? {}) as unknown as CreateSubscriptionOrderRequest
    if (!body.agreedTerms) {
      return fail(40000, '请先阅读并同意会员服务协议与自动续费协议')
    }
    const reqId = (body.clientRequestId ?? '').trim()
    if (!reqId) {
      return fail(40000, '缺少防重提交请求标识')
    }
    const duplicated = mockSubscriptionOrders.find((item) => mockSubRequestOrderMap.get(reqId) === item.id)
    if (duplicated) {
      const dupResult: SubscriptionOrderResultVO = {
        subscription: duplicated,
        grantedPoints: 300,
        pointsBalance: mockProfile.pointsBalance,
        memberStatus: mockProfile.memberStatus,
        memberExpireAt: duplicated.expireAt,
        idempotentHit: true,
      }
      return ok(dupResult as unknown as T)
    }

    const now = new Date()
    const currentLatest = mockSubscriptionOrders.find((item) => item.payStatus === 'PAID')
    const baseTime =
      currentLatest && new Date(currentLatest.expireAt).getTime() > now.getTime()
        ? new Date(currentLatest.expireAt)
        : now
    const expireDate = new Date(baseTime.getTime() + 30 * 24 * 60 * 60 * 1000)
    const startAt = formatDateTime(baseTime)
    const expireAt = formatDateTime(expireDate)
    const paidAt = formatDateTime(now)
    const channel: SubscriptionPayChannel = body.payChannel || 'MOCK_WECHAT'
    const newOrder: UserSubscriptionVO = {
      id: mockSubscriptionSeq++,
      subNo: `SUB${Date.now()}`,
      planId: 1,
      planCode: 'MONTHLY_VIP_300',
      planName: '连续包月会员',
      payAmount: 19.9,
      payChannel: channel,
      payChannelLabel: resolveMockPayChannelLabel(channel),
      payStatus: 'PAID',
      status: 'ACTIVE',
      statusLabel: '生效中',
      startAt,
      expireAt,
      paidAt,
      createdAt: paidAt,
    }
    mockSubscriptionOrders.unshift(newOrder)
    mockSubRequestOrderMap.set(reqId, newOrder.id)

    mockProfile = {
      ...mockProfile,
      memberStatus: 'VIP',
      pointsBalance: mockProfile.pointsBalance + 300,
    }
    mockMemberExpireAt = expireAt
    mockPointsLedgers.unshift({
      id: mockPointsLedgerSeq++,
      changeType: 'SUB_GRANT',
      changeTypeLabel: '订阅赠送',
      pointsDelta: 300,
      balanceAfter: mockProfile.pointsBalance,
      bizType: 'SUBSCRIPTION',
      bizId: newOrder.id,
      remark: '开通连续包月会员赠送 300 积分',
      createdAt: paidAt,
    })

    const createdResult: SubscriptionOrderResultVO = {
      subscription: newOrder,
      grantedPoints: 300,
      pointsBalance: mockProfile.pointsBalance,
      memberStatus: 'VIP',
      memberExpireAt: expireAt,
      idempotentHit: false,
    }
    return ok(createdResult as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/subscription/orders') {
    return ok([...mockSubscriptionOrders] as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/subscription/cancel') {
    const activeOrders = mockSubscriptionOrders.filter((item) => item.status === 'ACTIVE')
    if (activeOrders.length === 0) {
      return fail(40000, '当前没有生效中的连续订阅')
    }
    activeOrders.forEach((item) => {
      item.status = 'CANCELLED'
      item.statusLabel = '已取消自动续费'
    })
    return ok(buildMockSubscriptionOverview() as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/subscription/restore') {
    const latestValid = mockSubscriptionOrders.find(
      (item) => item.payStatus === 'PAID' && new Date(item.expireAt).getTime() > Date.now(),
    )
    if (latestValid) {
      mockProfile = { ...mockProfile, memberStatus: 'VIP' }
      mockMemberExpireAt = latestValid.expireAt
      const res: RestoreSubscriptionResultVO = {
        restored: true,
        message: '已为您核验并恢复有效会员状态，本次操作未产生任何扣费',
        memberStatus: 'VIP',
        memberExpireAt: latestValid.expireAt,
        pointsBalance: mockProfile.pointsBalance,
        activeSubscription: latestValid,
      }
      return ok(res as unknown as T)
    }
    mockProfile = { ...mockProfile, memberStatus: 'FREE' }
    mockMemberExpireAt = null
    const emptyRes: RestoreSubscriptionResultVO = {
      restored: false,
      message: '未查询到未过期的有效付费订阅记录，本次操作未产生任何扣费',
      memberStatus: 'FREE',
      memberExpireAt: null,
      pointsBalance: mockProfile.pointsBalance,
      activeSubscription: null,
    }
    return ok(emptyRes as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/points/summary') {
    const totalGranted = mockPointsLedgers
      .filter((item) => item.pointsDelta > 0)
      .reduce((sum, item) => sum + item.pointsDelta, 0)
    const totalConsumed = mockPointsLedgers
      .filter((item) => item.pointsDelta < 0)
      .reduce((sum, item) => sum + Math.abs(item.pointsDelta), 0)
    const summary: PointsSummaryVO = {
      pointsBalance: mockProfile.pointsBalance,
      totalGranted,
      totalConsumed,
      memberStatus: mockProfile.memberStatus,
      memberExpireAt: mockMemberExpireAt,
      monthlyGrantPoints: 300,
      rulesNotice:
        '开通连续包月订阅每月赠送 300 积分；专家文字咨询每次扣减 10 积分，重复提交不会重复扣分或重复发分。',
    }
    return ok(summary as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/points/ledger') {
    const params = (data ?? {}) as unknown as QueryPointsLedgerParams
    const direction: PointsLedgerDirection = params.direction ?? 'ALL'
    const pageNum = Math.max(1, Number(params.page ?? 1))
    const pageSize = Math.max(1, Number(params.pageSize ?? 20))
    const filtered = mockPointsLedgers.filter((item) => {
      if (direction === 'GRANT') return item.pointsDelta > 0
      if (direction === 'CONSUME') return item.pointsDelta < 0
      return true
    })
    const start = (pageNum - 1) * pageSize
    return ok({
      list: filtered.slice(start, start + pageSize),
      total: filtered.length,
      pageNum,
      pageSize,
    } as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/feedback/files/upload') {
    const body = (data ?? {}) as unknown as { filePath?: string; originalName?: string }
    const filePath = (body.filePath ?? '').trim()
    if (!filePath) {
      return fail(40000, '请选择需要上传的图片')
    }
    const rawName = (body.originalName ?? '').trim() || filePath.split(/[\\/]/).pop() || 'feedback.jpg'
    const lowerName = rawName.toLowerCase()
    let fileExt = 'jpg'
    let mimeType = 'image/jpeg'
    if (lowerName.endsWith('.png')) {
      fileExt = 'png'
      mimeType = 'image/png'
    } else if (lowerName.endsWith('.webp')) {
      fileExt = 'webp'
      mimeType = 'image/webp'
    } else if (!lowerName.endsWith('.jpg') && !lowerName.endsWith('.jpeg')) {
      if (!filePath.startsWith('http') && !filePath.startsWith('wxfile') && !filePath.startsWith('blob:')) {
        return fail(40000, '仅支持上传真实的 JPG、PNG 或 WEBP 图片')
      }
    }
    const uploaded: FeedbackFileVO = {
      fileId: mockFeedbackFileSeq++,
      originalName: rawName,
      fileExt,
      mimeType,
      fileSize: 128400,
      createdAt: formatDateTime(new Date()),
    }
    return ok(uploaded as unknown as T)
  }

  if (method === 'POST' && url === '/api/app/feedback') {
    const body = (data ?? {}) as unknown as { content?: string; contact?: string; imageFileIds?: number[] }
    const content = (body.content ?? '').trim()
    if (!content) {
      return fail(40000, '请填写您的反馈意见')
    }
    const imageFileIds = Array.from(new Set(body.imageFileIds ?? [])).slice(0, 4)
    const created: UserFeedbackVO = {
      id: mockFeedbackSeq++,
      content,
      contact: (body.contact ?? '').trim(),
      status: 'PENDING',
      statusLabel: '待处理',
      adminReply: null,
      imageFileIds,
      handledAt: null,
      createdAt: formatDateTime(new Date()),
    }
    mockFeedbackList.unshift(created)
    return ok(created as unknown as T)
  }

  if (method === 'GET' && url === '/api/app/feedback') {
    const body = (data ?? {}) as { pageNum?: number; pageSize?: number }
    const pageNum = Math.max(1, Number(body.pageNum ?? 1))
    const pageSize = Math.max(1, Number(body.pageSize ?? 10))
    const start = (pageNum - 1) * pageSize
    return ok({
      list: mockFeedbackList.slice(start, start + pageSize),
      total: mockFeedbackList.length,
      pageNum,
      pageSize,
    } as unknown as T)
  }

  return fail(40400, `Mock 接口未定义：${method} ${url}`)
}
