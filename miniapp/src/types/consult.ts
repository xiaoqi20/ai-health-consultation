import type { HealthDocVO, HealthFileVO } from '@/types/library'

/** 问诊会话模式编码（对应后端 consult_session.session_type） */
export type ConsultSessionType = 'GENERAL_QA' | 'SYMPTOM_ANALYSIS' | 'RECORD_ANALYSIS'

/** 单次 AI 回复展示类型 */
export type ConsultReplyType = 'TEXT' | 'CLARIFICATION' | 'ANALYSIS' | 'URGENT'

/** 引用资料来源类型 */
export type ConsultSourceType = 'PROFILE' | 'LIBRARY_DOC' | 'UPLOAD_FILE' | 'KNOWLEDGE'

/** 进一步就医动作编码 */
export type ConsultNextAction = 'EXP_CONSULT' | 'NEARBY_HOSPITAL'

/** 每日药物小常识卡片 */
export interface DailyTipVO {
  id: number
  title: string
  content: string
  source: string
}

/** 问一问首页初始化数据 */
export interface ConsultHomeVO {
  warningText: string
  dailyTip: DailyTipVO
  quickPrompts: string[]
  aiReadAuthorized: boolean
}

/** AI 回答参考来源追溯项 */
export interface ConsultReferenceVO {
  sourceType: ConsultSourceType
  sourceId: number | null
  title: string
}

/** 结构化健康参考分析卡片 */
export interface ConsultSummaryCardVO {
  title: string
  focusPoints: string[]
  references: ConsultReferenceVO[]
  nextStepActions: ConsultNextAction[]
  /** 常规按需就医建议（非紧急红色警告） */
  visitAdvice?: string
  /** 历史兼容急诊警示字段 */
  urgentNotice?: string
}

/** 提问所关联的资料或上传附件快照 */
export interface ConsultAttachmentVO {
  attachType: 'LIBRARY_DOC' | 'UPLOAD_FILE'
  docId: number | null
  fileId: number | null
  title: string
}

/** 发起 AI 提问入参（对应后端 ConsultAskDTO） */
export interface ConsultAskRequest {
  sessionId?: number | null
  sessionType?: ConsultSessionType
  question: string
  attachedDocIds?: number[]
  attachedFileIds?: number[]
}

/** AI 同步回答返回视图（对应后端 ConsultReplyVO） */
export interface ConsultReplyVO {
  sessionId: number
  userMessageId: number
  messageId: number
  sessionTitle: string
  sessionType: ConsultSessionType
  /** 单次回复展示类型 */
  replyType: ConsultReplyType
  answerText: string
  /** 结构化健康参考卡片（仅 ANALYSIS 场景填充） */
  summaryCard: ConsultSummaryCardVO | null
  /** 独立紧急风险提示文案（仅 URGENT 场景填充） */
  urgentNotice: string
  disclaimer: string
  degraded: boolean
  createdAt: string
}

/** 会话消息状态 */
export type ConsultMessageStatus = 'PENDING' | 'SUCCESS' | 'FAILED' | 'TIMEOUT'

/** 历史消息列表项（对应后端 ConsultMessageVO） */
export interface ConsultMessageVO {
  id: number
  sessionId: number
  role: 'USER' | 'ASSISTANT'
  content: string
  /** 单次回复展示类型（USER 消息为 null） */
  replyType: ConsultReplyType | null
  attachments: ConsultAttachmentVO[]
  summaryCard: ConsultSummaryCardVO | null
  /** 独立紧急风险提示文案（仅 URGENT 场景填充） */
  urgentNotice: string
  disclaimer: string
  status: ConsultMessageStatus
  createdAt: string
}

/** 历史问诊会话摘要（对应后端 ConsultSessionVO） */
export interface ConsultSessionVO {
  id: number
  title: string
  sessionType: ConsultSessionType
  lastMessagePreview: string
  messageCount: number
  lastActiveAt: string
  createdAt: string
}

/** 前端待发送附件列表项（覆盖本地上传与健康资料库关联） */
export interface PendingConsultAttachment {
  localId: number
  kind: 'UPLOAD_FILE' | 'LIBRARY_DOC'
  title: string
  filePath?: string
  fileSize?: number
  status: 'uploading' | 'done' | 'error'
  errorMsg: string
  uploadedFile?: HealthFileVO
  libraryDoc?: HealthDocVO
}

/** 常见症状快捷标签（原型 State 14） */
export const COMMON_SYMPTOM_TAGS: string[] = ['头疼', '发烧', '咳嗽', '腹痛']

const SESSION_TYPE_LABEL_MAP: Record<ConsultSessionType, string> = {
  GENERAL_QA: '健康问答',
  SYMPTOM_ANALYSIS: '症状分析',
  RECORD_ANALYSIS: '病历分析',
}

const SOURCE_TYPE_LABEL_MAP: Record<ConsultSourceType, string> = {
  PROFILE: '健康档案',
  LIBRARY_DOC: '健康资料库',
  UPLOAD_FILE: '本次上传附件',
  KNOWLEDGE: '健康科普参考',
}

/** 获取问诊模式中文标签 */
export function getSessionTypeLabel(type: ConsultSessionType | string): string {
  return SESSION_TYPE_LABEL_MAP[type as ConsultSessionType] || '健康问答'
}

/** 获取引用来源中文标签 */
export function getSourceTypeLabel(type: ConsultSourceType | string): string {
  return SOURCE_TYPE_LABEL_MAP[type as ConsultSourceType] || '健康参考'
}

/** 整段语音转写返回视图（对应后端 VoiceTranscribeVO） */
export interface VoiceTranscribeResultVO {
  text: string
  durationSec: number
  provider: string
  degraded: boolean
}

/** 流式语音 WebSocket 下行事件 */
export type VoiceStreamEvent =
  | { type: 'ready'; provider?: string; degraded?: boolean }
  | { type: 'partial'; segmentId?: number; text?: string }
  | { type: 'final'; segmentId?: number; text?: string }
  | { type: 'done'; text?: string; provider?: string; degraded?: boolean }
  | { type: 'error'; code?: string; message?: string; fallback?: string }
