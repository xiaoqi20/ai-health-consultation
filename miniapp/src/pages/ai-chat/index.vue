<script setup lang="ts">
import { onShow, onUnload } from '@dcloudio/uni-app'
import { computed, nextTick, onMounted, ref } from 'vue'
import {
  askConsult,
  askConsultStream,
  cancelConsultAsk,
  type ConsultStreamHandle,
  deleteConsultTempFile,
  generateClientRequestId,
  getConsultHome,
  getConsultMessages,
  isConsultStreamSupported,
  uploadConsultFile,
} from '@/api/consult'
import AppNavBar from '@/components/AppNavBar.vue'
import ConsultLibraryPicker from '@/components/ConsultLibraryPicker.vue'
import ConsultMarkdownText from '@/components/ConsultMarkdownText.vue'
import ConsultSessionDrawer from '@/components/ConsultSessionDrawer.vue'
import ConsultSummaryCard from '@/components/ConsultSummaryCard.vue'
import DisclaimerBar from '@/components/DisclaimerBar.vue'
import PageState from '@/components/PageState.vue'
import VoiceInputPanel from '@/components/VoiceInputPanel.vue'
import { useVoiceInput } from '@/composables/useVoiceInput'
import { useAppStore } from '@/store/app'
import { useUserStore } from '@/store/user'
import type {
  ConsultAttachmentVO,
  ConsultChatMessage,
  ConsultHomeVO,
  ConsultNextAction,
  ConsultReplyVO,
  ConsultSessionType,
  ConsultStreamEvent,
  PendingConsultAttachment,
} from '@/types/consult'
import {
  COMMON_SYMPTOM_TAGS,
  CONSULT_DEFAULT_DISCLAIMER,
  CONSULT_STAGE_LABEL_MAP,
} from '@/types/consult'
import type { HealthDocVO } from '@/types/library'
import { ApiError } from '@/utils/http'
import {
  ICON_ARROW_RIGHT_ORANGE,
  ICON_BULB_YELLOW,
  ICON_CLOSE_DARK,
  ICON_DOC_FILE,
  ICON_MENU_CAMERA,
  ICON_MENU_FILE,
  ICON_MENU_LIBRARY,
  ICON_MENU_PHOTO,
  ICON_MIC,
  ICON_NAV_GRID,
  ICON_NAV_USER,
  ICON_NEW_CHAT,
  ICON_PLUS_BLUE,
  ICON_SEND_WHITE,
  ICON_TRASH_GRAY,
} from '@/utils/icons'
import { getNavBarMetrics } from '@/utils/navBar'

definePage({
  type: 'home',
  style: {
    navigationBarTitleText: '问一问',
  },
})

const MAX_ATTACHMENTS = 5
const MAX_FILE_BYTES = 10 * 1024 * 1024
const ALLOWED_EXTENSIONS = new Set(['pdf', 'jpg', 'jpeg', 'png'])
const DELTA_FLUSH_INTERVAL_MS = 40
const STREAM_SCROLL_THROTTLE_MS = 160
const PENDING_SNAPSHOT_TTL_MS = 10 * 60 * 1000
const MAX_PROCESSING_AUTO_CONFIRMS = 3
const PROCESSING_RECHECK_DELAY_MS = 3000

interface LocalRetryPayload {
  userMsgId: number
  aiMsgId: number
  /** 首次提问时的原始会话 ID（新会话保持为 null，防止后续确认/重试触发 40900 载荷冲突） */
  sessionId: number | null
  /** 服务端下发 meta 后解析得到的真实会话 ID */
  resolvedSessionId: number | null
  sessionType: ConsultSessionType
  question: string
  attachedDocIds: number[]
  attachedFileIds: number[]
  /** 本次提问唯一标识 */
  clientRequestId: string
  /** 服务端是否已建立本次提问请求记录 */
  hasServerRecord: boolean
}

interface PendingConsultSnapshot {
  clientRequestId: string
  originalSessionId: number | null
  resolvedSessionId: number
  sessionType: ConsultSessionType
  question: string
  attachedDocIds: number[]
  attachedFileIds: number[]
  userMessageId: number
  createdAtMs: number
}

interface ActiveStreamContext {
  generation: number
  requestId: string
  aiMsgId: number
  handle: ConsultStreamHandle | null
  deltaBuffer: string
  flushTimer: ReturnType<typeof setTimeout> | null
  userCancelled: boolean
  receivedMeta: boolean
  receivedFirstDelta: boolean
  receivedTerminal: boolean
  confirmMode: boolean
  processingRecheckCount: number
}

const appStore = useAppStore()
const userStore = useUserStore()
const hasCapsule = getNavBarMetrics().hasCapsule
const loading = ref<boolean>(false)
const loadError = ref<boolean>(false)
const homeData = ref<ConsultHomeVO | null>(null)

const activeSessionId = ref<number | null>(null)
const sessionMode = ref<ConsultSessionType>('GENERAL_QA')
const showSymptomIntro = ref<boolean>(false)
const messages = ref<ConsultChatMessage[]>([])
const loadingMessages = ref<boolean>(false)
const unresolvedSnapshot = ref<PendingConsultSnapshot | null>(null)
const confirmingSnapshot = ref<boolean>(false)

const questionText = ref<string>('')
const inputFocus = ref<boolean>(false)
const sending = ref<boolean>(false)
const showUploadMenu = ref<boolean>(false)
const showLibraryPicker = ref<boolean>(false)
const showSessionDrawer = ref<boolean>(false)

function focusTextInput(): void {
  inputFocus.value = false
  void nextTick(() => {
    inputFocus.value = true
  })
}

const voiceInput = useVoiceInput({
  questionText,
  onFocusTextInput: focusTextInput,
})

const pendingAttachments = ref<PendingConsultAttachment[]>([])
const retryPayloadMap = ref<Record<number, LocalRetryPayload>>({})
const scrollTargetId = ref<string>('')
const autoFollowBottom = ref<boolean>(true)

let localSeq = 1
let viewGeneration = 0
let activeStreamCtx: ActiveStreamContext | null = null
let confirmTimer: ReturnType<typeof setTimeout> | null = null
let lastScrollTop = 0
let programmaticScrollUntil = 0
let lastStreamScrollAt = 0

const isConversationView = computed(
  () => messages.value.length > 0 || showSymptomIntro.value || activeSessionId.value !== null,
)

const hasUploadingAttachment = computed(() =>
  pendingAttachments.value.some((item) => item.status === 'uploading'),
)

const hasErrorAttachment = computed(() =>
  pendingAttachments.value.some((item) => item.status === 'error'),
)

const selectedLibraryDocIds = computed(() =>
  pendingAttachments.value
    .filter((item): item is PendingConsultAttachment & { libraryDoc: HealthDocVO } =>
      item.kind === 'LIBRARY_DOC' && Boolean(item.libraryDoc),
    )
    .map((item) => item.libraryDoc.id),
)

const readyFileIds = computed(() =>
  pendingAttachments.value
    .filter((item) => item.kind === 'UPLOAD_FILE' && item.status === 'done' && item.uploadedFile)
    .map((item) => item.uploadedFile!.fileId),
)

const canSend = computed(
  () =>
    !sending.value &&
    !loadingMessages.value &&
    (questionText.value.trim().length > 0 || pendingAttachments.value.length > 0),
)

const referenceScopeText = computed(() => {
  const archiveLabel = homeData.value?.aiReadAuthorized
    ? '本人健康档案（已授权）'
    : '本人健康档案（未授权）'
  const count = pendingAttachments.value.filter((item) => item.status === 'done').length
  if (count > 0) {
    return `参考范围：${archiveLabel} + ${count} 份已选资料/附件`
  }
  return `参考范围：${archiveLabel}`
})

async function fetchHomeData(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    const home = await getConsultHome()
    homeData.value = home
    appStore.setHasUnreadWarning(Boolean(home.warningText))
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void fetchHomeData()
})

onShow(() => {
  // 若从历史记录页面带回了待回看会话 ID，自动加载对应对话
  const pendingSessionId = appStore.consumePendingConsultSessionId()
  if (pendingSessionId) {
    void loadHistorySession(pendingSessionId)
  } else if (
    activeSessionId.value !== null &&
    !sending.value &&
    !loadingMessages.value &&
    findPendingSnapshotForSession(activeSessionId.value)
  ) {
    // 返回当前会话时若存在未确认请求，先加载本人历史再核对终态，不自动重发提问
    void loadHistorySession(activeSessionId.value)
  }

  // 从健康档案或预警页返回时，静默刷新首页授权与预警横幅状态
  if (homeData.value) {
    void getConsultHome()
      .then((res) => {
        homeData.value = res
        appStore.setHasUnreadWarning(Boolean(res.warningText))
      })
      .catch(() => {
        // 静默忽略后台刷新失败
      })
  }
})

onUnload(() => {
  cleanupActiveStream()
  voiceInput.cleanup()
  void cleanupUnsentTempFiles()
})

function getPendingStorageKey(): string {
  const userKey = userStore.userInfo?.userId ?? 'guest'
  return `consult_pending_snapshots_${userKey}`
}

function readPendingSnapshots(): PendingConsultSnapshot[] {
  try {
    const raw = uni.getStorageSync(getPendingStorageKey())
    if (!raw || typeof raw !== 'string') return []
    const parsed: unknown = JSON.parse(raw)
    if (!Array.isArray(parsed)) return []
    const now = Date.now()
    const valid = parsed.filter((item): item is PendingConsultSnapshot => {
      if (!item || typeof item !== 'object') return false
      const rec = item as Partial<PendingConsultSnapshot>
      return (
        typeof rec.clientRequestId === 'string' &&
        typeof rec.resolvedSessionId === 'number' &&
        typeof rec.createdAtMs === 'number' &&
        now - rec.createdAtMs <= PENDING_SNAPSHOT_TTL_MS
      )
    })
    if (valid.length !== parsed.length) {
      writePendingSnapshots(valid)
    }
    return valid
  } catch {
    return []
  }
}

