import type { AgreementInfoVO, LoginResponse, SendSmsRequest, SendSmsResponse, SmsLoginRequest } from '@/types/auth'
import type { ApiResult, HttpMethod } from '@/types/common'
import type { ConsultHomeVO } from '@/types/consult'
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
import type { UpdateUserProfileRequest, UserProfileVO } from '@/types/user'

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
    { docType: 'OUTPATIENT', label: '门诊病历', count: 3 },
    { docType: 'INPATIENT', label: '住院病历', count: 1 },
    { docType: 'LAB_TEST', label: '化验单', count: 1 },
    { docType: 'EXAM_REPORT', label: '检查报告', count: 3 },
    { docType: 'CHECKUP_REPORT', label: '体检报告', count: 1 },
  ],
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
    const homeData: ConsultHomeVO = {
      warningText: '您的血压指标近期有波动，建议及时进行复查并...',
      dailyTip: {
        id: 1,
        title: '阿司匹林服用小贴士：正确服用方法及注意事项',
        content: '阿司匹林是一种常见的解热镇痛药，但它的使用方法和注意事项却常常被人们忽视。',
        source: '科普资料库（健康参考）',
      },
      quickPrompts: ['请分析我最近7天的健康数据', '嗓子疼，需要注意什么？'],
    }
    return ok(homeData as unknown as T)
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

  return fail(40400, `Mock 接口未定义：${method} ${url}`)
}
