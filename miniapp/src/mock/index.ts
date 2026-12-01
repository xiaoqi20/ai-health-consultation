import type { AgreementInfoVO, LoginResponse, SendSmsRequest, SendSmsResponse, SmsLoginRequest } from '@/types/auth'
import type { ApiResult, HttpMethod, PageResult } from '@/types/common'
import type { ConsultHomeVO } from '@/types/consult'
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

  return fail(40400, `Mock 接口未定义：${method} ${url}`)
}
