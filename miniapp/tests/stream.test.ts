import assert from 'node:assert/strict'
import test from 'node:test'
import {
  createSseFrameParser,
  createUtf8StreamDecoder,
  parseConsultStreamFrame,
  parseSafeMarkdown,
  SseBufferOverflowError,
} from '../src/utils/streamParser.ts'
import type { ConsultStreamEvent } from '../src/types/consult.ts'

function collectStreamEvents(raw: string, chunkSizes: number[]): {
  events: ConsultStreamEvent[]
  comments: string[]
  hasIncompleteTail: boolean
} {
  const events: ConsultStreamEvent[] = []
  const comments: string[] = []
  const parser = createSseFrameParser({
    onFrame(frame) {
      const parsed = parseConsultStreamFrame(frame)
      if (parsed) {
        events.push(parsed)
      }
    },
    onComment(comment) {
      comments.push(comment)
    },
  })

  let offset = 0
  let step = 0
  while (offset < raw.length) {
    const size = chunkSizes[step % chunkSizes.length]
    parser.feed(raw.slice(offset, offset + size))
    offset += size
    step += 1
  }
  const { hasIncompleteTail } = parser.finish()
  return { events, comments, hasIncompleteTail }
}

test('6.2.1 协议样例：TEXT 普通回答完整事件序列', () => {
  const payload = [
    'event: meta',
    'data: {"requestId":"req_1734400000000_a1b2c3d4","sessionId":101,"userMessageId":201,"sessionTitle":"感冒期间饮食注意","sessionType":"GENERAL_QA"}',
    '',
    'event: stage',
    'data: {"stage":"understanding","label":"正在理解您的问题…"}',
    '',
    'event: stage',
    'data: {"stage":"retrieving","label":"正在查阅相关健康资料…"}',
    '',
    'event: delta',
    'data: {"content":"感冒期间可以适量吃鸡蛋，"}',
    '',
    'event: delta',
    'data: {"content":"注意清淡烹饪，避免油炸和过量食用。"}',
    '',
    'event: done',
    'data: {"requestId":"req_1734400000000_a1b2c3d4","sessionId":101,"userMessageId":201,"messageId":202,"sessionTitle":"感冒期间饮食注意","sessionType":"GENERAL_QA","replyType":"TEXT","answerText":"感冒期间可以适量吃鸡蛋，注意清淡烹饪，避免油炸和过量食用。","summaryCard":null,"urgentNotice":"","disclaimer":"以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。","degraded":false,"createdAt":"2026-12-16 10:00:00"}',
    '',
    '',
  ].join('\n')

  const { events, hasIncompleteTail } = collectStreamEvents(payload, [17, 23, 7])
  assert.equal(hasIncompleteTail, false)
  assert.deepEqual(
    events.map((e) => e.event),
    ['meta', 'stage', 'stage', 'delta', 'delta', 'done'],
  )

  const deltas = events
    .filter((e): e is Extract<ConsultStreamEvent, { event: 'delta' }> => e.event === 'delta')
    .map((e) => e.data.content)
    .join('')
  const done = events[5]
  assert.equal(done.event, 'done')
  assert.equal(done.data.replyType, 'TEXT')
  assert.equal(done.data.answerText, deltas)
  assert.equal(done.data.summaryCard, null)
  assert.equal(done.data.urgentNotice, '')
  assert.equal(done.data.degraded, false)
})

