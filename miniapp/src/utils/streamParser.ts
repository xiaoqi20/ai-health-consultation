import type {
  ConsultReplyType,
  ConsultSessionType,
  ConsultStreamDoneEvent,
  ConsultStreamErrorEvent,
  ConsultStreamEvent,
  ConsultStreamMetaEvent,
  ConsultStreamStage,
  ConsultStreamStageEvent,
} from '../types/consult'

const STAGE_LABEL_FALLBACK: Record<ConsultStreamStage, string> = {
  understanding: '正在理解您的问题…',
  reading_docs: '正在读取您提供的资料…',
  retrieving: '正在查阅相关健康资料…',
  generating: '正在整理回答…',
}

const DEFAULT_DISCLAIMER =
  '以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。'

const ALLOWED_STAGES = new Set<ConsultStreamStage>([
  'understanding',
  'reading_docs',
  'retrieving',
  'generating',
])

const ALLOWED_REPLY_TYPES = new Set<ConsultReplyType>([
  'TEXT',
  'CLARIFICATION',
  'ANALYSIS',
  'URGENT',
])

const ALLOWED_SESSION_TYPES = new Set<ConsultSessionType>([
  'GENERAL_QA',
  'SYMPTOM_ANALYSIS',
  'RECORD_ANALYSIS',
])

const DEFAULT_MAX_BUFFER_CHARS = 128 * 1024

/** 原始 SSE 事件帧 */
export interface RawSseFrame {
  /** 事件名（未显式指定时默认为 message） */
  event: string
  /** 帧内所有 data 行按换行拼接后的原始文本 */
  data: string
}

/** SSE 缓冲区超限异常 */
export class SseBufferOverflowError extends Error {
  readonly limitChars: number

  constructor(limitChars: number) {
    super(`流式事件缓冲区超过上限（${limitChars} 字符）`)
    this.name = 'SseBufferOverflowError'
    this.limitChars = limitChars
  }
}

/** 跨块 UTF-8 字节流解码器接口 */
export interface Utf8StreamDecoder {
  /** 增量解码字节块，未闭合的多字节字符暂存到下一次输入 */
  decode: (input: ArrayBuffer | Uint8Array) => string
  /** 刷新流尾残留字节，未闭合序列安全替换为替换字符 */
  flush: () => string
}

/**
 * 创建跨块 UTF-8 流式解码器（遵循 RFC 3629，不依赖平台 TextDecoder）
 * 正确处理 1~4 字节中文与 Emoji 跨块拆分及流首 BOM
 */