function writePendingSnapshots(list: PendingConsultSnapshot[]): void {
  try {
    const trimmed = list.slice(-5)
    if (trimmed.length === 0) {
      uni.removeStorageSync(getPendingStorageKey())
    } else {
      uni.setStorageSync(getPendingStorageKey(), JSON.stringify(trimmed))
    }
  } catch {
    // 忽略本地存储异常
  }
}

function savePendingSnapshot(snapshot: PendingConsultSnapshot): void {
  const existing = readPendingSnapshots().filter(
    (item) => item.clientRequestId !== snapshot.clientRequestId,
  )
  existing.push(snapshot)
  writePendingSnapshots(existing)
}

function removePendingSnapshot(clientRequestId: string): void {
  if (!clientRequestId) return
  const remaining = readPendingSnapshots().filter(
    (item) => item.clientRequestId !== clientRequestId,
  )
  writePendingSnapshots(remaining)
  if (unresolvedSnapshot.value?.clientRequestId === clientRequestId) {
    unresolvedSnapshot.value = null
  }
}

function findPendingSnapshotForSession(sessionId: number): PendingConsultSnapshot | null {
  const matches = readPendingSnapshots().filter((item) => item.resolvedSessionId === sessionId)
  return matches.length > 0 ? matches[matches.length - 1] : null
}

function syncUnresolvedSnapshotForHistory(
  sessionId: number,
  historyList: ConsultChatMessage[],
): void {
  const snap = findPendingSnapshotForSession(sessionId)
  if (!snap) {
    unresolvedSnapshot.value = null
    return
  }
  const userIdx = historyList.findIndex(
    (item) => item.role === 'USER' && item.id === snap.userMessageId,
  )
  const hasReplyAfter =
    userIdx >= 0 &&
    historyList.slice(userIdx + 1).some((item) => item.role === 'ASSISTANT')
  if (hasReplyAfter) {
    removePendingSnapshot(snap.clientRequestId)
    return
  }
  unresolvedSnapshot.value = snap
}

function clearConfirmTimer(): void {
  if (confirmTimer !== null) {
    clearTimeout(confirmTimer)
    confirmTimer = null
  }
}

function cleanupActiveStream(): void {
  viewGeneration += 1
  clearConfirmTimer()
  const ctx = activeStreamCtx
  activeStreamCtx = null
  if (ctx) {
    if (ctx.flushTimer !== null) {
      clearTimeout(ctx.flushTimer)
      ctx.flushTimer = null
    }
    ctx.deltaBuffer = ''
    ctx.handle?.abort()
    ctx.handle = null
  }
  sending.value = false
}

function scrollToBottom(force = false): void {
  if (!force && !autoFollowBottom.value) return
  programmaticScrollUntil = Date.now() + 350
  void nextTick(() => {
    scrollTargetId.value = ''
    void nextTick(() => {
      scrollTargetId.value = 'chatBottomAnchor'
    })
  })
}

function handleChatScroll(event: { detail?: { scrollTop?: number } }): void {
  const currentTop = event?.detail?.scrollTop ?? 0
  if (Date.now() > programmaticScrollUntil && currentTop < lastScrollTop - 8) {
    autoFollowBottom.value = false
  }
  lastScrollTop = currentTop
}

function handleScrollToLower(): void {
  autoFollowBottom.value = true
}

function goMine(): void {
  uni.navigateTo({ url: '/pages/mine/index' })
}

function goProfileAuth(): void {
  uni.navigateTo({ url: '/pages-sub/profile/index' })
}

function handleWarningBanner(): void {
  uni.navigateTo({ url: '/pages-sub/warning/index' })
}

function handleVoiceAction(): void {
  if (voiceInput.panelVisible.value) {
    voiceInput.finishVoiceInput()
  } else {
    showUploadMenu.value = false
    void voiceInput.startVoiceInput()
  }
}

function handleSummaryAction(action: ConsultNextAction): void {
  if (action === 'NEARBY_HOSPITAL') {
    uni.navigateTo({ url: '/pages-sub/hospitals/index' })
    return
  }
  uni.navigateTo({ url: '/pages-sub/experts/index' })
}

async function cleanupUnsentTempFiles(): Promise<void> {
  const unsentFileIds = pendingAttachments.value
    .filter((item) => item.kind === 'UPLOAD_FILE' && item.status === 'done' && item.uploadedFile)
    .map((item) => item.uploadedFile!.fileId)
  pendingAttachments.value = []
  for (const fileId of unsentFileIds) {
    try {
      await deleteConsultTempFile(fileId)
    } catch {
      // 取消发送后的临时文件清理尽力执行，不阻断页面交互
    }
  }
}

function resetToNewChat(): void {
  cleanupActiveStream()
  void cleanupUnsentTempFiles()
  activeSessionId.value = null
  sessionMode.value = 'GENERAL_QA'
  showSymptomIntro.value = false
  messages.value = []
  retryPayloadMap.value = {}
  unresolvedSnapshot.value = null
  autoFollowBottom.value = true
  questionText.value = ''
  showUploadMenu.value = false
}

async function loadHistorySession(sessionId: number): Promise<void> {
  cleanupActiveStream()
  await cleanupUnsentTempFiles()
  loadingMessages.value = true
  showUploadMenu.value = false
  unresolvedSnapshot.value = null
  autoFollowBottom.value = true
  try {
    const list = await getConsultMessages(sessionId)
    activeSessionId.value = sessionId
    showSymptomIntro.value = false
    messages.value = list
    retryPayloadMap.value = {}
    syncUnresolvedSnapshotForHistory(sessionId, list)
    scrollToBottom(true)
  } catch {
    uni.showToast({ title: '加载对话记录失败，请重试', icon: 'none' })
  } finally {
    loadingMessages.value = false
  }
}

function handleSessionDeleted(deletedSessionId: number): void {
  if (activeSessionId.value === deletedSessionId) {
    activeSessionId.value = null
    messages.value = []
    showSymptomIntro.value = false
    sessionMode.value = 'GENERAL_QA'
  }
}

function handlePromptClick(prompt: string): void {
  if (!prompt.trim()) return
  void submitQuestion(prompt, 'GENERAL_QA')
}

function handleSymptomTagClick(tag: string): void {
  void submitQuestion(`我最近有${tag}的情况，需要注意什么？`, 'SYMPTOM_ANALYSIS')
}

/**
 * 后端未返回快捷回复且正文包含追问时，按正文追问维度生成可一键回复的兜底短句
 */
function deriveFallbackQuickReplies(msg: ConsultChatMessage): string[] {
  const text = (msg.content || '').trim()
  if (!text) return []
  const hasQuestion =
    /[？?]/.test(text) || /(?:^|\n)\s*[123][.、]/.test(text) || msg.replyType === 'CLARIFICATION'
  if (!hasQuestion) return []

  const suggestions: string[] = []
  if (/多久|持续时间|什么时候开始|几天/.test(text)) {
    suggestions.push('持续两三天了，断断续续出现')
  }
  if (/饭后|空腹|进食/.test(text)) {
    suggestions.push('饭后更明显，空腹时好一些')
  }
  if (/伴随|腹痛|恶心|呕吐|发热|发烧|头晕|食欲/.test(text)) {
    suggestions.push('暂时没有腹痛、恶心或发热等伴随症状')
  }
  if (/部位|哪里|哪块/.test(text)) {
    suggestions.push('位置比较固定，休息后缓解不明显')
  }
  if (/饮食|忌口|吃什么/.test(text) && suggestions.length < 3) {
    suggestions.push('想了解具体可以吃什么、要避开什么')
  }
  if (/用药|药物|吃药/.test(text) && suggestions.length < 3) {
    suggestions.push('最近没有自行服用其他药物')
  }
  if (suggestions.length === 0) {
    suggestions.push('症状持续两三天了，程度偏轻', '暂时没有其他明显伴随症状')
  }
  return suggestions.slice(0, 3)
}

/**
 * 仅对最后一条成功且非紧急的 AI 回复展示快捷回复选项（发送中隐藏）
 */
function getDisplayQuickReplies(msg: ConsultChatMessage, index: number): string[] {
  if (sending.value || index !== messages.value.length - 1) return []
  if (msg.role !== 'ASSISTANT' || msg.status !== 'SUCCESS' || msg.replyType === 'URGENT') return []
  if (Array.isArray(msg.quickReplies) && msg.quickReplies.length > 0) {
    return msg.quickReplies.slice(0, 3)
  }
  return deriveFallbackQuickReplies(msg)
}

function handleQuickReplyClick(replyText: string): void {
  if (!replyText.trim() || sending.value) return
  void submitQuestion(replyText)
}

function handleQuickPill(kind: 'symptom' | 'record'): void {
  showUploadMenu.value = false
  if (kind === 'symptom') {
    if (sessionMode.value === 'SYMPTOM_ANALYSIS' && showSymptomIntro.value && messages.value.length === 0) {
      sessionMode.value = 'GENERAL_QA'
      showSymptomIntro.value = false
      return
    }
    sessionMode.value = 'SYMPTOM_ANALYSIS'
    showSymptomIntro.value = true
    scrollToBottom()
    return
  }

  sessionMode.value = 'RECORD_ANALYSIS'
  showLibraryPicker.value = true
}

function toggleUploadMenu(): void {
  showUploadMenu.value = !showUploadMenu.value
}

function extractExt(nameOrPath: string): string {
  const clean = nameOrPath.split('?')[0].split('#')[0]
  const dotIdx = clean.lastIndexOf('.')
  if (dotIdx < 0) return ''
  return clean.slice(dotIdx + 1).toLowerCase()
}

function validateCandidateFile(fileName: string, fileSize: number, allowEmptyExt = false): string | null {
  if (fileSize > MAX_FILE_BYTES) {
    return `「${fileName}」超过 10MB 上限，请压缩后重试`
  }
  const ext = extractExt(fileName)
  if (!ext && allowEmptyExt) {
    return null
  }
  if (!ALLOWED_EXTENSIONS.has(ext)) {
    return `「${fileName}」格式不支持，仅支持 PDF、JPG、PNG`
  }
  return null
}

