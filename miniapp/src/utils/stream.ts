import { handleMockRequest } from '@/mock/index'
import type { ApiResult } from '@/types/common'
import type {
  ConsultAskRequest,
  ConsultReplyVO,
  ConsultStreamDoneEvent,
  ConsultStreamEvent,
  ConsultStreamMetaEvent,
} from '@/types/consult'
import { CONSULT_STAGE_LABEL_MAP } from '@/types/consult'
import {
  API_BASE_URL,
  ApiError,
  buildAuthHeaders,
  ENABLE_CONSULT_STREAM,
  handleUnauthorized,
  USE_MOCK,
} from '@/utils/http'
import {
  createSseFrameParser,
  createUtf8StreamDecoder,
  parseConsultStreamFrame,
} from '@/utils/streamParser'

/** 流式传输结束状态说明 */
export interface ConsultStreamTransportEnd {
  /** 是否已收到明确业务终态（done 或 error） */
  receivedTerminal: boolean
  /** 是否由客户端主动中止 */
  aborted: boolean
  /** 非正常终止原因说明 */
  reason?: string
}

/** 流式问诊事件回调集合 */
export interface ConsultStreamCallbacks {
  /** 收到合法 SSE 业务事件时触发 */
  onEvent: (event: ConsultStreamEvent) => void
  /** 建流前或非 SSE 响应的 HTTP/业务拒绝错误 */
  onHttpError: (error: ApiError) => void
  /** 底层连接结束或意外断流时触发 */
  onTransportEnd: (info: ConsultStreamTransportEnd) => void
}

/** 发起流式问诊传输的参数 */
export interface ConsultStreamRequestOptions {
  /** 相对接口路径 */
  url: string
  /** 请求载荷 */
  payload: ConsultAskRequest
  /** 回调集合 */
  callbacks: ConsultStreamCallbacks
}

/** 流式传输控制句柄 */
export interface ConsultStreamHandle {
  /** 主动中止当前本地连接与后续事件派发 */
  abort: () => void
}

const STREAM_TIMEOUT_MS = 195_000
const MAX_JSON_ERROR_CHARS = 128 * 1024

let wxChunkedUnsupported = false

/** 生成符合后端规范的唯一提问请求标识（长度 26，仅含字母数字下划线） */
export function generateClientRequestId(): string {
  const randomSuffix = Math.random().toString(36).slice(2, 10).padEnd(8, '0')
  return `req_${Date.now()}_${randomSuffix}`
}

/**
 * 发送前检测当前运行环境与配置是否支持流式问答
 * 返回 false 时应在发起请求前直接走同步问答路径
 */
export function isConsultStreamSupported(): boolean {
  if (!ENABLE_CONSULT_STREAM) {
    return false
  }
  if (USE_MOCK) {
    return true
  }

  // #ifdef H5
  return (
    typeof fetch === 'function' &&
    typeof ReadableStream !== 'undefined' &&
    typeof TextDecoder !== 'undefined' &&
    typeof AbortController !== 'undefined'
  )
  // #endif

  // #ifdef MP-WEIXIN
  return !wxChunkedUnsupported && typeof uni !== 'undefined' && typeof uni.request === 'function'
  // #endif

  // #ifndef H5 || MP-WEIXIN
  return false
  // #endif
}

function parseJsonApiResult(rawText: string): ApiResult<unknown> | null {
  if (!rawText) return null
  try {
    const parsed: unknown = JSON.parse(rawText)
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return null
    }
    const obj = parsed as Record<string, unknown>
    if (typeof obj.code !== 'number') {
      return null
    }
    return {
      code: obj.code,
      msg: typeof obj.msg === 'string' ? obj.msg : '',
      data: obj.data,
    }
  } catch {
    return null
  }
}