test('6.2.1 协议样例：CLARIFICATION 继续追问无分析卡', () => {
  const payload = [
    'event: meta',
    'data: {"requestId":"req_1734400001000_e5f6g7h8","sessionId":102,"userMessageId":211,"sessionTitle":"头晕情况补充","sessionType":"SYMPTOM_ANALYSIS"}',
    '',
    'event: stage',
    'data: {"stage":"generating","label":"正在整理回答…"}',
    '',
    'event: delta',
    'data: {"content":"为了更准确地给出健康参考，请补充："}',
    '',
    'event: delta',
    'data: {"content":"头晕持续多久了？是否伴有恶心、视物旋转或血压异常？"}',
    '',
    'event: done',
    'data: {"requestId":"req_1734400001000_e5f6g7h8","sessionId":102,"userMessageId":211,"messageId":212,"sessionTitle":"头晕情况补充","sessionType":"SYMPTOM_ANALYSIS","replyType":"CLARIFICATION","answerText":"为了更准确地给出健康参考，请补充：头晕持续多久了？是否伴有恶心、视物旋转或血压异常？","summaryCard":null,"urgentNotice":"","disclaimer":"以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。","degraded":false,"createdAt":"2026-12-16 10:02:00"}',
    '',
    '',
  ].join('\n')

  const { events } = collectStreamEvents(payload, [31])
  const done = events.find((e) => e.event === 'done')
  assert.ok(done && done.event === 'done')
  assert.equal(done.data.replyType, 'CLARIFICATION')
  assert.equal(done.data.summaryCard, null)
  assert.equal(done.data.urgentNotice, '')
})

test('6.2.1 协议样例：ANALYSIS 有效分析携带结构化卡片与引用', () => {
  const payload = [
    'event: meta',
    'data: {"requestId":"req_1734400002000_i9j0k1l2","sessionId":103,"userMessageId":221,"sessionTitle":"发热两天伴咽痛","sessionType":"SYMPTOM_ANALYSIS"}',
    '',
    'event: stage',
    'data: {"stage":"understanding","label":"正在理解您的问题…"}',
    '',
    'event: stage',
    'data: {"stage":"retrieving","label":"正在查阅相关健康资料…"}',
    '',
    'event: delta',
    'data: {"content":"结合您描述的发热、咽痛和已授权健康档案，"}',
    '',
    'event: delta',
    'data: {"content":"可先关注体温变化与补水休息，避免自行叠加退热药。"}',
    '',
    'event: done',
    'data: {"requestId":"req_1734400002000_i9j0k1l2","sessionId":103,"userMessageId":221,"messageId":222,"sessionTitle":"发热两天伴咽痛","sessionType":"SYMPTOM_ANALYSIS","replyType":"ANALYSIS","answerText":"结合您描述的发热、咽痛和已授权健康档案，可先关注体温变化与补水休息，避免自行叠加退热药。","summaryCard":{"title":"本次症状参考分析","focusPoints":["注意休息与补水","监测体温变化","避免自行叠加退热药"],"references":[{"sourceType":"PROFILE","sourceId":null,"title":"本人健康档案"},{"sourceType":"KNOWLEDGE","sourceId":88,"title":"成人急性上呼吸道感染居家护理科普"}],"nextStepActions":["EXP_CONSULT","NEARBY_HOSPITAL"],"visitAdvice":"若症状持续超过 3 天或明显加重，建议线下就诊。","urgentNotice":""},"urgentNotice":"","disclaimer":"以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。","degraded":false,"createdAt":"2026-12-16 10:04:00"}',
    '',
    '',
  ].join('\n')

  const { events } = collectStreamEvents(payload, [19, 41])
  const done = events.find((e) => e.event === 'done')
  assert.ok(done && done.event === 'done')
  assert.equal(done.data.replyType, 'ANALYSIS')
  assert.ok(done.data.summaryCard)
  assert.equal(done.data.summaryCard.focusPoints.length, 3)
  assert.deepEqual(
    done.data.summaryCard.references.map((r) => r.sourceType),
    ['PROFILE', 'KNOWLEDGE'],
  )
  assert.deepEqual(done.data.summaryCard.nextStepActions, ['EXP_CONSULT', 'NEARBY_HOSPITAL'])
  assert.equal(done.data.summaryCard.visitAdvice, '若症状持续超过 3 天或明显加重，建议线下就诊。')
  assert.equal(done.data.urgentNotice, '')
})

