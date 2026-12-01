<script setup lang="ts">
import { computed, ref } from 'vue'
import { createHealthDoc, uploadLibraryFile } from '@/api/library'
import AppNavBar from '@/components/AppNavBar.vue'
import type { HealthDocType, HealthFileVO } from '@/types/library'
import { formatFileSize, getDocTypeLabel, HEALTH_DOC_TYPE_OPTIONS } from '@/types/library'
import {
  ICON_ARROW_RIGHT_GRAY,
  ICON_DOC_FILE,
  ICON_NAV_CLOSE,
  ICON_UPLOAD_ALBUM,
  ICON_UPLOAD_CAMERA,
  ICON_UPLOAD_FOLDER,
  ICON_UPLOAD_PLUS_GRAY,
} from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '添加资料库',
  },
})

interface PendingAttachment {
  localId: number
  filePath: string
  fileName: string
  fileSize: number
  status: 'uploading' | 'done' | 'error'
  errorMsg: string
  uploaded?: HealthFileVO
}

const MAX_FILES = 9
const MAX_FILE_BYTES = 10 * 1024 * 1024
const ALLOWED_EXTENSIONS = new Set(['pdf', 'jpg', 'jpeg', 'png'])

let localSeq = 1
const attachments = ref<PendingAttachment[]>([])
const title = ref<string>('')
const selectedDocType = ref<HealthDocType | ''>('')
const visitDate = ref<string>('')
const remark = ref<string>('')
const saving = ref<boolean>(false)

// 底部来源抽屉、类型滚轮、日期滚轮状态
const showUploadSheet = ref<boolean>(false)
const showTypePicker = ref<boolean>(false)
const typePickerIndex = ref<number[]>([0])

const today = new Date()
const currentYear = today.getFullYear()
const currentMonth = today.getMonth() + 1
const currentDay = today.getDate()
const yearOptions = Array.from({ length: currentYear - 1900 + 1 }, (_, idx) => 1900 + idx)
const showDatePicker = ref<boolean>(false)
const datePickerIndex = ref<number[]>([yearOptions.length - 1, currentMonth - 1, currentDay - 1])

const draftYear = computed(() => yearOptions[datePickerIndex.value[0] ?? yearOptions.length - 1] ?? currentYear)
const monthOptions = computed(() => {
  const maxM = draftYear.value === currentYear ? currentMonth : 12
  return Array.from({ length: maxM }, (_, idx) => idx + 1)
})
const draftMonth = computed(() => {
  const mIdx = Math.min(datePickerIndex.value[1] ?? 0, monthOptions.value.length - 1)
  return monthOptions.value[mIdx] ?? 1
})
const dayOptions = computed(() => {
  const daysInMonth = new Date(draftYear.value, draftMonth.value, 0).getDate()
  const maxD = draftYear.value === currentYear && draftMonth.value === currentMonth ? Math.min(daysInMonth, currentDay) : daysInMonth
  return Array.from({ length: maxD }, (_, idx) => idx + 1)
})

const selectedTypeLabel = computed(() => {
  return selectedDocType.value ? getDocTypeLabel(selectedDocType.value) : '请选择资料类型'
})

const formattedVisitDate = computed(() => {
  if (!visitDate.value) return '请选择就诊日期'
  const [y, m, d] = visitDate.value.split('-')
  return `${y}年${Number(m)}月${Number(d)}日`
})

const hasUploading = computed(() => attachments.value.some((item) => item.status === 'uploading'))
const hasFailed = computed(() => attachments.value.some((item) => item.status === 'error'))
const uploadedFileIds = computed(() =>
  attachments.value
    .filter((item): item is PendingAttachment & { uploaded: HealthFileVO } => item.status === 'done' && Boolean(item.uploaded))
    .map((item) => item.uploaded.fileId),
)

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

function openUploadSheet(): void {
  if (attachments.value.length >= MAX_FILES) {
    uni.showToast({ title: `最多可上传 ${MAX_FILES} 个附件`, icon: 'none' })
    return
  }
  showUploadSheet.value = true
}

function closeUploadSheet(): void {
  showUploadSheet.value = false
}

async function enqueueAndUpload(filePath: string, fileName: string, fileSize: number): Promise<void> {
  if (attachments.value.length >= MAX_FILES) {
    uni.showToast({ title: `最多可上传 ${MAX_FILES} 个附件`, icon: 'none' })
    return
  }
  const item: PendingAttachment = {
    localId: localSeq++,
    filePath,
    fileName,
    fileSize,
    status: 'uploading',
    errorMsg: '',
  }
  attachments.value.push(item)
  await runUploadForItem(item.localId)
}