function dispatchApiErrorFromPayload(
  parsed: ApiResult<unknown> | null,
  statusCode: number,
  callbacks: ConsultStreamCallbacks,
): void {
  if (statusCode === 401 || parsed?.code === 40100) {
    handleUnauthorized()
    callbacks.onHttpError(new ApiError(40100, parsed?.msg || '登录状态已失效', 401))
    return
  }
  if (parsed && parsed.code !== 0) {
    callbacks.onHttpError(
      new ApiError(parsed.code, parsed.msg || '操作失败，请稍后重试', statusCode),
    )
    return
  }
  callbacks.onHttpError(new ApiError(50000, `请求失败（HTTP ${statusCode}）`, statusCode))
}

function openMockStream(options: ConsultStreamRequestOptions): ConsultStreamHandle {
  const { payload, callbacks } = options
  const timers: Array<ReturnType<typeof setTimeout>> = []
  let aborted = false
  let settled = false
  let receivedTerminal = false

  const clearTimers = () => {
    while (timers.length > 0) {
      const t = timers.pop()
      if (t !== undefined) clearTimeout(t)
    }
  }

  void handleMockRequest<ConsultReplyVO, ConsultAskRequest>(
    'POST',
    '/api/app/consult/ask',
    payload,
  )
    .then((result) => {
      if (aborted || settled) return
      if (result.code === 40100) {
        settled = true
        handleUnauthorized()
        callbacks.onHttpError(new ApiError(40100, result.msg || '未登录', 401))
        return
      }
      if (result.code !== 0) {
        settled = true
        callbacks.onHttpError(new ApiError(result.code, result.msg || '操作失败，请稍后重试', 200))
        return
      }

      const reply = result.data
      const reqId = payload.clientRequestId || reply.requestId || generateClientRequestId()
      const meta: ConsultStreamMetaEvent = {
        requestId: reqId,
        sessionId: reply.sessionId,
        userMessageId: reply.userMessageId,
        sessionTitle: reply.sessionTitle,
        sessionType: reply.sessionType,
      }
      const doneEvent: ConsultStreamDoneEvent = {
        ...reply,
        requestId: reqId,
      }

      const schedule = (delayMs: number, fn: () => void) => {
        const timer = setTimeout(() => {
          if (aborted || settled) return
          fn()
        }, delayMs)
        timers.push(timer)
      }

      schedule(30, () => {
        callbacks.onEvent({ event: 'meta', data: meta })
      })

      if (reply.replyType === 'URGENT') {
        schedule(80, () => {
          receivedTerminal = true
          settled = true
          callbacks.onEvent({ event: 'done', data: doneEvent })
          callbacks.onTransportEnd({ receivedTerminal: true, aborted: false })
        })
        return
      }

      schedule(60, () => {
        callbacks.onEvent({
          event: 'stage',
          data: {
            stage: 'understanding',
            label: CONSULT_STAGE_LABEL_MAP.understanding,
          },
        })
      })

      schedule(120, () => {
        callbacks.onEvent({
          event: 'stage',
          data: {
            stage: 'generating',
            label: CONSULT_STAGE_LABEL_MAP.generating,
          },
        })
      })

      const answer = reply.answerText || ''
      const chunkSize = 10
      let offset = 0
      let delay = 170
      while (offset < answer.length) {
        const piece = answer.slice(offset, offset + chunkSize)
        offset += chunkSize
        schedule(delay, () => {
          callbacks.onEvent({ event: 'delta', data: { content: piece } })
        })
        delay += 35
      }

      schedule(delay + 40, () => {
        receivedTerminal = true
        settled = true
        callbacks.onEvent({ event: 'done', data: doneEvent })
        callbacks.onTransportEnd({ receivedTerminal: true, aborted: false })
      })
    })
    .catch((err) => {
      if (settled) return
      settled = true
      callbacks.onTransportEnd({
        receivedTerminal,
        aborted,
        reason: err instanceof Error ? err.message : 'mock_error',
      })
    })

  return {
    abort() {
      if (aborted) return
      aborted = true
      clearTimers()
      if (!settled) {
        settled = true
        callbacks.onTransportEnd({ receivedTerminal, aborted: true })
      }
    },
  }
}