async function enqueueAndUploadTempFile(filePath: string, fileName: string, fileSize: number): Promise<void> {
  if (pendingAttachments.value.length >= MAX_ATTACHMENTS) {
    uni.showToast({ title: `单次提问最多关联 ${MAX_ATTACHMENTS} 份资料或附件`, icon: 'none' })
    return
  }
  const item: PendingConsultAttachment = {
    localId: localSeq++,
    kind: 'UPLOAD_FILE',
    title: fileName,
    filePath,
    fileSize,
    status: 'uploading',
    errorMsg: '',
  }
  pendingAttachments.value.push(item)
  await runTempFileUpload(item.localId)
}

async function runTempFileUpload(localId: number): Promise<void> {
  const target = pendingAttachments.value.find((item) => item.localId === localId)
  if (!target || !target.filePath) return
  target.status = 'uploading'
  target.errorMsg = ''
  try {
    const uploaded = await uploadConsultFile(target.filePath, target.title)
    target.status = 'done'
    target.uploadedFile = uploaded
    target.title = uploaded.fileName
  } catch (err) {
    target.status = 'error'
    target.errorMsg = err instanceof Error ? err.message : '上传失败，请重试'
  }
}

function handleChooseImages(sourceType: ('album' | 'camera')[]): void {
  showUploadMenu.value = false
  const remaining = MAX_ATTACHMENTS - pendingAttachments.value.length
  if (remaining <= 0) {
    uni.showToast({ title: `单次提问最多关联 ${MAX_ATTACHMENTS} 份资料或附件`, icon: 'none' })
    return
  }

  uni.chooseImage({
    count: sourceType[0] === 'camera' ? 1 : remaining,
    sourceType,
    sizeType: ['original', 'compressed'],
    success(res) {
      const files = Array.isArray(res.tempFiles) ? res.tempFiles : [res.tempFiles]
      const paths = Array.isArray(res.tempFilePaths) ? res.tempFilePaths : [res.tempFilePaths]
      paths.forEach((filePath, idx) => {
        const picked = files[idx]
        const rawName = picked && 'name' in picked && typeof picked.name === 'string' && picked.name
          ? picked.name
          : filePath.split(/[\\/]/).pop() || `image_${Date.now()}.jpg`
        const rawSize = picked && 'size' in picked && typeof picked.size === 'number' ? picked.size : 0
        const err = validateCandidateFile(rawName, rawSize, true)
        if (err) {
          uni.showToast({ title: err, icon: 'none' })
          return
        }
        void enqueueAndUploadTempFile(filePath, rawName, rawSize)
      })
    },
  })
}

function handleChooseDocument(): void {
  showUploadMenu.value = false
  const remaining = MAX_ATTACHMENTS - pendingAttachments.value.length
  if (remaining <= 0) {
    uni.showToast({ title: `单次提问最多关联 ${MAX_ATTACHMENTS} 份资料或附件`, icon: 'none' })
    return
  }

  // #ifdef MP-WEIXIN
  uni.chooseMessageFile({
    count: remaining,
    type: 'file',
    extension: ['pdf', 'jpg', 'jpeg', 'png'],
    success(res) {
      res.tempFiles.forEach((file) => {
        const err = validateCandidateFile(file.name, file.size, false)
        if (err) {
          uni.showToast({ title: err, icon: 'none' })
          return
        }
        void enqueueAndUploadTempFile(file.path, file.name, file.size)
      })
    },
  })
  // #endif

  // #ifndef MP-WEIXIN
  uni.chooseFile({
    count: remaining,
    extension: ['.pdf', '.jpg', '.jpeg', '.png'],
    success(res) {
      const rawFiles = Array.isArray(res.tempFiles) ? res.tempFiles : [res.tempFiles]
      const rawPaths = Array.isArray(res.tempFilePaths) ? res.tempFilePaths : [res.tempFilePaths]
      rawFiles.forEach((fileItem, idx) => {
        let filePath = rawPaths[idx] || ''
        let fileName = `document_${Date.now()}.pdf`
        let fileSize = 0
        if (fileItem && typeof fileItem === 'object') {
          if ('path' in fileItem && typeof fileItem.path === 'string') {
            filePath = fileItem.path
          }
          if ('name' in fileItem && typeof fileItem.name === 'string') {
            fileName = fileItem.name
          } else if (filePath) {
            fileName = filePath.split(/[\\/]/).pop() || fileName
          }
          if ('size' in fileItem && typeof fileItem.size === 'number') {
            fileSize = fileItem.size
          }
        }
        if (!filePath) return
        const err = validateCandidateFile(fileName, fileSize, false)
        if (err) {
          uni.showToast({ title: err, icon: 'none' })
          return
        }
        void enqueueAndUploadTempFile(filePath, fileName, fileSize)
      })
    },
  })
  // #endif
}

function openLibraryPicker(): void {
  showUploadMenu.value = false
  showLibraryPicker.value = true
}

function handleLibraryConfirm(docs: HealthDocVO[]): void {
  showLibraryPicker.value = false
  const uploadItems = pendingAttachments.value.filter((item) => item.kind === 'UPLOAD_FILE')
  const docItems: PendingConsultAttachment[] = docs.map((doc) => ({
    localId: localSeq++,
    kind: 'LIBRARY_DOC',
    title: doc.title,
    status: 'done',
    errorMsg: '',
    libraryDoc: doc,
  }))
  pendingAttachments.value = [...uploadItems, ...docItems].slice(0, MAX_ATTACHMENTS)
  if (docItems.length > 0 && !questionText.value.trim()) {
    questionText.value = '请结合我选择的病历或检查报告帮我梳理健康参考要点'
  }
}

async function removePendingAttachment(localId: number): Promise<void> {
  const target = pendingAttachments.value.find((item) => item.localId === localId)
  pendingAttachments.value = pendingAttachments.value.filter((item) => item.localId !== localId)
  if (target?.kind === 'UPLOAD_FILE' && target.status === 'done' && target.uploadedFile) {
    try {
      await deleteConsultTempFile(target.uploadedFile.fileId)
    } catch {
      // 忽略清理失败
    }
  }
}

async function handleSend(): Promise<void> {
  await submitQuestion(questionText.value, sessionMode.value)
}

async function submitQuestion(rawQuestion: string, modeOverride?: ConsultSessionType): Promise<void> {
  if (sending.value) return
  if (hasUploadingAttachment.value) {
    uni.showToast({ title: '附件正在上传中，请稍候', icon: 'none' })
    return
  }
  if (hasErrorAttachment.value) {
    uni.showToast({ title: '请先重试或移除上传失败的附件', icon: 'none' })
    return
  }

  const trimmed = rawQuestion.trim()
  const hasAttachments = pendingAttachments.value.length > 0
  if (!trimmed && !hasAttachments) {
    uni.showToast({ title: '请先输入您的健康问题', icon: 'none' })
    return
  }

  const finalQuestion = trimmed || '请结合我附加的病历或检查资料提供健康参考分析'
  const docIds = [...selectedLibraryDocIds.value]
  const fileIds = [...readyFileIds.value]
  const currentMode: ConsultSessionType =
    modeOverride ?? (docIds.length + fileIds.length > 0 && sessionMode.value === 'GENERAL_QA' ? 'RECORD_ANALYSIS' : sessionMode.value)

  const messageAttachments: ConsultAttachmentVO[] = pendingAttachments.value.map((item) => ({
    attachType: item.kind,
    docId: item.libraryDoc?.id ?? null,
    fileId: item.uploadedFile?.fileId ?? null,
    title: item.title,
  }))

  // 立即消费本地输入与附件栏，向消息流追加用户提问 + AI 思考占位气泡
  showUploadMenu.value = false
  questionText.value = ''
  pendingAttachments.value = []

  const userMsgId = -localSeq++
  const aiMsgId = -localSeq++
  const nowStr = new Date().toISOString().replace('T', ' ').slice(0, 19)
  const clientRequestId = generateClientRequestId()

  autoFollowBottom.value = true
  unresolvedSnapshot.value = null

  messages.value.push(
    {
      id: userMsgId,
      sessionId: activeSessionId.value ?? 0,
      role: 'USER',
      content: finalQuestion,
      replyType: null,
      attachments: messageAttachments,
      summaryCard: null,
      urgentNotice: '',
      disclaimer: '',
      status: 'SUCCESS',
      createdAt: nowStr,
    },
    {
      id: aiMsgId,
      sessionId: activeSessionId.value ?? 0,
      role: 'ASSISTANT',
      content: CONSULT_STAGE_LABEL_MAP.understanding,
      stageLabel: CONSULT_STAGE_LABEL_MAP.understanding,
      replyType: null,
      attachments: [],
      summaryCard: null,
      urgentNotice: '',
      disclaimer: CONSULT_DEFAULT_DISCLAIMER,
      status: 'PENDING',
      isPartialContent: false,
      quickReplies: [],
      createdAt: nowStr,
    },
  )

  retryPayloadMap.value[aiMsgId] = {
    userMsgId,
    aiMsgId,
    sessionId: activeSessionId.value,
    resolvedSessionId: activeSessionId.value,
    sessionType: currentMode,
    question: finalQuestion,
    attachedDocIds: docIds,
    attachedFileIds: fileIds,
    clientRequestId,
    hasServerRecord: false,
  }

  scrollToBottom(true)
  await executeAsk(aiMsgId, false, false)
}

function applyCompletedReply(payload: LocalRetryPayload, reply: ConsultReplyVO): void {
  activeSessionId.value = reply.sessionId
  sessionMode.value = reply.sessionType

  const userTarget = messages.value.find((m) => m.id === payload.userMsgId)
  if (userTarget) {
    userTarget.id = reply.userMessageId
    userTarget.sessionId = reply.sessionId
    payload.userMsgId = reply.userMessageId
  }

  const replyTarget = messages.value.find((m) => m.id === payload.aiMsgId)
  if (replyTarget) {
    replyTarget.id = reply.messageId
    replyTarget.sessionId = reply.sessionId
    replyTarget.content = reply.answerText
    replyTarget.replyType = reply.replyType
    replyTarget.summaryCard = reply.replyType === 'ANALYSIS' ? reply.summaryCard : null
    replyTarget.urgentNotice = reply.replyType === 'URGENT' ? reply.urgentNotice || '' : ''
    replyTarget.disclaimer = reply.disclaimer || CONSULT_DEFAULT_DISCLAIMER
    replyTarget.status = 'SUCCESS'
    replyTarget.stageLabel = ''
    replyTarget.statusNote = ''
    replyTarget.isPartialContent = false
    replyTarget.quickReplies = Array.isArray(reply.quickReplies) ? reply.quickReplies : []
    replyTarget.createdAt = reply.createdAt
  }

  delete retryPayloadMap.value[payload.aiMsgId]
  delete retryPayloadMap.value[reply.messageId]
  removePendingSnapshot(payload.clientRequestId)
}