export function createUtf8StreamDecoder(): Utf8StreamDecoder {
  let codePoint = 0
  let bytesNeeded = 0
  let bytesSeen = 0
  let lowerBoundary = 0x80
  let upperBoundary = 0xbf
  let bomState: 0 | 1 | 2 | 3 = 0

  function resetDecoderState(): void {
    codePoint = 0
    bytesNeeded = 0
    bytesSeen = 0
    lowerBoundary = 0x80
    upperBoundary = 0xbf
  }

  function decodeByte(byte: number, out: string[]): void {
    if (bytesNeeded === 0) {
      if (byte <= 0x7f) {
        out.push(String.fromCharCode(byte))
        return
      }
      if (byte >= 0xc2 && byte <= 0xdf) {
        bytesNeeded = 1
        codePoint = byte & 0x1f
        return
      }
      if (byte >= 0xe0 && byte <= 0xef) {
        if (byte === 0xe0) lowerBoundary = 0xa0
        if (byte === 0xed) upperBoundary = 0x9f
        bytesNeeded = 2
        codePoint = byte & 0x0f
        return
      }
      if (byte >= 0xf0 && byte <= 0xf4) {
        if (byte === 0xf0) lowerBoundary = 0x90
        if (byte === 0xf4) upperBoundary = 0x8f
        bytesNeeded = 3
        codePoint = byte & 0x07
        return
      }
      out.push('\uFFFD')
      return
    }

    if (byte < lowerBoundary || byte > upperBoundary) {
      resetDecoderState()
      out.push('\uFFFD')
      decodeByte(byte, out)
      return
    }

    lowerBoundary = 0x80
    upperBoundary = 0xbf
    codePoint = (codePoint << 6) | (byte & 0x3f)
    bytesSeen += 1

    if (bytesSeen === bytesNeeded) {
      const resolved = codePoint
      resetDecoderState()
      out.push(String.fromCodePoint(resolved))
    }
  }

  function processByte(byte: number, out: string[]): void {
    if (bomState === 0) {
      if (byte === 0xef) {
        bomState = 1
        return
      }
      bomState = 3
    } else if (bomState === 1) {
      if (byte === 0xbb) {
        bomState = 2
        return
      }
      bomState = 3
      decodeByte(0xef, out)
    } else if (bomState === 2) {
      bomState = 3
      if (byte === 0xbf) {
        return
      }
      decodeByte(0xef, out)
      decodeByte(0xbb, out)
    }
    decodeByte(byte, out)
  }

  return {
    decode(input: ArrayBuffer | Uint8Array): string {
      const bytes = input instanceof Uint8Array ? input : new Uint8Array(input)
      if (bytes.byteLength === 0) return ''
      const out: string[] = []
      for (let i = 0; i < bytes.length; i += 1) {
        processByte(bytes[i], out)
      }
      return out.join('')
    },
    flush(): string {
      const out: string[] = []
      if (bomState === 1) {
        bomState = 3
        decodeByte(0xef, out)
      } else if (bomState === 2) {
        bomState = 3
        decodeByte(0xef, out)
        decodeByte(0xbb, out)
      }
      if (bytesNeeded > 0) {
        resetDecoderState()
        out.push('\uFFFD')
      }
      return out.join('')
    },
  }
}

/** SSE 分帧解析器配置 */
export interface SseFrameParserOptions {
  /** 单帧及未换行行缓冲最大字符数，默认 128 KiB */
  maxBufferChars?: number
  /** 收到完整事件帧（以空行结束）时的回调 */
  onFrame: (frame: RawSseFrame) => void
  /** 收到 SSE 注释行（如 `: ping`）时的可选回调 */
  onComment?: (comment: string) => void
}

/** SSE 流式分帧解析器接口 */
export interface SseFrameParser {
  /** 输入一段增量文本并实时分发已闭合的事件帧 */
  feed: (chunk: string) => void
  /** 结束流解析并返回是否存在未以空行结束的截断残帧 */
  finish: () => { hasIncompleteTail: boolean }
}

/**
 * 创建增量 SSE 帧解析器
 * 兼容 \r\n、\r、\n 及跨块换行拆分，支持多行 data 拼接、注释过滤与缓冲上限保护
 */