// #ifdef H5
function openH5Stream(options: ConsultStreamRequestOptions): ConsultStreamHandle {
  const { url, payload, callbacks } = options
  const controller = new AbortController()
  let aborted = false
  let settled = false
  let receivedTerminal = false
  let streamOpened = false

  const parser = createSseFrameParser({
    onFrame(frame) {
      if (aborted || settled) return
      const event = parseConsultStreamFrame(frame)
      if (!event) return
      if (event.event === 'done' || event.event === 'error') {
        receivedTerminal = true
      }
      callbacks.onEvent(event)
    },
  })

  void fetch(`${API_BASE_URL}${url}`, {
    method: 'POST',
    headers: buildAuthHeaders({
      'Content-Type': 'application/json',
      Accept: 'text/event-stream, application/json',
    }),
    body: JSON.stringify(payload),
    signal: controller.signal,
  })
    .then(async (response) => {
      if (aborted || settled) return

      if (response.status === 401) {
        settled = true
        handleUnauthorized()
        callbacks.onHttpError(new ApiError(40100, '登录状态已失效', 401))
        return
      }

      const contentType = (response.headers.get('content-type') || '').toLowerCase()
      if (!contentType.includes('text/event-stream')) {
        const bodyText = await response.text().catch(() => '')
        if (aborted || settled) return
        settled = true
        dispatchApiErrorFromPayload(parseJsonApiResult(bodyText), response.status, callbacks)
        return
      }

      if (!response.ok) {
        settled = true
        callbacks.onHttpError(
          new ApiError(50000, `请求失败（HTTP ${response.status}）`, response.status),
        )
        return
      }

      streamOpened = true
      if (!response.body || typeof response.body.getReader !== 'function') {
        const fullText = await response.text()
        if (aborted || settled) return
        parser.feed(fullText)
        const { hasIncompleteTail } = parser.finish()
        settled = true
        callbacks.onTransportEnd({
          receivedTerminal,
          aborted: false,
          reason: hasIncompleteTail ? 'incomplete_frame' : undefined,
        })
        return
      }

      const reader = response.body.getReader()
      const decoder = new TextDecoder('utf-8')
      while (true) {
        const { value, done } = await reader.read()
        if (aborted || settled) {
          await reader.cancel().catch(() => {})
          return
        }
        if (done) {
          const tail = decoder.decode()
          if (tail) parser.feed(tail)
          break
        }
        if (value) {
          const text = decoder.decode(value, { stream: true })
          if (text) parser.feed(text)
        }
      }

      const { hasIncompleteTail } = parser.finish()
      if (!settled) {
        settled = true
        callbacks.onTransportEnd({
          receivedTerminal,
          aborted: false,
          reason: hasIncompleteTail ? 'incomplete_frame' : undefined,
        })
      }
    })
    .catch((err) => {
      if (settled) return
      settled = true
      if (aborted || (err instanceof Error && err.name === 'AbortError')) {
        callbacks.onTransportEnd({ receivedTerminal, aborted: true })
        return
      }
      const message = err instanceof Error ? err.message : 'network_error'
      callbacks.onTransportEnd({
        receivedTerminal,
        aborted: false,
        reason: streamOpened ? message : `connect_failed:${message}`,
      })
    })

  return {
    abort() {
      if (aborted) return
      aborted = true
      controller.abort()
      if (!settled) {
        settled = true
        callbacks.onTransportEnd({ receivedTerminal, aborted: true })
      }
    },
  }
}
// #endif

// #ifdef MP-WEIXIN
interface ChunkedHeaderResult {
  header?: Record<string, string>
}

interface ChunkedDataResult {
  data: ArrayBuffer | ArrayBufferView
}

interface ChunkedRequestTask extends UniApp.RequestTask {
  onChunkReceived?: (callback: (result: ChunkedDataResult) => void) => void
  offChunkReceived?: (callback: (result: ChunkedDataResult) => void) => void
}