function flushDeltaBuffer(ctx: ActiveStreamContext, forceScroll = false): void {
  if (ctx.flushTimer !== null) {
    clearTimeout(ctx.flushTimer)
    ctx.flushTimer = null
  }
  if (!ctx.deltaBuffer) return
  const chunk = ctx.deltaBuffer
  ctx.deltaBuffer = ''

  const aiTarget = messages.value.find((m) => m.id === ctx.aiMsgId)
  if (aiTarget) {
    if (!ctx.receivedFirstDelta) {
      ctx.receivedFirstDelta = true
      aiTarget.status = 'STREAMING'
      aiTarget.content = ''
      aiTarget.stageLabel = ''
      aiTarget.statusNote = ''
      aiTarget.disclaimer = CONSULT_DEFAULT_DISCLAIMER
      aiTarget.isPartialContent = true
    }
    aiTarget.content += chunk
  }

  const now = Date.now()
  if (forceScroll || now - lastStreamScrollAt >= STREAM_SCROLL_THROTTLE_MS) {
    lastStreamScrollAt = now
    scrollToBottom()
  }
}

function scheduleAutoConfirm(aiMsgId: number, delayMs: number, recheckCount: number): void {
  clearConfirmTimer()
  const gen = viewGeneration
  confirmTimer = setTimeout(() => {
    confirmTimer = null
    if (gen !== viewGeneration || sending.value) return
    const payload = retryPayloadMap.value[aiMsgId]
    if (!payload) return
    void executeAsk(aiMsgId, false, true, recheckCount)
  }, delayMs)
}

function handleBusinessRejection(
  aiMsgId: number,
  payload: LocalRetryPayload,
  err: ApiError,
  confirmMode: boolean,
  processingRecheckCount: number,
): void {
  const aiTarget = messages.value.find((m) => m.id === aiMsgId)
  if (!aiTarget) return

  if (err.code === 40100) {
    aiTarget.status = 'FAILED'
    aiTarget.statusNote = '登录状态已失效，请重新登录后重试'
    if (!aiTarget.isPartialContent) {
      aiTarget.content = aiTarget.statusNote
    }
    return
  }

  if (err.code === 40901) {
    payload.hasServerRecord = true
    aiTarget.status = 'PENDING_CONFIRM'
    aiTarget.disclaimer = CONSULT_DEFAULT_DISCLAIMER
    if (!aiTarget.isPartialContent) {
      aiTarget.content = '回答仍在整理中，请稍候确认结果'
    }
    if (processingRecheckCount < MAX_PROCESSING_AUTO_CONFIRMS) {
      aiTarget.statusNote = '回答仍在整理中，正在自动核对结果…'
      scheduleAutoConfirm(aiMsgId, PROCESSING_RECHECK_DELAY_MS, processingRecheckCount + 1)
    } else {
      aiTarget.statusNote = '回答仍在整理中，请稍后点击确认结果'
    }
    scrollToBottom()
    return
  }

  if (err.code === 40902) {
    payload.hasServerRecord = true
    removePendingSnapshot(payload.clientRequestId)
    aiTarget.status = 'CANCELLED'
    aiTarget.statusNote = '已停止生成，以上内容不完整'
    aiTarget.disclaimer = CONSULT_DEFAULT_DISCLAIMER
    if (!aiTarget.isPartialContent) {
      aiTarget.content = '该提问已停止生成，您可以点击下方重新生成。'
    }
    scrollToBottom()
    return
  }

  if (err.code === 40903) {
    payload.hasServerRecord = true
    removePendingSnapshot(payload.clientRequestId)
    aiTarget.status = 'FAILED'
    aiTarget.statusNote = '上次生成未完成，您可以点击重新生成'
    aiTarget.disclaimer = CONSULT_DEFAULT_DISCLAIMER
    if (!aiTarget.isPartialContent) {
      aiTarget.content = '上次生成未完成，请点击下方重新生成。'
    }
    scrollToBottom()
    return
  }

  if (err.code === 40900) {
    removePendingSnapshot(payload.clientRequestId)
    delete retryPayloadMap.value[aiMsgId]
    aiTarget.status = 'FAILED'
    aiTarget.statusNote = '同一请求参数不一致，请重新发起提问'
    if (!aiTarget.isPartialContent) {
      aiTarget.content = aiTarget.statusNote
    }
    scrollToBottom()
    return
  }

  if (confirmMode) {
    aiTarget.status = 'PENDING_CONFIRM'
    aiTarget.statusNote = err.message || '结果确认失败，请稍后点击确认结果'
    if (!aiTarget.isPartialContent) {
      aiTarget.content = aiTarget.statusNote
    }
    scrollToBottom()
    return
  }

  const isTimeout = err.message.includes('timeout') || err.message.includes('超时')
  aiTarget.status = isTimeout ? 'TIMEOUT' : 'FAILED'
  aiTarget.statusNote = err.message || '暂时无法获取健康参考，请稍后重试'
  if (!aiTarget.isPartialContent) {
    aiTarget.content = isTimeout
      ? 'AI 思考响应超时，未生成健康参考内容，请点击下方重试。'
      : `暂时无法获取健康参考（${err.message}），请检查网络后重试。`
  }
  scrollToBottom()
}

function handleStreamEvent(ctx: ActiveStreamContext, event: ConsultStreamEvent): void {
  if (ctx.generation !== viewGeneration || activeStreamCtx !== ctx) return
  const payload = retryPayloadMap.value[ctx.aiMsgId]
  if (!payload) return

  switch (event.event) {
    case 'meta': {
      ctx.receivedMeta = true
      payload.hasServerRecord = true
      payload.resolvedSessionId = event.data.sessionId
      activeSessionId.value = event.data.sessionId
      sessionMode.value = event.data.sessionType

      const userTarget = messages.value.find((m) => m.id === payload.userMsgId)
      if (userTarget) {
        userTarget.id = event.data.userMessageId
        userTarget.sessionId = event.data.sessionId
        payload.userMsgId = event.data.userMessageId
      }

      const aiTarget = messages.value.find((m) => m.id === ctx.aiMsgId)
      if (aiTarget) {
        aiTarget.sessionId = event.data.sessionId
      }

      savePendingSnapshot({
        clientRequestId: payload.clientRequestId,
        originalSessionId: payload.sessionId,
        resolvedSessionId: event.data.sessionId,
        sessionType: payload.sessionType,
        question: payload.question,
        attachedDocIds: payload.attachedDocIds,
        attachedFileIds: payload.attachedFileIds,
        userMessageId: event.data.userMessageId,
        createdAtMs: Date.now(),
      })
      break
    }

    case 'stage': {
      if (ctx.receivedFirstDelta) break
      const aiTarget = messages.value.find((m) => m.id === ctx.aiMsgId)
      if (aiTarget) {
        aiTarget.stageLabel = event.data.label
        aiTarget.content = event.data.label
      }
      break
    }

    case 'delta': {
      ctx.deltaBuffer += event.data.content
      if (!ctx.receivedFirstDelta) {
        flushDeltaBuffer(ctx, true)
      } else if (ctx.flushTimer === null) {
        ctx.flushTimer = setTimeout(() => {
          if (ctx.generation === viewGeneration && activeStreamCtx === ctx) {
            flushDeltaBuffer(ctx, false)
          }
        }, DELTA_FLUSH_INTERVAL_MS)
      }
      break
    }

    case 'done': {
      ctx.receivedTerminal = true
      if (ctx.flushTimer !== null) {
        clearTimeout(ctx.flushTimer)
        ctx.flushTimer = null
      }
      ctx.deltaBuffer = ''
      clearConfirmTimer()
      sending.value = false
      activeStreamCtx = null
      applyCompletedReply(payload, event.data)
      scrollToBottom(true)
      break
    }

    case 'error': {
      ctx.receivedTerminal = true
      flushDeltaBuffer(ctx, true)
      clearConfirmTimer()
      sending.value = false
      activeStreamCtx = null
      removePendingSnapshot(payload.clientRequestId)

      const aiTarget = messages.value.find((m) => m.id === ctx.aiMsgId)
      if (aiTarget) {
        const isTimeout = event.data.code === 'AI_TIMEOUT'
        aiTarget.status = isTimeout ? 'TIMEOUT' : 'FAILED'
        aiTarget.statusNote = event.data.message || '回答生成中断，请稍后重试'
        aiTarget.disclaimer = CONSULT_DEFAULT_DISCLAIMER
        if (!ctx.receivedFirstDelta) {
          aiTarget.content = aiTarget.statusNote
          aiTarget.isPartialContent = false
        } else {
          aiTarget.isPartialContent = true
        }
      }
      if (!event.data.retryable) {
        delete retryPayloadMap.value[ctx.aiMsgId]
      }
      scrollToBottom()
      break
    }
  }
}