test('6.2.1 协议样例：URGENT 紧急风险短路无 delta 且无分析卡', () => {
  const payload = [
    'event: meta',
    'data: {"requestId":"req_1734400003000_m3n4o5p6","sessionId":104,"userMessageId":231,"sessionTitle":"胸痛伴呼吸困难","sessionType":"GENERAL_QA"}',
    '',
    'event: done',
    'data: {"requestId":"req_1734400003000_m3n4o5p6","sessionId":104,"userMessageId":231,"messageId":232,"sessionTitle":"胸痛伴呼吸困难","sessionType":"GENERAL_QA","replyType":"URGENT","answerText":"您描述的情况可能存在紧急风险，请优先线下就医。","summaryCard":null,"urgentNotice":"若出现胸痛、呼吸困难或意识模糊，请立即拨打 120 或前往急诊。","disclaimer":"以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。","degraded":false,"createdAt":"2026-12-16 10:06:00"}',
    '',
    '',
  ].join('\n')

  const { events } = collectStreamEvents(payload, [13])
  assert.deepEqual(
    events.map((e) => e.event),
    ['meta', 'done'],
  )
  const done = events[1]
  assert.equal(done.event, 'done')
  assert.equal(done.data.replyType, 'URGENT')
  assert.equal(done.data.summaryCard, null)
  assert.equal(
    done.data.urgentNotice,
    '若出现胸痛、呼吸困难或意识模糊，请立即拨打 120 或前往急诊。',
  )
})

test('6.2.1 协议样例：流内 error 与无终态断流区分', () => {
  const errorPayload = [
    'event: meta',
    'data: {"requestId":"req_1734400004000_q7r8s9t0","sessionId":105,"userMessageId":241,"sessionTitle":"用药注意事项","sessionType":"GENERAL_QA"}',
    '',
    'event: stage',
    'data: {"stage":"generating","label":"正在整理回答…"}',
    '',
    'event: delta',
    'data: {"content":"示例正文前半段，"}',
    '',
    'event: error',
    'data: {"requestId":"req_1734400004000_q7r8s9t0","code":"RESULT_INCOMPLETE","message":"回答生成中断，请稍后重试","retryable":true}',
    '',
    '',
  ].join('\n')

  const errResult = collectStreamEvents(errorPayload, [25])
  assert.equal(errResult.hasIncompleteTail, false)
  assert.deepEqual(
    errResult.events.map((e) => e.event),
    ['meta', 'stage', 'delta', 'error'],
  )
  const errEvt = errResult.events[3]
  assert.equal(errEvt.event, 'error')
  assert.equal(errEvt.data.code, 'RESULT_INCOMPLETE')
  assert.equal(errEvt.data.retryable, true)

  const eofPayload = [
    'event: meta',
    'data: {"requestId":"req_1734400005000_u1v2w3x4","sessionId":106,"userMessageId":251,"sessionTitle":"睡眠质量咨询","sessionType":"GENERAL_QA"}',
    '',
    'event: stage',
    'data: {"stage":"generating","label":"正在整理回答…"}',
    '',
    'event: delta',
    'data: {"content":"示例正文前半段，"}',
    '',
    'event: done',
    'data: {"requestId":"req_1734400005000_u1v2w3x4"',
  ].join('\n')

  const eofResult = collectStreamEvents(eofPayload, [15])
  assert.equal(eofResult.hasIncompleteTail, true)
  assert.deepEqual(
    eofResult.events.map((e) => e.event),
    ['meta', 'stage', 'delta'],
  )
})

test('6.2.4 传输解析：UTF-8 中文与 Emoji 逐字节切分无乱码且正确去 BOM', () => {
  const text = '健康建议🏥💊🩺：请多喝温水，按时测量体温🌡️！'
  const encoded = new TextEncoder().encode(text)
  const withBom = new Uint8Array(3 + encoded.length)
  withBom.set([0xef, 0xbb, 0xbf], 0)
  withBom.set(encoded, 3)

  const decoder = createUtf8StreamDecoder()
  let out = ''
  for (let i = 0; i < withBom.length; i += 1) {
    out += decoder.decode(withBom.slice(i, i + 1))
  }
  out += decoder.flush()
  assert.equal(out, text)
  assert.equal(out.includes('\uFFFD'), false)

  // 非完整多字节尾部应安全替换为替换符
  const partialDecoder = createUtf8StreamDecoder()
  const partialOut = partialDecoder.decode(new Uint8Array([0xf0, 0x9f])) + partialDecoder.flush()
  assert.equal(partialOut, '\uFFFD')
})