export function createSseFrameParser(options: SseFrameParserOptions): SseFrameParser {
  const maxBufferChars = options.maxBufferChars ?? DEFAULT_MAX_BUFFER_CHARS

  let lineBuffer = ''
  let pendingCarriageReturn = false
  let currentEvent = ''
  let hasEventField = false
  let dataLines: string[] = []
  let frameChars = 0

  function checkBufferLimit(): void {
    if (frameChars + lineBuffer.length > maxBufferChars) {
      throw new SseBufferOverflowError(maxBufferChars)
    }
  }

  function processLine(line: string): void {
    if (line === '') {
      if (hasEventField || dataLines.length > 0) {
        const frame: RawSseFrame = {
          event: currentEvent || 'message',
          data: dataLines.join('\n'),
        }
        currentEvent = ''
        hasEventField = false
        dataLines = []
        frameChars = 0
        options.onFrame(frame)
      } else {
        frameChars = 0
      }
      return
    }

    if (line.startsWith(':')) {
      options.onComment?.(line.slice(1).trimStart())
      return
    }

    frameChars += line.length
    checkBufferLimit()

    const colonIdx = line.indexOf(':')
    const field = colonIdx === -1 ? line : line.slice(0, colonIdx)
    let value = colonIdx === -1 ? '' : line.slice(colonIdx + 1)
    if (value.startsWith(' ')) {
      value = value.slice(1)
    }

    if (field === 'event') {
      currentEvent = value.trim()
      hasEventField = true
    } else if (field === 'data') {
      dataLines.push(value)
    }
  }

  return {
    feed(chunk: string): void {
      if (!chunk) return
      let startIdx = 0
      if (pendingCarriageReturn) {
        pendingCarriageReturn = false
        if (chunk.charCodeAt(0) === 10) {
          startIdx = 1
        }
      }

      let segmentStart = startIdx
      for (let i = startIdx; i < chunk.length; i += 1) {
        const code = chunk.charCodeAt(i)
        if (code === 13 || code === 10) {
          lineBuffer += chunk.slice(segmentStart, i)
          checkBufferLimit()
          const completedLine = lineBuffer
          lineBuffer = ''
          processLine(completedLine)

          if (code === 13) {
            if (i + 1 < chunk.length && chunk.charCodeAt(i + 1) === 10) {
              i += 1
            } else if (i + 1 === chunk.length) {
              pendingCarriageReturn = true
            }
          }
          segmentStart = i + 1
        }
      }

      if (segmentStart < chunk.length) {
        lineBuffer += chunk.slice(segmentStart)
        checkBufferLimit()
      }
    },
    finish(): { hasIncompleteTail: boolean } {
      pendingCarriageReturn = false
      const hasIncompleteTail =
        lineBuffer.length > 0 || hasEventField || dataLines.length > 0
      lineBuffer = ''
      currentEvent = ''
      hasEventField = false
      dataLines = []
      frameChars = 0
      return { hasIncompleteTail }
    },
  }
}

function asRecord(value: unknown): Record<string, unknown> | null {
  if (!value || typeof value !== 'object' || Array.isArray(value)) {
    return null
  }
  return value as Record<string, unknown>
}

function normalizeSessionType(raw: unknown): ConsultSessionType {
  if (typeof raw === 'string' && ALLOWED_SESSION_TYPES.has(raw as ConsultSessionType)) {
    return raw as ConsultSessionType
  }
  return 'GENERAL_QA'
}

/**
 * 将原始 SSE 帧解析为问诊业务事件；非白名单事件静默返回 null，JSON 或必需字段非法时抛出异常
 */