async function executeAsk(
  aiMsgId: number,
  isRetry = false,
  confirmMode = false,
  processingRecheckCount = 0,
): Promise<void> {
  const payload = retryPayloadMap.value[aiMsgId]
  if (!payload || sending.value) return

  clearConfirmTimer()
  const gen = viewGeneration
  const aiTarget = messages.value.find((m) => m.id === aiMsgId)
  if (aiTarget) {
    if (confirmMode) {
      aiTarget.status = 'PENDING_CONFIRM'
      aiTarget.statusNote = '正在向服务端确认结果…'
      if (!aiTarget.isPartialContent) {
        aiTarget.content = '正在确认提问结果，请稍候…'
      }
    } else {
      aiTarget.status = 'PENDING'
      aiTarget.stageLabel = CONSULT_STAGE_LABEL_MAP.understanding
      aiTarget.statusNote = ''
      aiTarget.isPartialContent = false
      aiTarget.content = CONSULT_STAGE_LABEL_MAP.understanding
      aiTarget.summaryCard = null
      aiTarget.urgentNotice = ''
      aiTarget.quickReplies = []
      aiTarget.disclaimer = CONSULT_DEFAULT_DISCLAIMER
    }
  }

  autoFollowBottom.value = true
  sending.value = true

  // 仅在发送前检查流式能力，不支持或开关关闭时直接走同步兼容接口
  if (!isConsultStreamSupported()) {
    try {
      const reply = await askConsult({
        sessionId: payload.sessionId,
        sessionType: payload.sessionType,
        question: payload.question,
        attachedDocIds: payload.attachedDocIds,
        attachedFileIds: payload.attachedFileIds,
        clientRequestId: payload.clientRequestId,
        retry: isRetry,
      })
      if (gen !== viewGeneration) return
      sending.value = false
      applyCompletedReply(payload, reply)
      scrollToBottom(true)
    } catch (err) {
      if (gen !== viewGeneration) return
      sending.value = false
      const apiErr =
        err instanceof ApiError
          ? err
          : new ApiError(50000, err instanceof Error ? err.message : '网络异常，请稍后重试')
      handleBusinessRejection(aiMsgId, payload, apiErr, confirmMode, processingRecheckCount)
    }
    return
  }

  const ctx: ActiveStreamContext = {
    generation: gen,
    requestId: payload.clientRequestId,
    aiMsgId,
    handle: null,
    deltaBuffer: '',
    flushTimer: null,
    userCancelled: false,
    receivedMeta: payload.hasServerRecord,
    receivedFirstDelta: Boolean(aiTarget?.isPartialContent),
    receivedTerminal: false,
    confirmMode,
    processingRecheckCount,
  }
  activeStreamCtx = ctx

  ctx.handle = askConsultStream(
    {
      sessionId: payload.sessionId,
      sessionType: payload.sessionType,
      question: payload.question,
      attachedDocIds: payload.attachedDocIds,
      attachedFileIds: payload.attachedFileIds,
      clientRequestId: payload.clientRequestId,
      retry: isRetry,
    },
    {
      onEvent(event) {
        handleStreamEvent(ctx, event)
      },
      onHttpError(error) {
        if (ctx.generation !== viewGeneration || activeStreamCtx !== ctx) return
        if (ctx.flushTimer !== null) {
          clearTimeout(ctx.flushTimer)
          ctx.flushTimer = null
        }
        sending.value = false
        activeStreamCtx = null
        handleBusinessRejection(aiMsgId, payload, error, confirmMode, processingRecheckCount)
      },
      onTransportEnd(info) {
        if (ctx.generation !== viewGeneration || activeStreamCtx !== ctx) return
        flushDeltaBuffer(ctx, true)
        sending.value = false
        activeStreamCtx = null

        if (info.receivedTerminal || info.aborted || ctx.userCancelled) {
          return
        }

        const target = messages.value.find((m) => m.id === aiMsgId)
        if (target) {
          target.status = 'PENDING_CONFIRM'
          target.disclaimer = CONSULT_DEFAULT_DISCLAIMER
          if (ctx.receivedFirstDelta) {
            target.isPartialContent = true
          } else {
            target.isPartialContent = false
          }
          if (!confirmMode) {
            target.statusNote = '连接中断，正在确认结果…'
            if (!target.isPartialContent) {
              target.content = '连接中断，正在确认结果…'
            }
            scheduleAutoConfirm(aiMsgId, 800, 0)
          } else {
            target.statusNote = '连接中断，请检查网络后点击确认结果'
            if (!target.isPartialContent) {
              target.content = target.statusNote
            }
          }
        }
        scrollToBottom()
      },
    },
  )
}

function handleStopGenerating(): void {
  const ctx = activeStreamCtx
  if (!ctx) {
    // 同步兜底请求进行中点击停止：切换视图代次并在可识别请求上执行取消
    if (!sending.value) return
    viewGeneration += 1
    sending.value = false
    const pendingMsg = [...messages.value].reverse().find((m) => m.status === 'PENDING')
    if (pendingMsg) {
      pendingMsg.status = 'CANCELLED'
      pendingMsg.statusNote = '已停止生成，以上内容不完整'
      pendingMsg.disclaimer = CONSULT_DEFAULT_DISCLAIMER
      pendingMsg.content = '已停止生成，您可以点击下方重新生成或继续提问。'
      const payload = retryPayloadMap.value[pendingMsg.id]
      if (payload) {
        void notifyServerCancel(payload)
      }
    }
    return
  }

  ctx.userCancelled = true
  flushDeltaBuffer(ctx, true)
  clearConfirmTimer()
  const handle = ctx.handle
  ctx.handle = null
  activeStreamCtx = null
  sending.value = false
  handle?.abort()

  const payload = retryPayloadMap.value[ctx.aiMsgId]
  const aiTarget = messages.value.find((m) => m.id === ctx.aiMsgId)
  if (aiTarget) {
    aiTarget.status = 'CANCELLED'
    aiTarget.statusNote = '已停止生成，以上内容不完整'
    aiTarget.disclaimer = CONSULT_DEFAULT_DISCLAIMER
    if (!ctx.receivedFirstDelta) {
      aiTarget.isPartialContent = false
      aiTarget.content = '已停止生成，您可以点击下方重新生成或继续提问。'
    } else {
      aiTarget.isPartialContent = true
    }
  }
  scrollToBottom()

  if (payload) {
    void notifyServerCancel(payload)
  }
}

async function notifyServerCancel(payload: LocalRetryPayload): Promise<void> {
  const cancelGen = viewGeneration
  try {
    const res = await cancelConsultAsk(payload.clientRequestId)
    if (cancelGen !== viewGeneration) return
    payload.hasServerRecord = true
    if (res.status === 'COMPLETED') {
      // 取消与落库竞争且落库先完成：按原请求标识回放完整结果
      await executeAsk(payload.aiMsgId, false, true)
      return
    }
    removePendingSnapshot(payload.clientRequestId)
  } catch {
    // 取消发生在 meta 之前时服务端尚未建记录，保持本地已停止态即可
    if (!payload.hasServerRecord) {
      removePendingSnapshot(payload.clientRequestId)
    }
  }
}

function retryFailedOrCancelled(aiMsgId: number): void {
  const payload = retryPayloadMap.value[aiMsgId]
  if (!payload || sending.value) return
  void executeAsk(aiMsgId, payload.hasServerRecord, false)
}

function confirmStreamResult(aiMsgId: number): void {
  const payload = retryPayloadMap.value[aiMsgId]
  if (!payload || sending.value) return
  void executeAsk(aiMsgId, false, true)
}

async function cancelPendingConfirm(aiMsgId: number): Promise<void> {
  clearConfirmTimer()
  const payload = retryPayloadMap.value[aiMsgId]
  const aiTarget = messages.value.find((m) => m.id === aiMsgId)
  if (aiTarget) {
    aiTarget.status = 'CANCELLED'
    aiTarget.statusNote = '已停止生成，以上内容不完整'
    aiTarget.disclaimer = CONSULT_DEFAULT_DISCLAIMER
    if (!aiTarget.isPartialContent) {
      aiTarget.content = '已停止生成，您可以点击下方重新生成或继续提问。'
    }
  }
  if (payload) {
    await notifyServerCancel(payload)
  }
}

async function confirmUnresolvedSnapshot(): Promise<void> {
  const snap = unresolvedSnapshot.value
  if (!snap || confirmingSnapshot.value || sending.value) return
  confirmingSnapshot.value = true
  try {
    const tempAiId = -localSeq++
    const nowStr = new Date().toISOString().replace('T', ' ').slice(0, 19)
    messages.value.push({
      id: tempAiId,
      sessionId: snap.resolvedSessionId,
      role: 'ASSISTANT',
      content: '正在向服务端确认结果…',
      statusNote: '正在向服务端确认结果…',
      replyType: null,
      attachments: [],
      summaryCard: null,
      urgentNotice: '',
      disclaimer: CONSULT_DEFAULT_DISCLAIMER,
      status: 'PENDING_CONFIRM',
      isPartialContent: false,
      quickReplies: [],
      createdAt: nowStr,
    })
    retryPayloadMap.value[tempAiId] = {
      userMsgId: snap.userMessageId,
      aiMsgId: tempAiId,
      sessionId: snap.originalSessionId,
      resolvedSessionId: snap.resolvedSessionId,
      sessionType: snap.sessionType,
      question: snap.question,
      attachedDocIds: snap.attachedDocIds,
      attachedFileIds: snap.attachedFileIds,
      clientRequestId: snap.clientRequestId,
      hasServerRecord: true,
    }
    unresolvedSnapshot.value = null
    scrollToBottom(true)
    await executeAsk(tempAiId, false, true)
  } finally {
    confirmingSnapshot.value = false
  }
}

function dismissUnresolvedSnapshot(): void {
  if (unresolvedSnapshot.value) {
    removePendingSnapshot(unresolvedSnapshot.value.clientRequestId)
  }
}
</script>