function getHeaderCaseInsensitive(header: unknown, targetName: string): string {
  if (!header || typeof header !== 'object') return ''
  const record = header as Record<string, unknown>
  const targetLower = targetName.toLowerCase()
  for (const key of Object.keys(record)) {
    if (key.toLowerCase() === targetLower) {
      const value = record[key]
      return typeof value === 'string' ? value : ''
    }
  }
  return ''
}

function decodeWholePayload(raw: unknown): string {
  if (typeof raw === 'string') return raw
  if (raw instanceof ArrayBuffer || ArrayBuffer.isView(raw)) {
    const view =
      raw instanceof ArrayBuffer
        ? new Uint8Array(raw)
        : new Uint8Array(raw.buffer, raw.byteOffset, raw.byteLength)
    const decoder = createUtf8StreamDecoder()
    return decoder.decode(view) + decoder.flush()
  }
  if (raw && typeof raw === 'object') {
    try {
      return JSON.stringify(raw)
    } catch {
      return ''
    }
  }
  return ''
}

function openWxStream(options: ConsultStreamRequestOptions): ConsultStreamHandle {
  const { url, payload, callbacks } = options
  const utf8Decoder = createUtf8StreamDecoder()

  let aborted = false
  let settled = false
  let receivedTerminal = false
  let receivedAnyChunk = false
  let isSseResponse = false
  let isJsonResponse = false
  let probeBuffer = ''
  let jsonBuffer = ''
  let taskRef: ChunkedRequestTask | null = null

  const parser = createSseFrameParser({
    onFrame(frame) {
      if (aborted || settled) return
      const event = parseConsultStreamFrame(frame)
      if (!event) return
      if (event.event === 'done' || event.event === 'error') {
        receivedTerminal = true
      }
      callbacks.onEvent(event)
    },
  })

  const onHeaders = (res: ChunkedHeaderResult) => {
    if (aborted || settled) return
    const ct = getHeaderCaseInsensitive(res?.header, 'content-type').toLowerCase()
    if (ct.includes('text/event-stream')) {
      isSseResponse = true
      if (probeBuffer) {
        const pending = probeBuffer
        probeBuffer = ''
        parser.feed(pending)
      }
    } else if (ct.includes('application/json')) {
      isJsonResponse = true
      if (probeBuffer) {
        jsonBuffer += probeBuffer
        probeBuffer = ''
      }
    }
  }

  const onChunk = (res: ChunkedDataResult) => {
    if (aborted || settled) return
    if (!res || !(res.data instanceof ArrayBuffer || ArrayBuffer.isView(res.data))) {
      return
    }
    receivedAnyChunk = true
    const chunkView =
      res.data instanceof ArrayBuffer
        ? new Uint8Array(res.data)
        : new Uint8Array(res.data.buffer, res.data.byteOffset, res.data.byteLength)
    const text = utf8Decoder.decode(chunkView)
    if (!text) return

    try {
      if (isSseResponse) {
        parser.feed(text)
        return
      }
      if (isJsonResponse) {
        if (jsonBuffer.length + text.length <= MAX_JSON_ERROR_CHARS) {
          jsonBuffer += text
        }
        return
      }

      probeBuffer += text
      const trimmed = probeBuffer.trimStart()
      if (!trimmed) return
      if (trimmed.startsWith('{') || trimmed.startsWith('[')) {
        isJsonResponse = true
        jsonBuffer = probeBuffer.slice(0, MAX_JSON_ERROR_CHARS)
        probeBuffer = ''
      } else {
        isSseResponse = true
        const pending = probeBuffer
        probeBuffer = ''
        parser.feed(pending)
      }
    } catch (err) {
      if (settled) return
      settled = true
      unbindListeners()
      try {
        taskRef?.abort()
      } catch {
        // 忽略中止异常
      }
      callbacks.onTransportEnd({
        receivedTerminal: false,
        aborted: false,
        reason: err instanceof Error ? err.message : 'stream_parse_error',
      })
    }
  }

  const unbindListeners = () => {
    if (!taskRef) return
    try {
      taskRef.offHeadersReceived?.(onHeaders)
      taskRef.offChunkReceived?.(onChunk)
    } catch {
      // 忽略解绑异常
    }
  }

  taskRef = uni.request({
    url: `${API_BASE_URL}${url}`,
    method: 'POST',
    data: payload as unknown as Record<string, unknown>,
    header: buildAuthHeaders({
      'Content-Type': 'application/json',
      Accept: 'text/event-stream, application/json',
    }),
    enableChunked: true,
    responseType: 'arraybuffer',
    timeout: STREAM_TIMEOUT_MS,
    success(res) {
      unbindListeners()
      if (aborted || settled) return

      if (res.statusCode === 401) {
        settled = true
        handleUnauthorized()
        callbacks.onHttpError(new ApiError(40100, '登录状态已失效', 401))
        return
      }

      const ct = getHeaderCaseInsensitive(res.header, 'content-type').toLowerCase()
      const treatAsSse = isSseResponse || ct.includes('text/event-stream')

      if (treatAsSse && res.statusCode >= 200 && res.statusCode < 300) {
        try {
          if (receivedAnyChunk) {
            const flushed = utf8Decoder.flush()
            const rest = `${probeBuffer}${flushed}`
            probeBuffer = ''
            if (rest) {
              parser.feed(rest)
            }
          } else {
            const fullText = decodeWholePayload(res.data)
            if (fullText) {
              parser.feed(fullText)
            }
          }
          const { hasIncompleteTail } = parser.finish()
          settled = true
          callbacks.onTransportEnd({
            receivedTerminal,
            aborted: false,
            reason: hasIncompleteTail ? 'incomplete_frame' : undefined,
          })
        } catch (err) {
          settled = true
          callbacks.onTransportEnd({
            receivedTerminal,
            aborted: false,
            reason: err instanceof Error ? err.message : 'stream_parse_error',
          })
        }
        return
      }

      const rawErrorText = receivedAnyChunk
        ? `${jsonBuffer}${probeBuffer}${utf8Decoder.flush()}`
        : decodeWholePayload(res.data)
      settled = true
      dispatchApiErrorFromPayload(parseJsonApiResult(rawErrorText), res.statusCode, callbacks)
    },
    fail(err) {
      unbindListeners()
      if (settled) return
      settled = true
      if (aborted) {
        callbacks.onTransportEnd({ receivedTerminal, aborted: true })
        return
      }
      callbacks.onTransportEnd({
        receivedTerminal,
        aborted: false,
        reason: err?.errMsg || 'network_error',
      })
    },
  }) as ChunkedRequestTask

  if (typeof taskRef.onChunkReceived !== 'function') {
    wxChunkedUnsupported = true
  } else {
    taskRef.onHeadersReceived?.(onHeaders)
    taskRef.onChunkReceived(onChunk)
  }

  return {
    abort() {
      if (aborted) return
      aborted = true
      unbindListeners()
      try {
        taskRef?.abort()
      } catch {
        // 忽略中止异常
      }
      if (!settled) {
        settled = true
        callbacks.onTransportEnd({ receivedTerminal, aborted: true })
      }
    },
  }
}
// #endif

/** 发起 AI 文本问诊 SSE 流式连接（自动适配 Mock / H5 / 微信小程序） */
export function openConsultStream(options: ConsultStreamRequestOptions): ConsultStreamHandle {
  if (USE_MOCK) {
    return openMockStream(options)
  }

  // #ifdef H5
  return openH5Stream(options)
  // #endif

  // #ifdef MP-WEIXIN
  return openWxStream(options)
  // #endif

  // #ifndef H5 || MP-WEIXIN
  options.callbacks.onHttpError(new ApiError(50000, '当前端暂不支持流式输出'))
  return {
    abort() {
      // 无连接可中止
    },
  }
  // #endif
}