async function runUploadForItem(localId: number): Promise<void> {
  const target = attachments.value.find((item) => item.localId === localId)
  if (!target) return
  target.status = 'uploading'
  target.errorMsg = ''
  try {
    const uploaded = await uploadLibraryFile(target.filePath, target.fileName)
    target.status = 'done'
    target.uploaded = uploaded
  } catch (err) {
    target.status = 'error'
    target.errorMsg = err instanceof Error ? err.message : '上传失败，请重试'
  }
}

function retryAttachment(localId: number): void {
  void runUploadForItem(localId)
}

function removeAttachment(localId: number): void {
  attachments.value = attachments.value.filter((item) => item.localId !== localId)
}

function handleChooseImages(sourceType: ('album' | 'camera')[]): void {
  closeUploadSheet()
  const remaining = MAX_FILES - attachments.value.length
  if (remaining <= 0) return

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
        void enqueueAndUpload(filePath, rawName, rawSize)
      })
    },
    fail() {
      uni.showToast({ title: '已取消选择图片', icon: 'none' })
    },
  })
}

function handleChooseDocument(): void {
  closeUploadSheet()
  const remaining = MAX_FILES - attachments.value.length
  if (remaining <= 0) return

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
        void enqueueAndUpload(file.path, file.name, file.size)
      })
    },
    fail() {
      uni.showToast({ title: '已取消选择文件', icon: 'none' })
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
        void enqueueAndUpload(filePath, fileName, fileSize)
      })
    },
    fail() {
      uni.showToast({ title: '已取消选择文件', icon: 'none' })
    },
  })
  // #endif
}

function openTypePicker(): void {
  const idx = selectedDocType.value
    ? HEALTH_DOC_TYPE_OPTIONS.findIndex((item) => item.value === selectedDocType.value)
    : 0
  typePickerIndex.value = [idx >= 0 ? idx : 0]
  showTypePicker.value = true
}

function handleTypePickerChange(event: { detail: { value: number[] } }): void {
  typePickerIndex.value = event.detail.value
}

function confirmTypePicker(): void {
  const idx = typePickerIndex.value[0] ?? 0
  const chosen = HEALTH_DOC_TYPE_OPTIONS[idx] ?? HEALTH_DOC_TYPE_OPTIONS[0]
  selectedDocType.value = chosen.value
  showTypePicker.value = false
}

function openDatePicker(): void {
  if (visitDate.value) {
    const [yStr, mStr, dStr] = visitDate.value.split('-')
    const yIdx = Math.max(0, yearOptions.indexOf(Number(yStr)))
    const mIdx = Math.max(0, Number(mStr) - 1)
    const dIdx = Math.max(0, Number(dStr) - 1)
    datePickerIndex.value = [yIdx, mIdx, dIdx]
  } else {
    datePickerIndex.value = [yearOptions.length - 1, currentMonth - 1, currentDay - 1]
  }
  showDatePicker.value = true
}

function handleDatePickerChange(event: { detail: { value: number[] } }): void {
  const [rawY, rawM, rawD] = event.detail.value
  const yIdx = Math.max(0, Math.min(yearOptions.length - 1, rawY ?? 0))
  const chosenYear = yearOptions[yIdx] ?? currentYear
  const maxM = chosenYear === currentYear ? currentMonth : 12
  const mIdx = Math.max(0, Math.min(maxM - 1, rawM ?? 0))
  const chosenMonth = mIdx + 1
  const daysInMonth = new Date(chosenYear, chosenMonth, 0).getDate()
  const maxD = chosenYear === currentYear && chosenMonth === currentMonth ? Math.min(daysInMonth, currentDay) : daysInMonth
  const dIdx = Math.max(0, Math.min(maxD - 1, rawD ?? 0))
  datePickerIndex.value = [yIdx, mIdx, dIdx]
}

function confirmDatePicker(): void {
  const y = draftYear.value
  const m = String(draftMonth.value).padStart(2, '0')
  const dIdx = Math.min(datePickerIndex.value[2] ?? 0, dayOptions.value.length - 1)
  const d = String(dayOptions.value[dIdx] ?? 1).padStart(2, '0')
  visitDate.value = `${y}-${m}-${d}`
  showDatePicker.value = false
}