<template>
  <view class="page-shell chat-shell" @click="showUploadMenu = false">
    <!-- 顶部问一问导航栏 -->
    <AppNavBar title="问一问">
      <template #left>
        <view class="nav-left-group">
          <button
            class="btn-reset nav-grid-btn"
            aria-label="打开健康数据与历史记录"
            @click.stop="showSessionDrawer = true"
          >
            <image class="nav-grid-img" :src="ICON_NAV_GRID" mode="aspectFit" />
          </button>
          <!-- 微信小程序端将操作入口放在左侧，右侧留白给原生胶囊按钮 -->
          <template v-if="hasCapsule">
            <button class="btn-reset nav-mine-pill" aria-label="我的" @click.stop="goMine">
              <image class="nav-mine-icon" :src="ICON_NAV_USER" mode="aspectFit" />
              <text class="nav-mine-label">我的</text>
              <view v-if="appStore.hasUnreadWarning" class="nav-mine-pill-dot" />
            </button>
            <button
              v-if="isConversationView"
              class="btn-reset nav-new-btn"
              aria-label="开启新对话"
              @click.stop="resetToNewChat"
            >
              <image class="nav-new-img" :src="ICON_NEW_CHAT" mode="aspectFit" />
            </button>
          </template>
        </view>
      </template>
      <template #right>
        <view v-if="!hasCapsule" class="nav-right-group">
          <button
            v-if="isConversationView"
            class="btn-reset nav-new-btn"
            aria-label="开启新对话"
            @click="resetToNewChat"
          >
            <image class="nav-new-img" :src="ICON_NEW_CHAT" mode="aspectFit" />
          </button>
          <button class="btn-reset nav-mine-btn" @click="goMine">
            <text>我的</text>
            <view v-if="appStore.hasUnreadWarning" class="nav-mine-dot" />
          </button>
        </view>
      </template>
    </AppNavBar>

    <!-- 淡黄色血压预警横幅（仅当存在有效预警数据时展示） -->
    <view v-if="homeData?.warningText" class="warning-banner" @click="handleWarningBanner">
      <text class="warning-banner-text">{{ homeData.warningText }}</text>
      <image class="warning-banner-arrow" :src="ICON_ARROW_RIGHT_ORANGE" mode="aspectFit" />
    </view>

    <!-- 主内容滚动区 -->
    <scroll-view
      scroll-y
      class="chat-scroll"
      :scroll-into-view="scrollTargetId"
      :scroll-with-animation="!sending"
      @scroll="handleChatScroll"
      @scrolltolower="handleScrollToLower"
    >
      <PageState v-if="loading" status="loading" message="正在准备健康参考内容..." />
      <PageState
        v-else-if="loadError"
        status="error"
        message="获取每日健康小常识失败"
        @retry="fetchHomeData"
      />
      <template v-else-if="homeData">
        <!-- 每日药物小常识卡片（1:1 原型样式） -->
        <view class="tip-card">
          <view class="tip-card-header">
            <image class="tip-bulb-img" :src="ICON_BULB_YELLOW" mode="aspectFit" />
            <text class="tip-card-label">每日药物小常识</text>
          </view>
          <view class="tip-card-title">{{ homeData.dailyTip.title }}</view>
          <view class="tip-card-desc">{{ homeData.dailyTip.content }}</view>
        </view>

        <!-- 首页欢迎态：你可以这样问 + 免责声明条 -->
        <template v-if="!isConversationView">
          <view v-if="homeData.quickPrompts.length > 0" class="suggest-section">
            <view class="suggest-title">你可以这样问</view>
            <view class="suggest-list">
              <button
                v-for="prompt in homeData.quickPrompts"
                :key="prompt"
                class="btn-reset suggest-pill"
                @click="handlePromptClick(prompt)"
              >
                {{ prompt }}
              </button>
            </view>
          </view>

          <DisclaimerBar />
        </template>

        <!-- 多轮对话流态（原型 State 14） -->
        <view v-else class="chat-messages">
          <PageState v-if="loadingMessages" status="loading" message="正在加载历史对话..." />

          <!-- 症状分析引导气泡（点击症状分析进入或对话为空时展示） -->
          <view v-if="showSymptomIntro" class="msg-row">
            <view class="ai-avatar">AI</view>
            <view class="ai-bubble">
              <view>
                您好！我是您的 AI 健康助手。请描述您的不适症状、持续时间或体温变化，我会结合健康科普与您授权的资料为您提供参考建议。
              </view>
              <view class="symptom-tags">
                <button
                  v-for="tag in COMMON_SYMPTOM_TAGS"
                  :key="tag"
                  class="btn-reset symptom-tag"
                  @click="handleSymptomTagClick(tag)"
                >
                  {{ tag }}
                </button>
              </view>
            </view>
          </view>

          <!-- 按角色与时间顺序展示完整消息 -->
          <template v-for="(msg, msgIdx) in messages" :key="msg.id">
            <!-- 用户提问消息 -->
            <view v-if="msg.role === 'USER'" class="msg-row user">
              <view class="user-msg-col">
                <view v-if="msg.attachments.length > 0" class="msg-attach-list">
                  <view
                    v-for="(att, idx) in msg.attachments"
                    :key="`${msg.id}-att-${idx}`"
                    class="msg-attach-chip"
                  >
                    <image class="msg-attach-icon" :src="ICON_DOC_FILE" mode="aspectFit" />
                    <text class="msg-attach-text">{{ att.title }}</text>
                  </view>
                </view>
                <view class="user-bubble">{{ msg.content }}</view>
              </view>
            </view>

            <!-- AI 回复消息 -->
            <view v-else class="msg-row">
              <view class="ai-avatar">AI</view>
              <view class="ai-msg-col">
                <!-- 思考中占位（展示真实阶段进度与独立免责提示） -->
                <template v-if="msg.status === 'PENDING'">
                  <view class="ai-bubble thinking-bubble">
                    <view class="thinking-dots">
                      <view class="dot" />
                      <view class="dot" />
                      <view class="dot" />
                    </view>
                    <text>{{ msg.stageLabel || msg.content }}</text>
                  </view>
                  <view class="msg-disclaimer">
                    {{ msg.disclaimer || CONSULT_DEFAULT_DISCLAIMER }}
                  </view>
                </template>

                <!-- 流式正文生成中 -->
                <template v-else-if="msg.status === 'STREAMING'">
                  <view class="ai-bubble">
                    <ConsultMarkdownText :content="msg.content" :streaming="true" />
                  </view>
                  <view class="msg-disclaimer">
                    {{ msg.disclaimer || CONSULT_DEFAULT_DISCLAIMER }}
                  </view>
                </template>

                <!-- 连接中断：结果待确认 -->
                <template v-else-if="msg.status === 'PENDING_CONFIRM'">
                  <view v-if="msg.isPartialContent && msg.content" class="ai-bubble">
                    <ConsultMarkdownText :content="msg.content" />
                  </view>
                  <view class="status-note-card confirm">
                    <text class="status-note-text">
                      {{ msg.statusNote || '连接中断，正在确认结果…' }}
                    </text>
                    <view v-if="retryPayloadMap[msg.id]" class="status-note-actions">
                      <button
                        class="btn-reset retry-msg-btn"
                        :disabled="sending"
                        @click="confirmStreamResult(msg.id)"
                      >
                        确认结果
                      </button>
                      <button
                        class="btn-reset stop-confirm-btn"
                        :disabled="sending"
                        @click="cancelPendingConfirm(msg.id)"
                      >
                        停止生成
                      </button>
                    </view>
                  </view>
                  <view class="msg-disclaimer">
                    {{ msg.disclaimer || CONSULT_DEFAULT_DISCLAIMER }}
                  </view>
                </template>

                <!-- 用户主动停止：保留局部正文但不作为已保存成功回复 -->
                <template v-else-if="msg.status === 'CANCELLED'">
                  <view v-if="msg.isPartialContent && msg.content" class="ai-bubble">
                    <ConsultMarkdownText :content="msg.content" />
                  </view>
                  <view class="status-note-card cancelled">
                    <text class="status-note-text">
                      {{ msg.statusNote || '已停止生成，以上内容不完整' }}
                    </text>
                    <button
                      v-if="retryPayloadMap[msg.id]"
                      class="btn-reset retry-msg-btn"
                      :disabled="sending"
                      @click="retryFailedOrCancelled(msg.id)"
                    >
                      重新生成
                    </button>
                  </view>
                  <view class="msg-disclaimer">
                    {{ msg.disclaimer || CONSULT_DEFAULT_DISCLAIMER }}
                  </view>
                </template>

                <!-- 失败或超时重试态 -->
                <template v-else-if="msg.status === 'FAILED' || msg.status === 'TIMEOUT'">
                  <view v-if="msg.isPartialContent && msg.content" class="ai-bubble">
                    <ConsultMarkdownText :content="msg.content" />
                  </view>
                  <view class="ai-bubble error-bubble">
                    <text class="error-bubble-text">{{ msg.statusNote || msg.content }}</text>
                    <button
                      v-if="retryPayloadMap[msg.id]"
                      class="btn-reset retry-msg-btn"
                      :disabled="sending"
                      @click="retryFailedOrCancelled(msg.id)"
                    >
                      重新生成
                    </button>
                  </view>
                  <view v-if="msg.isPartialContent" class="msg-disclaimer">
                    {{ msg.disclaimer || CONSULT_DEFAULT_DISCLAIMER }}
                  </view>
                </template>

                <!-- 成功答复：URGENT 仅展示红色紧急就医提醒卡片，其余类型展示正文气泡 + 按需健康参考分析卡片 + 独立免责声明 -->
                <template v-else>
                  <view v-if="msg.replyType === 'URGENT'" class="urgent-alert-card">
                    <view class="urgent-alert-head">
                      <text class="urgent-alert-badge">紧急就医提醒</text>
                      <button
                        class="btn-reset urgent-hospital-btn"
                        @click="handleSummaryAction('NEARBY_HOSPITAL')"
                      >
                        附近医院
                      </button>
                    </view>
                    <text class="urgent-alert-text">
                      {{ msg.urgentNotice || '检测到急危重症风险信号，请立即前往附近医院急诊或拨打 120 急救！' }}
                    </text>
                  </view>
                  <view v-if="msg.replyType !== 'URGENT'" class="ai-bubble">
                    <ConsultMarkdownText :content="msg.content" />
                  </view>
                  <ConsultSummaryCard
                    v-if="msg.replyType === 'ANALYSIS' && msg.summaryCard"
                    :card="msg.summaryCard"
                    @action="handleSummaryAction"
                  />
                  <view v-if="msg.disclaimer" class="msg-disclaimer">{{ msg.disclaimer }}</view>
                  <view
                    v-if="getDisplayQuickReplies(msg, msgIdx).length > 0"
                    class="quick-reply-section"
                  >
                    <button
                      v-for="replyOption in getDisplayQuickReplies(msg, msgIdx)"
                      :key="replyOption"
                      class="btn-reset quick-reply-chip"
                      :disabled="sending"
                      @click="handleQuickReplyClick(replyOption)"
                    >
                      <text class="quick-reply-text">{{ replyOption }}</text>
                      <text class="quick-reply-arrow">→</text>
                    </button>
                  </view>
                </template>
              </view>
            </view>
          </template>
          <!-- 历史会话重进：发现未确认请求时提示手动核对，不自动重发 -->
          <view v-if="unresolvedSnapshot && !loadingMessages" class="unresolved-confirm-bar">
            <text class="unresolved-confirm-text">检测到该会话有一条提问结果待确认</text>
            <view class="unresolved-confirm-actions">
              <button
                class="btn-reset retry-msg-btn"
                :disabled="sending || confirmingSnapshot"
                @click="confirmUnresolvedSnapshot"
              >
                确认结果
              </button>
              <button class="btn-reset stop-confirm-btn" @click="dismissUnresolvedSnapshot">
                忽略
              </button>
            </view>
          </view>
        </view>
      </template>

      <view id="chatBottomAnchor" class="chat-bottom-anchor" />
    </scroll-view>

    <!-- 底部操作区：上传菜单浮层 + 快捷胶囊 + 附件确认栏 + 输入卡片 -->
    <view class="chat-composer-wrap" @click.stop>
      <!-- State 12：左下角上传菜单浮层 -->
      <view v-if="showUploadMenu" class="upload-menu-popover">
        <button class="btn-reset upload-menu-item" @click="handleChooseImages(['album'])">
          <image class="upload-menu-icon" :src="ICON_MENU_PHOTO" mode="aspectFit" />
          <text>照片</text>
        </button>
        <button class="btn-reset upload-menu-item" @click="handleChooseImages(['camera'])">
          <image class="upload-menu-icon" :src="ICON_MENU_CAMERA" mode="aspectFit" />
          <text>拍照</text>
        </button>
        <button class="btn-reset upload-menu-item" @click="handleChooseDocument">
          <image class="upload-menu-icon" :src="ICON_MENU_FILE" mode="aspectFit" />
          <text>本机文件</text>
        </button>
        <button class="btn-reset upload-menu-item" @click="openLibraryPicker">
          <image class="upload-menu-icon" :src="ICON_MENU_LIBRARY" mode="aspectFit" />
          <text>资料库</text>
        </button>
      </view>

      <!-- 快捷胶囊按钮行 -->
      <view class="quick-pills-row">
        <button
          class="btn-reset quick-pill-btn"
          :class="{ active: sessionMode === 'SYMPTOM_ANALYSIS' }"
          @click="handleQuickPill('symptom')"
        >
          症状分析
        </button>
        <button
          class="btn-reset quick-pill-btn"
          :class="{ active: sessionMode === 'RECORD_ANALYSIS' }"
          @click="handleQuickPill('record')"
        >
          病历分析
        </button>
      </view>

      <!-- 输入卡片 -->
      <view class="composer-card">
        <!-- 分析前透明展示参考资料范围 -->
        <view class="scope-bar" @click="goProfileAuth">
          <text class="scope-text">{{ referenceScopeText }}</text>
          <text class="scope-action">去设置</text>
        </view>

        <!-- State 13：待发送附件栏（支持上传中、成功、失败重试与移除） -->
        <view v-if="pendingAttachments.length > 0" class="composer-attachments">
          <view
            v-for="att in pendingAttachments"
            :key="att.localId"
            class="attachment-chip"
            :class="{ error: att.status === 'error' }"
          >
            <image class="attachment-doc-icon" :src="ICON_DOC_FILE" mode="aspectFit" />
            <text class="attachment-name">{{ att.title }}</text>
            <text v-if="att.status === 'uploading'" class="attachment-status uploading">上传中</text>
            <text v-else-if="att.status === 'done'" class="attachment-status done">已就绪</text>
            <button
              v-else
              class="btn-reset attachment-retry-btn"
              @click="runTempFileUpload(att.localId)"
            >
              重试
            </button>
            <button
              class="btn-reset attachment-del-btn"
              aria-label="移除附件"
              @click="removePendingAttachment(att.localId)"
            >
              <image class="attachment-del-img" :src="ICON_TRASH_GRAY" mode="aspectFit" />
            </button>
          </view>
        </view>

        <!-- 输入主行 -->
        <view class="composer-input-row">
          <button
            class="btn-reset plus-toggle-btn"
            :class="{ open: showUploadMenu }"
            aria-label="展开上传选项"
            @click="toggleUploadMenu"
          >
            <image
              class="plus-img"
              :src="showUploadMenu ? ICON_CLOSE_DARK : ICON_PLUS_BLUE"
              mode="aspectFit"
            />
          </button>

          <view class="composer-input-box">
            <view v-if="voiceInput.panelVisible.value" class="voice-inline-preview">
              <text v-if="questionText.trim()" class="voice-inline-prefix">{{ questionText }} </text>
              <text class="voice-inline-final">{{ voiceInput.finalizedText.value }}</text>
              <text v-if="voiceInput.partialText.value" class="voice-inline-partial">
                {{ voiceInput.partialText.value }}
              </text>
              <text
                v-if="!questionText.trim() && !voiceInput.finalizedText.value && !voiceInput.partialText.value"
                class="voice-inline-placeholder"
              >
                正在聆听语音输入…
              </text>
            </view>
            <input
              v-else
              v-model="questionText"
              class="composer-input"
              type="text"
              :focus="inputFocus"
              placeholder="有什么健康问题吗"
              placeholder-style="color: #C9CDD4;"
              confirm-type="send"
              @blur="inputFocus = false"
              @confirm="handleSend"
            />
          </view>

          <view class="composer-actions">
            <button
              class="btn-reset mic-btn"
              :class="{ recording: voiceInput.panelVisible.value }"
              aria-label="语音输入"
              @click="handleVoiceAction"
            >
              <image class="mic-img" :src="ICON_MIC" mode="aspectFit" />
            </button>
            <button
              v-if="sending && !voiceInput.panelVisible.value"
              class="btn-reset stop-btn"
              aria-label="停止生成"
              @click="handleStopGenerating"
            >
              <view class="stop-square" />
            </button>
            <button
              v-else-if="canSend && !voiceInput.panelVisible.value"
              class="btn-reset send-btn"
              aria-label="发送消息"
              @click="handleSend"
            >
              <image class="send-img" :src="ICON_SEND_WHITE" mode="aspectFit" />
            </button>
          </view>
        </view>

        <!-- 非静默降级明示提示条 -->
        <view v-if="voiceInput.statusNotice.value && !voiceInput.panelVisible.value" class="voice-notice-bar">
          <text class="voice-notice-text">{{ voiceInput.statusNotice.value }}</text>
          <button class="btn-reset voice-notice-close" @click="voiceInput.clearNotice()">关闭</button>
        </view>

        <!-- 流式语音输入面板 -->
        <VoiceInputPanel
          :visible="voiceInput.panelVisible.value"
          :recording="voiceInput.recording.value"
          :transcribing="voiceInput.transcribing.value"
          :formatted-time="voiceInput.formattedTime.value"
          :finalized-text="voiceInput.finalizedText.value"
          :partial-text="voiceInput.partialText.value"
          :degraded-mode="voiceInput.degradedMode.value"
          @cancel="voiceInput.cancelVoiceInput()"
          @finish="voiceInput.finishVoiceInput()"
        />
      </view>
      <view class="safe-bottom-spacer" />
    </view>

    <!-- 左侧历史会话与实时数据抽屉 -->
    <ConsultSessionDrawer
      :visible="showSessionDrawer"
      :active-session-id="activeSessionId"
      @close="showSessionDrawer = false"
      @new-chat="resetToNewChat"
      @select-session="loadHistorySession"
      @deleted-session="handleSessionDeleted"
    />

    <!-- 健康资料库选择器 -->
    <ConsultLibraryPicker
      :visible="showLibraryPicker"
      :selected-doc-ids="selectedLibraryDocIds"
      :max-total="MAX_ATTACHMENTS"
      :current-other-count="pendingAttachments.filter((i) => i.kind === 'UPLOAD_FILE').length"
      @close="showLibraryPicker = false"
      @confirm="handleLibraryConfirm"
    />
  </view>