export function parseConsultStreamFrame(frame: RawSseFrame): ConsultStreamEvent | null {
  const eventName = frame.event.trim()
  if (
    eventName !== 'meta' &&
    eventName !== 'stage' &&
    eventName !== 'delta' &&
    eventName !== 'done' &&
    eventName !== 'error'
  ) {
    return null
  }

  let parsed: unknown
  try {
    parsed = JSON.parse(frame.data)
  } catch {
    throw new Error(`流式事件「${eventName}」载荷 JSON 解析失败`)
  }

  const obj = asRecord(parsed)
  if (!obj) {
    throw new Error(`流式事件「${eventName}」载荷必须为对象`)
  }

  switch (eventName) {
    case 'meta': {
      if (
        typeof obj.requestId !== 'string' ||
        !obj.requestId ||
        typeof obj.sessionId !== 'number' ||
        typeof obj.userMessageId !== 'number'
      ) {
        throw new Error('流式 meta 事件缺少必要标识字段')
      }
      const data: ConsultStreamMetaEvent = {
        requestId: obj.requestId,
        sessionId: obj.sessionId,
        userMessageId: obj.userMessageId,
        sessionTitle: typeof obj.sessionTitle === 'string' ? obj.sessionTitle : '',
        sessionType: normalizeSessionType(obj.sessionType),
      }
      return { event: 'meta', data }
    }

    case 'stage': {
      if (typeof obj.stage !== 'string' || !ALLOWED_STAGES.has(obj.stage as ConsultStreamStage)) {
        return null
      }
      const stage = obj.stage as ConsultStreamStage
      const label =
        typeof obj.label === 'string' && obj.label.trim()
          ? obj.label
          : STAGE_LABEL_FALLBACK[stage]
      const data: ConsultStreamStageEvent = { stage, label }
      return { event: 'stage', data }
    }

    case 'delta': {
      const content = typeof obj.content === 'string' ? obj.content : ''
      if (!content) {
        return null
      }
      return { event: 'delta', data: { content } }
    }

    case 'done': {
      if (
        typeof obj.sessionId !== 'number' ||
        typeof obj.messageId !== 'number' ||
        typeof obj.answerText !== 'string' ||
        typeof obj.replyType !== 'string' ||
        !ALLOWED_REPLY_TYPES.has(obj.replyType as ConsultReplyType)
      ) {
        throw new Error('流式 done 事件缺少必要结果字段')
      }
      const replyType = obj.replyType as ConsultReplyType
      const summaryCard =
        replyType === 'ANALYSIS' && obj.summaryCard && typeof obj.summaryCard === 'object'
          ? (obj.summaryCard as ConsultStreamDoneEvent['summaryCard'])
          : null
      const urgentNotice =
        replyType === 'URGENT' && typeof obj.urgentNotice === 'string'
          ? obj.urgentNotice
          : ''
      const quickReplies: string[] = []
      if (replyType !== 'URGENT' && Array.isArray(obj.quickReplies)) {
        for (const item of obj.quickReplies) {
          if (typeof item !== 'string') continue
          const cleaned = item.trim().replace(/\s+/g, ' ')
          if (!cleaned || cleaned.length > 40 || quickReplies.includes(cleaned)) continue
          quickReplies.push(cleaned)
          if (quickReplies.length >= 3) break
        }
      }
      const data: ConsultStreamDoneEvent = {
        requestId: typeof obj.requestId === 'string' ? obj.requestId : '',
        sessionId: obj.sessionId,
        userMessageId: typeof obj.userMessageId === 'number' ? obj.userMessageId : 0,
        messageId: obj.messageId,
        sessionTitle: typeof obj.sessionTitle === 'string' ? obj.sessionTitle : '',
        sessionType: normalizeSessionType(obj.sessionType),
        replyType,
        answerText: obj.answerText,
        summaryCard,
        urgentNotice,
        disclaimer:
          typeof obj.disclaimer === 'string' && obj.disclaimer
            ? obj.disclaimer
            : DEFAULT_DISCLAIMER,
        degraded: Boolean(obj.degraded),
        createdAt: typeof obj.createdAt === 'string' ? obj.createdAt : '',
        quickReplies,
      }
      return { event: 'done', data }
    }

    case 'error': {
      const data: ConsultStreamErrorEvent = {
        requestId: typeof obj.requestId === 'string' ? obj.requestId : '',
        code: typeof obj.code === 'string' && obj.code ? obj.code : 'AI_UPSTREAM_ERROR',
        message:
          typeof obj.message === 'string' && obj.message
            ? obj.message
            : '回答生成中断，请稍后重试',
        retryable: typeof obj.retryable === 'boolean' ? obj.retryable : true,
      }
      return { event: 'error', data }
    }
  }
}

/** 受限安全 Markdown 行内节点 */
export interface SafeMarkdownInline {
  type: 'text' | 'bold' | 'code'
  text: string
}

/** 受限安全 Markdown 块级节点 */
export type SafeMarkdownBlock =
  | { type: 'heading'; level: 1 | 2 | 3; inlines: SafeMarkdownInline[] }
  | { type: 'ul-item'; inlines: SafeMarkdownInline[] }
  | { type: 'ol-item'; marker: string; inlines: SafeMarkdownInline[] }
  | { type: 'paragraph'; inlines: SafeMarkdownInline[] }

/**
 * 剥离 Markdown 图片与超链接的目标 URL，仅保留纯文本说明，防止触发未授权外部资源加载或跳转
 */