async function handleSubmit(): Promise<void> {
  if (saving.value) return
  if (hasUploading.value) {
    uni.showToast({ title: '仍有文件正在上传中，请稍候', icon: 'none' })
    return
  }
  if (hasFailed.value) {
    uni.showToast({ title: '存在上传失败的文件，请重试或移除后再提交', icon: 'none' })
    return
  }
  if (uploadedFileIds.value.length === 0) {
    uni.showToast({ title: '请至少上传一个资料文档或图片', icon: 'none' })
    return
  }
  if (!selectedDocType.value) {
    uni.showToast({ title: '请选择资料库类型', icon: 'none' })
    return
  }
  if (!visitDate.value) {
    uni.showToast({ title: '请选择就诊日期', icon: 'none' })
    return
  }

  saving.value = true
  try {
    await createHealthDoc({
      docType: selectedDocType.value,
      visitDate: visitDate.value,
      title: title.value.trim() || undefined,
      remark: remark.value.trim() || undefined,
      fileIds: uploadedFileIds.value,
    })
    uni.showToast({ title: '资料上传成功', icon: 'success' })
    setTimeout(() => {
      uni.navigateBack()
    }, 350)
  } catch {
    // 错误提示已由 http.ts 处理
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <view class="page-shell create-page">
    <AppNavBar title="添加资料库" :show-back="true" />

    <scroll-view scroll-y class="lib-form-scroll">
      <!-- 上传文档区块（1:1 复刻原型 36） -->
      <view class="lib-upload-section">
        <view class="lib-upload-header">
          <view class="lib-upload-title-row">
            <text class="lib-upload-title">上传文档</text>
            <text class="lib-upload-count">{{ attachments.length }}/{{ MAX_FILES }}</text>
          </view>
          <view class="lib-upload-sub">支持 PDF、JPG、PNG 文件类型，单文件不超过 10MB</view>
        </view>

        <!-- 空态大号加号框 -->
        <view v-if="attachments.length === 0" class="lib-upload-box" @click="openUploadSheet">
          <image class="upload-plus-icon" :src="ICON_UPLOAD_PLUS_GRAY" mode="aspectFit" />
          <text class="upload-box-hint">点击选择照片、拍照或文件</text>
        </view>

        <!-- 已选文件列表与状态 -->
        <view v-else class="lib-file-list">
          <view v-for="item in attachments" :key="item.localId" class="lib-file-item">
            <image class="lib-file-icon" :src="ICON_DOC_FILE" mode="aspectFit" />
            <view class="lib-file-main">
              <text class="lib-file-name">{{ item.fileName }}</text>
              <view class="lib-file-sub">
                <text v-if="item.status === 'uploading'" class="status-uploading">上传中...</text>
                <text v-else-if="item.status === 'done'" class="status-done">
                  已上传 · {{ formatFileSize(item.uploaded?.fileSize || item.fileSize) }}
                </text>
                <text v-else class="status-error">{{ item.errorMsg || '上传失败' }}</text>
              </view>
            </view>
            <view class="lib-file-ops">
              <button
                v-if="item.status === 'error'"
                class="btn-reset file-op-btn retry"
                @click="retryAttachment(item.localId)"
              >
                重试
              </button>
              <button
                class="btn-reset file-op-btn remove"
                @click="removeAttachment(item.localId)"
              >
                移除
              </button>
            </view>
          </view>

          <button
            v-if="attachments.length < MAX_FILES"
            class="btn-reset lib-add-more-btn"
            @click="openUploadSheet"
          >
            + 继续添加文件
          </button>
        </view>
      </view>

      <!-- 类型与就诊日期选择 -->
      <view class="lib-form-group">
        <view class="lib-form-row" @click="openTypePicker">
          <text class="lib-form-label">资料库类型</text>
          <view class="lib-form-value-wrap">
            <text :class="{ placeholder: !selectedDocType }">{{ selectedTypeLabel }}</text>
            <image class="row-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
          </view>
        </view>

        <view class="lib-form-row" @click="openDatePicker">
          <text class="lib-form-label">就诊日期</text>
          <view class="lib-form-value-wrap">
            <text :class="{ placeholder: !visitDate }">{{ formattedVisitDate }}</text>
            <image class="row-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
          </view>
        </view>
      </view>

      <!-- 资料标题（选填） -->
      <view class="lib-form-input-row">
        <text class="lib-form-label input-label">资料标题</text>
        <input
          v-model="title"
          class="lib-form-input"
          type="text"
          :maxlength="128"
          placeholder="选填，留空将按类型与日期生成"
        />
      </view>

      <!-- 备注输入 -->
      <view class="lib-form-input-row">
        <text class="lib-form-label input-label">备注</text>
        <input
          v-model="remark"
          class="lib-form-input"
          type="text"
          :maxlength="500"
          placeholder="请输入备注"
        />
      </view>

      <view class="safe-bottom-spacer" />
    </scroll-view>

    <!-- 底部提交按钮 -->
    <view class="lib-form-footer">
      <button class="btn btn-primary" :disabled="saving" @click="handleSubmit">
        {{ saving ? '正在保存...' : '上传资料' }}
      </button>
    </view>

    <!-- 底部上传文档来源抽屉（原型 37） -->
    <view v-if="showUploadSheet" class="sheet-mask" @click="closeUploadSheet">
      <view class="upload-sheet" @click.stop>
        <view class="upload-sheet-head">
          <text class="upload-sheet-title">上传文档</text>
          <button class="btn-reset upload-sheet-close" aria-label="关闭" @click="closeUploadSheet">
            <image class="close-icon" :src="ICON_NAV_CLOSE" mode="aspectFit" />
          </button>
        </view>
        <view class="upload-sheet-sub">支持 PDF、JPG、PNG 文件类型，单文件不超过 10MB</view>

        <view class="upload-sheet-grid">
          <button class="btn-reset upload-grid-btn" @click="handleChooseImages(['album'])">
            <image class="grid-icon" :src="ICON_UPLOAD_ALBUM" mode="aspectFit" />
            <text class="grid-label">照片</text>
          </button>
          <button class="btn-reset upload-grid-btn" @click="handleChooseImages(['camera'])">
            <image class="grid-icon" :src="ICON_UPLOAD_CAMERA" mode="aspectFit" />
            <text class="grid-label">拍照</text>
          </button>
          <button class="btn-reset upload-grid-btn" @click="handleChooseDocument">
            <image class="grid-icon" :src="ICON_UPLOAD_FOLDER" mode="aspectFit" />
            <text class="grid-label">文件</text>
          </button>
        </view>
      </view>
    </view>

    <!-- 资料类型底部滚轮选择器（原型 38） -->
    <view v-if="showTypePicker" class="sheet-mask" @click="showTypePicker = false">
      <view class="picker-sheet" @click.stop>
        <view class="picker-header">
          <button class="btn-reset picker-btn" @click="showTypePicker = false">取消</button>
          <text class="picker-title">选择资料库类型</text>
          <button class="btn-reset picker-btn" @click="confirmTypePicker">确定</button>
        </view>
        <picker-view
          class="picker-view"
          indicator-style="height: 44px;"
          :value="typePickerIndex"
          @change="handleTypePickerChange"
        >
          <picker-view-column>
            <view v-for="opt in HEALTH_DOC_TYPE_OPTIONS" :key="opt.value" class="picker-item">
              {{ opt.label }}
            </view>
          </picker-view-column>
        </picker-view>
      </view>
    </view>

    <!-- 就诊日期底部三列滚轮选择器（原型 39，默认定位今日且禁止选择未来日期） -->
    <view v-if="showDatePicker" class="sheet-mask" @click="showDatePicker = false">
      <view class="picker-sheet" @click.stop>
        <view class="picker-header">
          <button class="btn-reset picker-btn" @click="showDatePicker = false">取消</button>
          <text class="picker-title">选择就诊日期</text>
          <button class="btn-reset picker-btn" @click="confirmDatePicker">确定</button>
        </view>
        <picker-view
          class="picker-view"
          indicator-style="height: 44px;"
          :value="datePickerIndex"
          @change="handleDatePickerChange"
        >
          <picker-view-column>
            <view v-for="y in yearOptions" :key="y" class="picker-item">{{ y }}年</view>
          </picker-view-column>
          <picker-view-column>
            <view v-for="m in monthOptions" :key="m" class="picker-item">{{ m }}月</view>
          </picker-view-column>
          <picker-view-column>
            <view v-for="d in dayOptions" :key="d" class="picker-item">{{ d }}日</view>
          </picker-view-column>
        </picker-view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
/* 1:1 复刻 static/css/library-devices.css 新增资料表单样式 */
.create-page {
  height: 100vh;
  background-color: var(--bg-page);
}

.lib-form-scroll {
  flex: 1;
  min-height: 0;
}

.lib-upload-section {
  margin-top: 10px;
  background-color: var(--bg-card);
}

.lib-upload-header {
  padding: 14px 16px 12px;
  border-bottom: 1px solid var(--divider-color);
}

.lib-upload-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.lib-upload-title {
  font-size: 16px;
  color: var(--text-1);
  line-height: 22px;
}

.lib-upload-count {
  font-size: 12px;
  color: var(--text-3);
}

.lib-upload-sub {
  margin-top: 6px;
  font-size: 13px;
  color: var(--text-3);
  line-height: 18px;
}

.lib-upload-box {
  height: 132px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  background-color: var(--bg-card);
}

.upload-plus-icon {
  width: 28px;
  height: 28px;
}

.upload-box-hint {
  font-size: 12px;
  color: var(--text-3);
}

.lib-file-list {
  padding: 12px 16px 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.lib-file-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background-color: #F7F8FA;
}

.lib-file-icon {
  width: 18px;
  height: 18px;
  flex: none;
}

.lib-file-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.lib-file-name {
  font-size: 13px;
  color: var(--text-1);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lib-file-sub {
  font-size: 12px;
}

.status-uploading {
  color: var(--primary);
}

.status-done {
  color: var(--success);
}

.status-error {
  color: var(--danger);
}

.lib-file-ops {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: none;
}

.file-op-btn {
  padding: 4px 8px;
  border-radius: 4px;
  font-size: 12px;

  &.retry {
    background-color: var(--primary-light);
    color: var(--primary);
  }

  &.remove {
    background-color: #ECEEF2;
    color: var(--text-2);
  }
}

.lib-add-more-btn {
  height: 38px;
  border-radius: 8px;
  border: 1px dashed var(--border-color);
  color: var(--primary);
  font-size: 13px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.lib-form-group {
  margin-top: 10px;
  background-color: var(--bg-card);
}

.lib-form-row {
  height: 52px;
  padding: 0 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.lib-form-row + .lib-form-row {
  border-top: 1px solid var(--divider-color);
}

.lib-form-label {
  font-size: 15px;
  color: var(--text-1);
  flex: none;
}

.lib-form-value-wrap {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  color: var(--text-1);

  .placeholder {
    color: var(--text-4);
  }
}

.row-arrow {
  width: 14px;
  height: 14px;
}

.lib-form-input-row {
  margin-top: 10px;
  height: 52px;
  padding: 0 16px;
  background-color: var(--bg-card);
  display: flex;
  align-items: center;
}

.input-label {
  width: 78px;
}

.lib-form-input {
  flex: 1;
  min-width: 0;
  font-size: 15px;
  color: var(--text-1);
}

.lib-form-footer {
  flex: none;
  padding: 12px 16px calc(14px + env(safe-area-inset-bottom));
  background-color: var(--bg-page);
}

/* 底部抽屉与滚轮遮罩 */
.sheet-mask {
  position: fixed;
  top: 0;
  right: 0;
  bottom: 0;
  left: 0;
  background-color: rgba(0, 0, 0, 0.48);
  z-index: 900;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
}

/* #ifdef H5 */
@media (min-width: 451px) {
  .sheet-mask {
    max-width: 375px;
    left: 50%;
    transform: translateX(-50%);
  }
}
/* #endif */

.upload-sheet {
  width: 100%;
  background-color: var(--bg-card);
  border-radius: 14px 14px 0 0;
  padding: 18px 16px calc(28px + env(safe-area-inset-bottom));
}

.upload-sheet-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.upload-sheet-title {
  font-size: 17px;
  font-weight: 500;
  color: var(--text-1);
}

.upload-sheet-close {
  width: 28px;
  height: 28px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.close-icon {
  width: 18px;
  height: 18px;
}

.upload-sheet-sub {
  margin-top: 6px;
  font-size: 13px;
  color: var(--text-3);
}

.upload-sheet-grid {
  margin-top: 18px;
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 14px;
  padding: 0 4px;
}

.upload-grid-btn {
  height: 88px;
  background-color: #F7F8FA;
  border-radius: 10px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
}

.grid-icon {
  width: 26px;
  height: 24px;
}

.grid-label {
  font-size: 14px;
  color: var(--text-1);
}

.picker-sheet {
  width: 100%;
  background-color: var(--bg-card);
  border-radius: 12px 12px 0 0;
  padding-bottom: env(safe-area-inset-bottom);
}

.picker-header {
  height: 48px;
  padding: 0 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid var(--divider-color);
}

.picker-btn {
  font-size: 15px;
  color: var(--primary);
  padding: 6px 4px;
}

.picker-title {
  font-size: 15px;
  font-weight: 500;
  color: var(--text-1);
}

.picker-view {
  width: 100%;
  height: 216px;
  background-color: var(--bg-card);
}

.picker-item {
  height: 44px;
  line-height: 44px;
  text-align: center;
  font-size: 16px;
  color: var(--text-1);
}
</style>
