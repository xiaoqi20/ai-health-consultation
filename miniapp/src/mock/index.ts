import type { AgreementInfoVO, LoginResponse, SendSmsRequest, SendSmsResponse, SmsLoginRequest } from '@/types/auth'
import type { ApiResult, HttpMethod, PageResult } from '@/types/common'
import type {
  ConsultAskRequest,
  ConsultAttachmentVO,
  ConsultHomeVO,
  ConsultMessageVO,
  ConsultReferenceVO,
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
    aiReadAuthorized: true,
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
    if (mockArchive.basicInfo.aiReadAuthorized) {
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
    const refNames = references.map((r) => r.title).join('、')
    const answerText = urgent
      ? `您描述的情况可能提示需要尽快线下评估的症状。${refNames ? `已结合参考范围（${refNames}）进行梳理，` : ''}建议立即停止剧烈活动并尽快前往附近医院急诊或拨打急救电话，由执业医师进行面诊检查。`
      : `已收到您的健康咨询“${question}”。${refNames ? `本次参考了：${refNames}。` : '本次未关联个人资料，以下仅基于您的文字描述提供通用健康科普参考。'}建议持续观察身体变化并记录症状持续时间、体温或血压波动，如有持续加重请及时前往医院就诊。`

    const summaryCard: ConsultSummaryCardVO = {
      title: sessionType === 'RECORD_ANALYSIS' ? '病历资料参考梳理' : '健康参考分析',
      focusPoints: urgent
        ? [
            '出现胸痛、呼吸困难等急症信号时，请勿等待观察，立即线下就医',
            '就医时尽量携带近期就诊记录与正在服用的药物清单',
            '切勿自行加服强效镇痛或处方药物，以免掩盖病情',
          ]
        : [
            '记录主要不适的发生时间、诱因及伴随症状变化',
            '注意休息与清淡饮水，避免自行叠加多种药物',
            '若症状持续超过 3 天或明显加重，请及时线下就医',
          ],
      references,
      nextStepActions: ['NEARBY_HOSPITAL', 'EXP_CONSULT'],
      urgentNotice: urgent
        ? '检测到急危重症风险提示词，请立即前往附近急诊或联系专业急救人员！'
        : '若出现持续高热、胸痛、呼吸困难或意识异常，请立即线下急诊就医。',
    }

    const list = mockConsultMessages.get(session.id) ?? []
    const userMsg: ConsultMessageVO = {
      id: userMsgId,
      sessionId: session.id,
      role: 'USER',
      content: question,
      attachments,
      summaryCard: null,
      disclaimer: '',
      status: 'SUCCESS',
      createdAt: now,
    }
    const aiMsg: ConsultMessageVO = {
      id: aiMsgId,
      sessionId: session.id,
      role: 'ASSISTANT',
      content: answerText,
      attachments: [],
      summaryCard,
      disclaimer: MOCK_DISCLAIMER,
      status: 'SUCCESS',
      createdAt: now,
    }
    list.push(userMsg, aiMsg)
    mockConsultMessages.set(session.id, list)
    session.messageCount = list.length
    session.lastMessagePreview = answerText.slice(0, 60)
    session.lastActiveAt = now

    const reply: ConsultReplyVO = {
      sessionId: session.id,
      userMessageId: userMsgId,
      messageId: aiMsgId,
      sessionTitle: session.title,
      sessionType: session.sessionType,
      answerText,
      summaryCard,
      disclaimer: MOCK_DISCLAIMER,
      degraded: false,
      createdAt: now,
    }
    return ok(reply as unknown as T)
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

  return fail(40400, `Mock 接口未定义：${method} ${url}`)
}