</template>

<style lang="scss" scoped>
.chat-shell {
  height: 100vh;
  background-color: var(--bg-page);
}

.nav-grid-btn {
  width: 28px;
  height: 28px;
  padding: 4px;
  border-radius: 6px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.nav-grid-img {
  width: 20px;
  height: 20px;
}

.nav-left-group,
.nav-right-group {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.nav-new-btn {
  width: 26px;
  height: 26px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.nav-new-img {
  width: 18px;
  height: 18px;
}

.nav-mine-pill {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 3px;
  height: 28px;
  padding: 0 9px 0 7px;
  border-radius: 999px;
  background-color: #F2F3F5;
  border: 1px solid rgba(29, 33, 41, 0.06);
  flex-shrink: 0;
  white-space: nowrap;
  line-height: 1;
}

.nav-mine-pill:active {
  background-color: #E5E6EB;
}

.nav-mine-icon {
  width: 13px;
  height: 13px;
  flex-shrink: 0;
}

.nav-mine-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--text-1);
  line-height: 1;
}

.nav-mine-pill-dot {
  position: absolute;
  top: -1px;
  right: -1px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background-color: #FF7D00;
  border: 1.5px solid #FFFFFF;
  box-sizing: border-box;
}

.nav-mine-btn {
  position: relative;
  font-size: 16px;
  font-weight: 400;
  color: var(--text-1);
  padding: 4px 8px 4px 4px;
  white-space: nowrap;
  flex-shrink: 0;
}

.nav-mine-dot {
  position: absolute;
  top: 2px;
  right: 0;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background-color: #FF7D00;
}

.warning-banner {
  flex: none;
  height: 38px;
  padding: 0 14px 0 16px;
  background-color: #FFF7E8;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.warning-banner-text {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  color: #C96A00;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.warning-banner-arrow {
  flex: none;
  width: 14px;
  height: 14px;
}

.chat-scroll {
  flex: 1;
  min-height: 0;
  padding: 14px 16px 16px;
  box-sizing: border-box;
}

/* 每日药物小常识卡片 */
.tip-card {
  background-color: #FFFFFF;
  border-radius: 12px;
  padding: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.025);
  margin-bottom: 18px;
}

