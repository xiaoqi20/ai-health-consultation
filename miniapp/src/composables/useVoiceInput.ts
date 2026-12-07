import { computed, ref } from 'vue'
import type { Ref } from 'vue'
import { transcribeConsultVoice } from '@/api/consult'
import { useUserStore } from '@/store/user'
import type { VoiceStreamEvent } from '@/types/consult'
import { getWsBaseUrl, USE_MOCK } from '@/utils/http'
import { encodePcmChunksToWav } from '@/utils/pcmWav'

const VOICE_EXPLAINED_KEY = 'ai_voice_privacy_explained'
const MAX_DURATION_SEC = 60
const MAX_PCM_BUFFER_BYTES = 5 * 1024 * 1024
const FIRST_PARTIAL_TIMEOUT_MS = 3000
const FINISH_MERGE_TIMEOUT_MS = 2000

export interface UseVoiceInputOptions {
  /** 外部输入框绑定文本 */
  questionText: Ref<string>
  /** 请求聚焦原生文字输入框回调（环境不支持或拒权回退时调用） */
  onFocusTextInput: () => void
}

/**
 * AI 问诊流式语音输入与整段降级兜底 Composable
 * - 实时接收 PCM 16kHz 音频帧并通过 uni.connectSocket 上行，边说边出字、支持同句候选实时纠错
 * - 建连失败、3 秒无首候选或流式报错时自动将内存缓冲封装 WAV 切换整段识别兜底，临时文件用后即删
 * - 转写文本仅回填输入框（已有内容时换行追加，不覆盖且绝不自动发送）
 */