test('6.2.4 传输解析：混合换行、跨块 CRLF、粘包、注释与多行 data', () => {
  const frames: Array<{ event: string; data: string }> = []
  const comments: string[] = []
  const parser = createSseFrameParser({
    onFrame(frame) {
      frames.push(frame)
    },
    onComment(comment) {
      comments.push(comment)
    },
  })

  const chunks = [
    ': ping\r',
    '\n\r\nevent: delta\r\n',
    'data: {"content":"第一行"}\r',
    '\n\r',
    '\nevent: message\n',
    'data: line1\n',
    'data: line2\r\r',
    'event: custom_ignored\ndata: {"x":1}\n\n',
  ]
  for (const chunk of chunks) {
    parser.feed(chunk)
  }
  const { hasIncompleteTail } = parser.finish()
  assert.equal(hasIncompleteTail, false)
  assert.deepEqual(comments, ['ping'])
  assert.equal(frames.length, 3)
  assert.equal(frames[0].event, 'delta')
  assert.equal(frames[1].data, 'line1\nline2')
  assert.equal(parseConsultStreamFrame(frames[2]), null)
})

test('6.2.4 传输解析：缓冲区超限抛出 SseBufferOverflowError 且规则强制约束卡与红框互斥', () => {
  const parser = createSseFrameParser({
    maxBufferChars: 32,
    onFrame() {},
  })
  assert.throws(() => {
    parser.feed('data: ' + 'a'.repeat(40))
  }, SseBufferOverflowError)

  const sanitized = parseConsultStreamFrame({
    event: 'done',
    data: JSON.stringify({
      requestId: 'req_1734400006000_x1y2z3a4',
      sessionId: 107,
      userMessageId: 261,
      messageId: 262,
      sessionTitle: '普通问答',
      sessionType: 'GENERAL_QA',
      replyType: 'TEXT',
      answerText: '普通文本回答',
      summaryCard: { title: '非法卡片', focusPoints: ['x'], references: [], nextStepActions: [] },
      urgentNotice: '非法顶层警告',
      disclaimer: '',
      degraded: false,
      createdAt: '2026-12-16 10:10:00',
    }),
  })
  assert.ok(sanitized && sanitized.event === 'done')
  assert.equal(sanitized.data.summaryCard, null)
  assert.equal(sanitized.data.urgentNotice, '')
})

test('6.2.4 安全 Markdown：支持受限语法并剥离 HTML、外部图片与链接 URL', () => {
  const md = [
    '## 居家护理建议',
    '- **多喝温水**并观察`体温变化`',
    '1. 避免自行叠加药物',
    '<script>alert(1)</script> <img src=x onerror=1>',
    '参考图片 ![化验单](https://evil.test/x.png) 与 [说明链接](javascript:alert(1))',
  ].join('\n')

  const blocks = parseSafeMarkdown(md)
  assert.equal(blocks[0].type, 'heading')
  assert.equal(blocks[1].type, 'ul-item')
  assert.deepEqual(
    blocks[1].inlines.map((s) => `${s.type}:${s.text}`),
    ['bold:多喝温水', 'text:并观察', 'code:体温变化'],
  )
  assert.equal(blocks[2].type, 'ol-item')
  if (blocks[2].type === 'ol-item') {
    assert.equal(blocks[2].marker, '1.')
  }

  const serialized = JSON.stringify(blocks)
  assert.equal(serialized.includes('https://evil.test'), false)
  assert.equal(serialized.includes('javascript:alert'), false)
  assert.equal(serialized.includes('化验单'), true)
  assert.equal(serialized.includes('说明链接'), true)
  assert.equal(serialized.includes('<script>alert(1)</script>'), true)
})