.tip-card-header {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
}

.tip-bulb-img {
  width: 18px;
  height: 18px;
}

.tip-card-label {
  font-size: 15px;
  color: #C96A00;
}

.tip-card-title {
  font-size: 16px;
  font-weight: 500;
  color: var(--text-1);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  margin-bottom: 8px;
}

.tip-card-desc {
  font-size: 14px;
  line-height: 1.55;
  color: #4E5969;
}

/* 你可以这样问引导区 */
.suggest-section {
  margin-bottom: 18px;
}

.suggest-title {
  font-size: 14px;
  color: var(--text-1);
  margin-bottom: 12px;
}

.suggest-list {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
}

.suggest-pill {
  display: inline-flex;
  align-items: center;
  padding: 10px 18px;
  background-color: #FFFFFF;
  border-radius: 999px;
  font-size: 14px;
  color: #4E5969;
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.02);
  text-align: left;
}

/* 多轮对话流 */
.chat-messages {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding-bottom: 12px;
}

.msg-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.msg-row.user {
  justify-content: flex-end;
}

.ai-avatar {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background-color: #C9CDD4;
  color: #FFFFFF;
  font-size: 13px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-top: 2px;
}

.ai-msg-col {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.ai-bubble {
  background-color: #FFFFFF;
  border-radius: 12px;
  padding: 13px 15px;
  font-size: 14px;
  line-height: 1.55;
  color: var(--text-1);
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.025);
  word-break: break-word;
  white-space: pre-wrap;
}

.urgent-alert-card {
  background-color: #FFF2F0;
  border: 1px solid #FFCCC7;
  border-radius: 12px;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.urgent-alert-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.urgent-alert-badge {
  padding: 2px 8px;
  border-radius: 4px;
  background-color: #F53F3F;
  color: #FFFFFF;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.4;
}

.urgent-hospital-btn {
  padding: 4px 10px;
  border-radius: 999px;
  background-color: #FFFFFF;
  border: 1px solid #FFCCC7;
  color: #CF1322;
  font-size: 12px;
  font-weight: 500;
}

.urgent-alert-text {
  font-size: 13px;
  line-height: 1.5;
  color: #CF1322;
  font-weight: 500;
}

.msg-disclaimer {
  font-size: 11.5px;
  line-height: 1.45;
  color: #86909C;
  padding: 0 4px;
}

.quick-reply-section {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  margin-top: 2px;
}

.quick-reply-chip {
  max-width: 100%;
  display: inline-flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 8px 12px;
  border-radius: 12px;
  background-color: #FFFFFF;
  border: 1px solid #D6E4FF;
  color: #165DFF;
  font-size: 13px;
  line-height: 1.4;
  text-align: left;
  box-shadow: 0 1px 4px rgba(22, 93, 255, 0.06);
}

.quick-reply-chip:active {
  background-color: #F0F5FF;
}

.quick-reply-text {
  word-break: break-word;
}

.quick-reply-arrow {
  flex-shrink: 0;
  font-size: 12px;
  color: #6B94FF;
}

.thinking-bubble {
  display: flex;
  align-items: center;
  gap: 8px;
  color: #4E5969;
}

.thinking-dots {
  display: flex;
  align-items: center;
  gap: 4px;
}

.dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background-color: #165DFF;
  animation: dotPulse 1.2s infinite ease-in-out;
}

.dot:nth-child(2) {
  animation-delay: 0.2s;
}

.dot:nth-child(3) {
  animation-delay: 0.4s;
}

@keyframes dotPulse {
  0%,
  80%,
  100% {
    opacity: 0.25;
  }
  40% {
    opacity: 1;
  }
}

.error-bubble {
  border: 1px solid #FFCCC7;
  background-color: #FFF2F0;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
}

.error-bubble-text {
  font-size: 13.5px;
  color: #CF1322;
}

.retry-msg-btn {
  padding: 5px 12px;
  border-radius: 999px;
  background-color: #165DFF;
  color: #FFFFFF;
  font-size: 12.5px;
}

.user-msg-col {
  max-width: 82%;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
}

.msg-attach-list {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 6px;
}

.msg-attach-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 10px;
  border-radius: 8px;
  background-color: #FFFFFF;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04);
}

.msg-attach-icon {
  width: 13px;
  height: 13px;
  flex: none;
}

.msg-attach-text {
  font-size: 12px;
  color: #4E5969;
  max-width: 180px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.user-bubble {
  background-color: #165DFF;
  color: #FFFFFF;
  border-radius: 12px;
  padding: 11px 16px;
  font-size: 14px;
  line-height: 1.5;
  box-shadow: 0 2px 8px rgba(22, 93, 255, 0.18);
  word-break: break-word;
}

.symptom-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.symptom-tag {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 4px 12px;
  border-radius: 999px;
  background-color: #DDF7E3;
  color: #00A83C;
  font-size: 13px;
}

.chat-bottom-anchor {
  height: 8px;
}

/* 底部输入与浮层区 */
.chat-composer-wrap {
  flex: none;
  position: relative;
  padding: 4px 16px 0;
  background-color: var(--bg-page);
  z-index: 25;
}

.upload-menu-popover {
  position: absolute;
  left: 16px;
  bottom: 100%;
  margin-bottom: -36px;
  width: 124px;
  background-color: #FFFFFF;
  border-radius: 10px;
  box-shadow: 0 4px 18px rgba(0, 0, 0, 0.12);
  padding: 2px 0;
  display: flex;
  flex-direction: column;
  z-index: 35;
}

.upload-menu-item {
  height: 44px;
  padding: 0 12px;
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 14px;
  color: var(--text-1);
}

.upload-menu-item + .upload-menu-item {
  border-top: 1px solid #F2F3F5;
}

.upload-menu-icon {
  width: 18px;
  height: 18px;
  flex: none;
}

.quick-pills-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}

.quick-pill-btn {
  height: 36px;
  padding: 0 18px;
  border-radius: 999px;
  background-color: #E8F1FF;
  color: #165DFF;
  font-size: 14px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.quick-pill-btn.active {
  background-color: #165DFF;
  color: #FFFFFF;
}

.composer-card {
  background-color: #FFFFFF;
  border-radius: 14px;
  padding: 8px 12px 10px;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.035);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.scope-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 8px;
  border-radius: 6px;
  background-color: #F7F8FA;
}

.scope-text {
  flex: 1;
  min-width: 0;
  font-size: 11.5px;
  color: #4E5969;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.scope-action {
  flex: none;
  font-size: 11.5px;
  color: #165DFF;
}

.composer-attachments {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.attachment-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  padding: 5px 8px 5px 10px;
  background-color: #F2F3F5;
  border-radius: 8px;
}

.attachment-chip.error {
  background-color: #FFF2F0;
}

.attachment-doc-icon {
  width: 14px;
  height: 14px;
  flex: none;
}

.attachment-name {
  max-width: 140px;
  font-size: 12.5px;
  color: var(--text-1);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.attachment-status {
  font-size: 11px;
  flex: none;
}

.attachment-status.uploading {
  color: #165DFF;
}

.attachment-status.done {
  color: #00B42A;
}

.attachment-retry-btn {
  font-size: 11.5px;
  color: #F53F3F;
  padding: 0 4px;
}

.attachment-del-btn {
  padding: 2px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.attachment-del-img {
  width: 14px;
  height: 14px;
}

.composer-input-row {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 32px;
}

.plus-toggle-btn {
  flex: none;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background-color: #E8F3FF;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.plus-toggle-btn.open {
  background-color: #7AA8FF;
}

.plus-img {
  width: 14px;
  height: 14px;
}

.composer-input-box {
  flex: 1;
  min-width: 0;
}

.composer-input {
  width: 100%;
  font-size: 15px;
  color: var(--text-1);
  line-height: 22px;
}

.composer-actions {
  flex: none;
  display: flex;
  align-items: center;
  gap: 10px;
}

.mic-btn {
  padding: 2px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.mic-img {
  width: 20px;
  height: 20px;
}

.send-btn {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background-color: #165DFF;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.stop-btn {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background-color: #334155;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.stop-square {
  width: 10px;
  height: 10px;
  border-radius: 2px;
  background-color: #FFFFFF;
}

.status-note-card {
  border-radius: 10px;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
}

.status-note-card.confirm {
  background-color: #F2F7FF;
  border: 1px solid #C9E1FF;
}

.status-note-card.cancelled {
  background-color: #FFF7E8;
  border: 1px solid #FFE4BA;
}

.status-note-text {
  font-size: 13px;
  line-height: 1.45;
  color: #4E5969;
}

.status-note-actions,
.unresolved-confirm-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.stop-confirm-btn {
  padding: 5px 12px;
  border-radius: 999px;
  background-color: #F2F3F5;
  color: #4E5969;
  font-size: 12.5px;
}

.unresolved-confirm-bar {
  background-color: #F2F7FF;
  border: 1px solid #C9E1FF;
  border-radius: 10px;
  padding: 10px 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.unresolved-confirm-text {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: #1D2129;
}

.send-img {
  width: 15px;
  height: 15px;
}

.mic-btn.recording {
  border-radius: 50%;
  background-color: #E8F3FF;
}

.voice-inline-preview {
  min-height: 22px;
  font-size: 14.5px;
  line-height: 22px;
  word-break: break-all;
}

.voice-inline-prefix,
.voice-inline-final {
  color: var(--text-1);
}

.voice-inline-partial {
  color: #86909C;
  border-bottom: 1px dashed #94A3B8;
}

.voice-inline-placeholder {
  color: #B9BEC7;
}

.voice-notice-bar {
  margin-top: 8px;
  padding: 5px 10px;
  border-radius: 8px;
  background-color: #FFF7E8;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.voice-notice-text {
  font-size: 11.5px;
  color: #C96A00;
}

.voice-notice-close {
  font-size: 11.5px;
  color: #86909C;
  flex: none;
}
</style>