export function useVoiceInput(options: UseVoiceInputOptions) {
  const panelVisible = ref<boolean>(false)
  const recording = ref<boolean>(false)
  const transcribing = ref<boolean>(false)
  const elapsedSeconds = ref<number>(0)
  const finalizedText = ref<string>('')
  const partialText = ref<string>('')
  const degradedMode = ref<boolean>(false)
  const statusNotice = ref<string>('')

  const formattedTime = computed(() => {
    const sec = Math.min(MAX_DURATION_SEC, Math.max(0, elapsedSeconds.value))
    const mm = String(Math.floor(sec / 60)).padStart(2, '0')
    const ss = String(sec % 60).padStart(2, '0')
    return `${mm}:${ss}`
  })

  let draftBeforeVoice = ''
  let pcmChunks: ArrayBuffer[] = []
  let pcmTotalBytes = 0
  let socketTask: UniApp.SocketTask | null = null
  let socketOpen = false
  let recorderManager: UniApp.RecorderManager | null = null
  let sessionIdSeq = 0
  let currentSessionSeq = 0
  let hasReceivedFirstResult = false
  let finishingByUser = false
  let fallbackTriggered = false

  let tickTimer: ReturnType<typeof setInterval> | null = null
  let firstPartialTimer: ReturnType<typeof setTimeout> | null = null
  let finishMergeTimer: ReturnType<typeof setTimeout> | null = null
  let mockTimers: ReturnType<typeof setTimeout>[] = []

  function clearAllTimers(): void {
    if (tickTimer) {
      clearInterval(tickTimer)
      tickTimer = null
    }
    if (firstPartialTimer) {
      clearTimeout(firstPartialTimer)
      firstPartialTimer = null
    }
    if (finishMergeTimer) {
      clearTimeout(finishMergeTimer)
      finishMergeTimer = null
    }
    mockTimers.forEach((t) => clearTimeout(t))
    mockTimers = []
  }

  function resetBuffers(): void {
    pcmChunks = []
    pcmTotalBytes = 0
  }

  function closeSocketGracefully(): void {
    const task = socketTask
    socketTask = null
    socketOpen = false
    if (task) {
      try {
        task.close({ code: 1000, reason: 'voice session end' })
      } catch {
        // 忽略关闭异常
      }
    }
  }

  function stopRecorderQuietly(): void {
    recording.value = false
    if (recorderManager) {
      try {
        recorderManager.stop()
      } catch {
        // 忽略录音停止异常
      }
    }
  }

  function mergeVoiceTextToDraft(voiceText: string): void {
    const cleanVoice = voiceText.trim()
    const baseDraft = draftBeforeVoice
    if (!cleanVoice) {
      options.questionText.value = baseDraft
      return
    }
    if (baseDraft.trim().length > 0) {
      options.questionText.value = `${baseDraft.replace(/\s+$/, '')}\n${cleanVoice}`
    } else {
      options.questionText.value = cleanVoice
    }
  }

  function finishSessionAndClosePanel(finalVoiceText: string): void {
    clearAllTimers()
    stopRecorderQuietly()
    closeSocketGracefully()
    mergeVoiceTextToDraft(finalVoiceText)
    transcribing.value = false
    panelVisible.value = false
    finalizedText.value = ''
    partialText.value = ''
    resetBuffers()
    if (degradedMode.value && finalVoiceText.trim()) {
      statusNotice.value = '当前为模拟语音转写结果，可编辑后发送'
    }
  }

  async function ensurePrivacyExplained(): Promise<boolean> {
    if (uni.getStorageSync(VOICE_EXPLAINED_KEY) === '1') {
      return true
    }
    return await new Promise<boolean>((resolve) => {
      uni.showModal({
        title: '麦克风权限说明',
        content: '需要使用您的麦克风录制健康咨询语音，并实时转换为文字填入提问框；语音仅用于本次转写，不会保存在我方服务器',
        confirmText: '同意并继续',
        cancelText: '暂不使用',
        confirmColor: '#165DFF',
        success(res) {
          if (res.confirm) {
            uni.setStorageSync(VOICE_EXPLAINED_KEY, '1')
            resolve(true)
          } else {
            resolve(false)
          }
        },
        fail() {
          resolve(false)
        },
      })
    })
  }

  function guideRecordPermissionDenied(): void {
    uni.showModal({
      title: '未获得麦克风权限',
      content: '开启麦克风权限后可语音输入健康问题，您也可以直接改用文字输入。',
      confirmText: '去开启权限',
      cancelText: '改用文字输入',
      confirmColor: '#165DFF',
      success(res) {
        if (res.confirm) {
          uni.openSetting({})
        } else {
          options.onFocusTextInput()
        }
      },
    })
  }

  async function ensureRecordPermission(): Promise<boolean> {
    // #ifdef MP-WEIXIN
    const setting = await new Promise<UniApp.GetSettingSuccessResult | null>((resolve) => {
      uni.getSetting({
        success: (res) => resolve(res),
        fail: () => resolve(null),
      })
    })
    const authStatus = setting?.authSetting?.['scope.record']
    if (authStatus === true) {
      return true
    }
    if (authStatus === false) {
      guideRecordPermissionDenied()
      return false
    }
    return await new Promise<boolean>((resolve) => {
      uni.authorize({
        scope: 'scope.record',
        success() {
          resolve(true)
        },
        fail() {
          guideRecordPermissionDenied()
          resolve(false)
        },
      })
    })
    // #endif

    // #ifndef MP-WEIXIN
    return true
    // #endif
  }

  function startMockStreamSimulation(sessionSeq: number): void {
    degradedMode.value = true
    statusNotice.value = '当前为模拟语音转写结果，可编辑后发送'

    const schedule = (delayMs: number, fn: () => void) => {
      const id = setTimeout(() => {
        if (currentSessionSeq !== sessionSeq || !panelVisible.value || !recording.value) return
        fn()
      }, delayMs)
      mockTimers.push(id)
    }

    schedule(350, () => {
      partialText.value = '最近空腹'
    })
    schedule(750, () => {
      partialText.value = '最近空腹血糖偏高，'
    })
    schedule(1150, () => {
      finalizedText.value += '最近空腹血糖偏高，'
      partialText.value = ''
    })
    schedule(1650, () => {
      partialText.value = '请问二甲双瓜'
    })
    schedule(2150, () => {
      partialText.value = '请问二甲双胍需要调整剂量吗？'
    })
  }

  async function triggerBatchFallback(sessionSeq: number): Promise<void> {
    if (currentSessionSeq !== sessionSeq || fallbackTriggered) return
    fallbackTriggered = true
    clearAllTimers()
    stopRecorderQuietly()
    closeSocketGracefully()

    if (pcmChunks.length === 0 || pcmTotalBytes === 0) {
      const existingText = `${finalizedText.value}${partialText.value}`.trim()
      if (existingText) {
        finishSessionAndClosePanel(existingText)
        return
      }
      uni.showToast({ title: '未识别到清晰语音，请重试或改用文字输入', icon: 'none' })
      cancelVoiceInput()
      return
    }

    uni.showToast({ title: '流式识别暂不可用，已切换整段识别', icon: 'none' })
    transcribing.value = true

    const wavBuffer = encodePcmChunksToWav(pcmChunks, 16000, 1, 16)
    const duration = Math.max(1, elapsedSeconds.value)

    // #ifdef MP-WEIXIN
    const fs = uni.getFileSystemManager()
    const uniEnv = (uni as unknown as { env?: { USER_DATA_PATH?: string } }).env
    const wxGlobal = (globalThis as unknown as { wx?: { env?: { USER_DATA_PATH?: string } } }).wx
    const userDataPath = uniEnv?.USER_DATA_PATH || wxGlobal?.env?.USER_DATA_PATH || ''
    if (!userDataPath) {
      transcribing.value = false
      uni.showToast({ title: '未识别到清晰语音，请重试或改用文字输入', icon: 'none' })
      cancelVoiceInput()
      return
    }
    const tempPath = `${userDataPath}/voice_tmp_${Date.now()}.wav`
    try {
      fs.writeFileSync(tempPath, wavBuffer, 'binary')
      const res = await transcribeConsultVoice(tempPath, duration)
      if (currentSessionSeq !== sessionSeq) return
      degradedMode.value = res.degraded
      finishSessionAndClosePanel(res.text || '')
    } catch {
      if (currentSessionSeq !== sessionSeq) return
      uni.showToast({ title: '未识别到清晰语音，请重试或改用文字输入', icon: 'none' })
      cancelVoiceInput()
    } finally {
      try {
        fs.unlinkSync(tempPath)
      } catch {
        // 清理临时语音文件失败时静默忽略
      }
    }
    return
    // #endif

    // #ifndef MP-WEIXIN
    void wavBuffer
    void duration
    transcribing.value = false
    uni.showToast({ title: '未识别到清晰语音，请重试或改用文字输入', icon: 'none' })
    cancelVoiceInput()
    // #endif
  }

  function handleStreamMessage(rawData: string, sessionSeq: number): void {
    if (currentSessionSeq !== sessionSeq) return
    let evt: VoiceStreamEvent
    try {
      evt = JSON.parse(rawData) as VoiceStreamEvent
    } catch {
      return
    }

    if (evt.type === 'ready') {
      degradedMode.value = Boolean(evt.degraded)
      if (degradedMode.value) {
        statusNotice.value = '当前为模拟语音转写结果，可编辑后发送'
      }
      return
    }

    if (evt.type === 'partial') {
      hasReceivedFirstResult = true
      if (firstPartialTimer) {
        clearTimeout(firstPartialTimer)
        firstPartialTimer = null
      }
      partialText.value = evt.text || ''
      return
    }

    if (evt.type === 'final') {
      hasReceivedFirstResult = true
      if (firstPartialTimer) {
        clearTimeout(firstPartialTimer)
        firstPartialTimer = null
      }
      if (evt.text) {
        finalizedText.value += evt.text
      }
      partialText.value = ''
      return
    }

    if (evt.type === 'done') {
      hasReceivedFirstResult = true
      if (typeof evt.degraded === 'boolean') {
        degradedMode.value = evt.degraded
      }
      const merged = (evt.text && evt.text.trim()) || `${finalizedText.value}${partialText.value}`
      finishSessionAndClosePanel(merged)
      return
    }

    if (evt.type === 'error') {
      if (evt.fallback === 'batch') {
        void triggerBatchFallback(sessionSeq)
      } else {
        uni.showToast({ title: evt.message || '语音识别异常，请改用文字输入', icon: 'none' })
        cancelVoiceInput()
      }
    }
  }

  function connectStreamSocket(sessionSeq: number): void {
    const userStore = useUserStore()
    const token = userStore.token || ''
    const wsUrl = `${getWsBaseUrl()}/ws/app/consult/voice/stream${token ? `?token=${encodeURIComponent(token)}` : ''}`

    const task = uni.connectSocket({
      url: wsUrl,
      header: token ? { Authorization: `Bearer ${token}` } : {},
      complete: () => {},
    })
    socketTask = task

    task.onOpen(() => {
      if (currentSessionSeq !== sessionSeq) {
        closeSocketGracefully()
        return
      }
      socketOpen = true
      task.send({
        data: JSON.stringify({
          type: 'start',
          format: 'pcm',
          sampleRate: 16000,
          channels: 1,
          durationCapSec: MAX_DURATION_SEC,
        }),
      })
      firstPartialTimer = setTimeout(() => {
        if (currentSessionSeq === sessionSeq && !hasReceivedFirstResult && !finishingByUser) {
          void triggerBatchFallback(sessionSeq)
        }
      }, FIRST_PARTIAL_TIMEOUT_MS)
    })

    task.onMessage((res) => {
      if (typeof res.data === 'string') {
        handleStreamMessage(res.data, sessionSeq)
      }
    })

    task.onError(() => {
      if (currentSessionSeq === sessionSeq && !fallbackTriggered && !finishingByUser) {
        void triggerBatchFallback(sessionSeq)
      }
    })

    task.onClose(() => {
      socketOpen = false
    })
  }

  async function startVoiceInput(): Promise<void> {
    if (panelVisible.value || transcribing.value) return

    // 1、非 mock 环境且端能力缺失时直接提示并聚焦文字输入
    if (!USE_MOCK && (typeof uni.getRecorderManager !== 'function' || typeof uni.connectSocket !== 'function')) {
      uni.showToast({ title: '当前环境暂不支持语音录入，请使用文字输入', icon: 'none' })
      options.onFocusTextInput()
      return
    }

    // 2、首次前置说明麦克风用途及隐私声明
    const explained = await ensurePrivacyExplained()
    if (!explained) return

    // 3、检测并请求录音权限，拒绝时提供跳转设置或文字回退
    if (!USE_MOCK) {
      const granted = await ensureRecordPermission()
      if (!granted) return
    }

    // 4、初始化会话状态并保存进入语音前的输入框草稿
    sessionIdSeq += 1
    const sessionSeq = sessionIdSeq
    currentSessionSeq = sessionSeq
    draftBeforeVoice = options.questionText.value
    finalizedText.value = ''
    partialText.value = ''
    elapsedSeconds.value = 0
    degradedMode.value = false
    statusNotice.value = ''
    hasReceivedFirstResult = false
    finishingByUser = false
    fallbackTriggered = false
    resetBuffers()

    panelVisible.value = true
    recording.value = true

    tickTimer = setInterval(() => {
      if (currentSessionSeq !== sessionSeq) return
      elapsedSeconds.value += 1
      if (elapsedSeconds.value >= MAX_DURATION_SEC) {
        finishVoiceInput()
      }
    }, 1000)

    if (USE_MOCK) {
      startMockStreamSimulation(sessionSeq)
      return
    }

    // 5、建立流式 WebSocket 代理连接并启动 16kHz PCM 分片录音
    connectStreamSocket(sessionSeq)

    recorderManager = uni.getRecorderManager()
    recorderManager.onFrameRecorded((res) => {
      if (currentSessionSeq !== sessionSeq || !recording.value) return
      const frame = res.frameBuffer
      if (frame instanceof ArrayBuffer && frame.byteLength > 0) {
        if (pcmTotalBytes + frame.byteLength <= MAX_PCM_BUFFER_BYTES) {
          pcmChunks.push(frame)
          pcmTotalBytes += frame.byteLength
        }
        if (socketTask && socketOpen) {
          socketTask.send({ data: frame })
        }
      }
    })
    recorderManager.onError(() => {
      if (currentSessionSeq === sessionSeq && !finishingByUser) {
        uni.showToast({ title: '录音设备异常，请重试或改用文字输入', icon: 'none' })
        cancelVoiceInput()
      }
    })

    recorderManager.start({
      duration: MAX_DURATION_SEC * 1000,
      sampleRate: 16000,
      numberOfChannels: 1,
      format: 'PCM',
      frameSize: 3,
    })
  }

  function finishVoiceInput(): void {
    if (!panelVisible.value || transcribing.value || finishingByUser) return
    const sessionSeq = currentSessionSeq
    const currentCombined = `${finalizedText.value}${partialText.value}`.trim()

    // 小于 1 秒且尚未产生识别文本时拦截
    if (elapsedSeconds.value < 1 && !currentCombined) {
      uni.showToast({ title: '说话时间太短，请重新录入', icon: 'none' })
      cancelVoiceInput()
      return
    }

    finishingByUser = true
    stopRecorderQuietly()

    if (USE_MOCK) {
      finishSessionAndClosePanel(currentCombined)
      return
    }

    if (socketTask && socketOpen) {
      transcribing.value = true
      socketTask.send({ data: JSON.stringify({ type: 'stop' }) })
      finishMergeTimer = setTimeout(() => {
        if (currentSessionSeq !== sessionSeq) return
        const latestText = `${finalizedText.value}${partialText.value}`.trim()
        if (latestText) {
          finishSessionAndClosePanel(latestText)
        } else {
          void triggerBatchFallback(sessionSeq)
        }
      }, FINISH_MERGE_TIMEOUT_MS)
      return
    }

    void triggerBatchFallback(sessionSeq)
  }

  function cancelVoiceInput(): void {
    currentSessionSeq += 1
    clearAllTimers()
    stopRecorderQuietly()
    if (socketTask && socketOpen) {
      try {
        socketTask.send({ data: JSON.stringify({ type: 'cancel' }) })
      } catch {
        // 忽略发送取消报文异常
      }
    }
    closeSocketGracefully()
    options.questionText.value = draftBeforeVoice
    panelVisible.value = false
    recording.value = false
    transcribing.value = false
    elapsedSeconds.value = 0
    finalizedText.value = ''
    partialText.value = ''
    resetBuffers()
  }

  function clearNotice(): void {
    statusNotice.value = ''
  }

  function cleanup(): void {
    currentSessionSeq += 1
    clearAllTimers()
    stopRecorderQuietly()
    closeSocketGracefully()
    resetBuffers()
    panelVisible.value = false
    recording.value = false
    transcribing.value = false
  }

  return {
    panelVisible,
    recording,
    transcribing,
    elapsedSeconds,
    formattedTime,
    finalizedText,
    partialText,
    degradedMode,
    statusNotice,
    startVoiceInput,
    finishVoiceInput,
    cancelVoiceInput,
    clearNotice,
    cleanup,
  }
}