function stripUnsafeMarkdownTargets(raw: string): string {
  const withoutImages = raw.replace(/!\[([^\]\n]*)\]\([^)\n]*\)/g, '$1')
  return withoutImages.replace(/\[([^\]\n]+)\]\([^)\n]*\)/g, '$1')
}

function pushInlineSpan(
  list: SafeMarkdownInline[],
  type: SafeMarkdownInline['type'],
  text: string,
): void {
  if (!text) return
  const prev = list[list.length - 1]
  if (type === 'text' && prev && prev.type === 'text') {
    prev.text += text
    return
  }
  list.push({ type, text })
}

/**
 * 解析受限行内格式（仅支持行内代码与加粗，原始 HTML 标签保留为纯文本）
 */
function parseSafeInlines(raw: string): SafeMarkdownInline[] {
  const cleaned = stripUnsafeMarkdownTargets(raw)
  const spans: SafeMarkdownInline[] = []
  let idx = 0

  while (idx < cleaned.length) {
    if (cleaned[idx] === '`') {
      const end = cleaned.indexOf('`', idx + 1)
      if (end > idx + 1) {
        pushInlineSpan(spans, 'code', cleaned.slice(idx + 1, end))
        idx = end + 1
        continue
      }
    }

    if (cleaned.startsWith('**', idx)) {
      const end = cleaned.indexOf('**', idx + 2)
      if (end > idx + 2) {
        pushInlineSpan(spans, 'bold', cleaned.slice(idx + 2, end))
        idx = end + 2
        continue
      }
    }

    const nextCode = cleaned.indexOf('`', idx + 1)
    const nextBold = cleaned.indexOf('**', idx + 1)
    let nextSpecial = cleaned.length
    if (nextCode !== -1 && nextCode < nextSpecial) nextSpecial = nextCode
    if (nextBold !== -1 && nextBold < nextSpecial) nextSpecial = nextBold

    pushInlineSpan(spans, 'text', cleaned.slice(idx, nextSpecial))
    idx = nextSpecial
  }

  return spans
}

/**
 * 解析受限安全 Markdown 子集
 * 仅支持 1~3 级标题、无序/有序列表、段落、加粗与行内代码；不解析原始 HTML，不渲染外部图片或超链接
 */
export function parseSafeMarkdown(text: string): SafeMarkdownBlock[] {
  if (!text) return []
  const normalized = text.replace(/\r\n?/g, '\n')
  const lines = normalized.split('\n')
  const blocks: SafeMarkdownBlock[] = []
  let paragraphLines: string[] = []

  function flushParagraph(): void {
    if (paragraphLines.length === 0) return
    const joined = paragraphLines.join('\n')
    paragraphLines = []
    if (!joined.trim()) return
    blocks.push({
      type: 'paragraph',
      inlines: parseSafeInlines(joined),
    })
  }

  for (const line of lines) {
    const trimmed = line.trim()
    if (!trimmed) {
      flushParagraph()
      continue
    }

    const headingMatch = trimmed.match(/^(#{1,3})\s+(.+)$/)
    if (headingMatch) {
      flushParagraph()
      blocks.push({
        type: 'heading',
        level: headingMatch[1].length as 1 | 2 | 3,
        inlines: parseSafeInlines(headingMatch[2]),
      })
      continue
    }

    const ulMatch = trimmed.match(/^(?:[-*•])\s+(.+)$/)
    if (ulMatch) {
      flushParagraph()
      blocks.push({
        type: 'ul-item',
        inlines: parseSafeInlines(ulMatch[1]),
      })
      continue
    }

    const olMatch = trimmed.match(/^(\d+\.)\s+(.+)$/)
    if (olMatch) {
      flushParagraph()
      blocks.push({
        type: 'ol-item',
        marker: olMatch[1],
        inlines: parseSafeInlines(olMatch[2]),
      })
      continue
    }

    paragraphLines.push(line)
  }

  flushParagraph()
  return blocks
}
