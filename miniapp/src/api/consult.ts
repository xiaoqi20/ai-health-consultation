import type { PageResult } from '@/types/common'
import type {
  ConsultAskRequest,
  ConsultCancelRequest,
  ConsultCancelVO,
  ConsultHomeVO,
  ConsultMessageVO,
  ConsultReplyVO,
  ConsultSessionVO,
  VoiceTranscribeResultVO,
} from '@/types/consult'
import type { HealthFileVO } from '@/types/library'
import { request, uploadFile } from '@/utils/http'
import {
  type ConsultStreamCallbacks,
  type ConsultStreamHandle,
  generateClientRequestId,
  isConsultStreamSupported,
  openConsultStream,
} from '@/utils/stream'

export { generateClientRequestId, isConsultStreamSupported }
export type { ConsultStreamCallbacks, ConsultStreamHandle }

/** 获取问一问首页推荐提问、预警摘要、每日药物小常识与档案授权态 */
export function getConsultHome(): Promise<ConsultHomeVO> {
  return request<ConsultHomeVO>({
    url: '/api/app/consult/home',
    method: 'GET',
    hideErrorToast: true,
  })
}

/** 上传问一问临时附件（PDF / JPG / PNG，最大 10MB） */
export function uploadConsultFile(filePath: string, originalName?: string): Promise<HealthFileVO> {
  return uploadFile<HealthFileVO>({
    url: '/api/app/consult/files/upload',
    filePath,
    name: 'file',
    formData: originalName ? { originalName } : undefined,
    hideErrorToast: true,
  })
}

/** 删除未发送的问一问临时附件 */
export function deleteConsultTempFile(fileId: number): Promise<void> {
  return request<void>({
    url: `/api/app/consult/files/${fileId}`,
    method: 'DELETE',
    hideErrorToast: true,
  })
}

/** 发起 AI 健康提问或症状/病历分析（同步返回） */
export function askConsult(payload: ConsultAskRequest): Promise<ConsultReplyVO> {
  return request<ConsultReplyVO, ConsultAskRequest>({
    url: '/api/app/consult/ask',
    method: 'POST',
    data: payload,
    hideErrorToast: true,
    timeout: 180000,
  })
}

/** 发起 AI 健康提问（SSE 流式返回，兼容 H5 与微信小程序） */
export function askConsultStream(
  payload: ConsultAskRequest,
  callbacks: ConsultStreamCallbacks,
): ConsultStreamHandle {
  const safePayload: ConsultAskRequest = {
    ...payload,
    clientRequestId: payload.clientRequestId || generateClientRequestId(),
  }
  return openConsultStream({
    url: '/api/app/consult/ask/stream',
    payload: safePayload,
    callbacks,
  })
}

/** 停止本人正在生成的 AI 回答 */
export function cancelConsultAsk(clientRequestId: string): Promise<ConsultCancelVO> {
  return request<ConsultCancelVO, ConsultCancelRequest>({
    url: '/api/app/consult/ask/cancel',
    method: 'POST',
    data: { clientRequestId },
    hideErrorToast: true,
  })
}

/** 分页获取历史问诊会话列表 */
export function getConsultSessions(
  pageNum = 1,
  pageSize = 20,
): Promise<PageResult<ConsultSessionVO>> {
  return request<PageResult<ConsultSessionVO>, { pageNum: number; pageSize: number }>({
    url: '/api/app/consult/sessions',
    method: 'GET',
    data: { pageNum, pageSize },
    hideErrorToast: true,
  })
}

/** 获取指定会话的历史消息明细 */
export function getConsultMessages(sessionId: number): Promise<ConsultMessageVO[]> {
  return request<ConsultMessageVO[]>({
    url: `/api/app/consult/sessions/${sessionId}/messages`,
    method: 'GET',
    hideErrorToast: true,
  })
}

/** 删除指定问诊会话 */
export function deleteConsultSession(sessionId: number): Promise<void> {
  return request<void>({
    url: `/api/app/consult/sessions/${sessionId}`,
    method: 'DELETE',
    showLoading: true,
  })
}

/** AI 问诊语音整段转写兜底接口 */
export function transcribeConsultVoice(
  filePath: string,
  durationSec?: number,
): Promise<VoiceTranscribeResultVO> {
  return uploadFile<VoiceTranscribeResultVO>({
    url: '/api/app/consult/voice/transcribe',
    filePath,
    name: 'file',
    formData: durationSec !== undefined ? { durationSec: String(durationSec) } : undefined,
    hideErrorToast: true,
  })
}
