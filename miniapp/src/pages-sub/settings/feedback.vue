<script setup lang="ts">
/**
 * 意见反馈页（1:1 复刻原型 34_反馈.png 与 static/css/mine.css）：
 * 支持文本反馈输入（带字数统计）、多图上传（最多 4 张、单张 <= 5MB、失败重试与删除）及安全提交
 */
import { onUnload } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { submitFeedback, uploadFeedbackImage } from '@/api/feedback'
import AppNavBar from '@/components/AppNavBar.vue'
import type { FeedbackFileVO } from '@/types/feedback'
import { ICON_CLOSE_WHITE_SM, ICON_UPLOAD_PLUS_GRAY } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '反馈',
  },
})

/** 本地待提交反馈图片项 */
interface PendingFeedbackImage {
  /** 前端局部自增标识 */
  localId: number
  /** 本地临时预览路径 */
  filePath: string
  /** 原始文件名 */
  fileName: string
  /** 上传状态 */
  status: 'uploading' | 'done' | 'error'
  /** 错误提示文案 */
  errorMsg: string
  /** 后端返回的附件元信息 */
  uploaded?: FeedbackFileVO
}

/** 反馈文本上限（对齐原型 0/100） */
const MAX_CONTENT_LENGTH = 100
/** 最多上传图片数量 */
const MAX_IMAGES = 4
/** 单张图片大小上限（5MB） */
const MAX_IMAGE_BYTES = 5 * 1024 * 1024
/** 允许的常见图片扩展名 */
const ALLOWED_IMAGE_EXTENSIONS = new Set(['jpg', 'jpeg', 'png', 'webp'])

let imageSeq = 1
let backTimer: ReturnType<typeof setTimeout> | null = null

const content = ref<string>('')
const images = ref<PendingFeedbackImage[]>([])
const submitting = ref<boolean>(false)

const hasUploading = computed(() => images.value.some((item) => item.status === 'uploading'))
const hasFailed = computed(() => images.value.some((item) => item.status === 'error'))
const uploadedFileIds = computed(() =>
  images.value
    .filter((item): item is PendingFeedbackImage & { uploaded: FeedbackFileVO } => item.status === 'done' && Boolean(item.uploaded))
    .map((item) => item.uploaded.fileId),
)

onUnload(() => {
  if (backTimer !== null) {
    clearTimeout(backTimer)
    backTimer = null
  }
})

/**
 * 提取文件名或路径中的小写扩展名
 */
function extractExt(nameOrPath: string): string {
  const clean = nameOrPath.split('?')[0].split('#')[0]
  const dotIdx = clean.lastIndexOf('.')
  if (dotIdx < 0) return ''
  return clean.slice(dotIdx + 1).toLowerCase()
}

/**
 * 校验单张待选图片的大小与扩展名
 */
function validateCandidateImage(fileName: string, fileSize: number, allowEmptyExt = false): string | null {
  if (fileSize > MAX_IMAGE_BYTES) {
    return '单张图片大小不能超过 5MB'
  }
  const ext = extractExt(fileName)
  if (!ext && allowEmptyExt) {
    return null
  }
  if (!ALLOWED_IMAGE_EXTENSIONS.has(ext)) {
    return '仅支持上传 JPG、PNG 或 WEBP 格式图片'
  }
  return null
}

/**
 * 弹出图片选择方式并按剩余额度入队上传
 */
function handleAddImages(): void {
  if (submitting.value) return
  const remaining = MAX_IMAGES - images.value.length
  if (remaining <= 0) {
    uni.showToast({ title: `最多上传 ${MAX_IMAGES} 张图片`, icon: 'none' })
    return
  }

  uni.showActionSheet({
    itemList: ['拍照', '从手机相册选择'],
    success(res) {
      const sourceType: ('camera' | 'album')[] = res.tapIndex === 0 ? ['camera'] : ['album']
      uni.chooseImage({
        count: sourceType[0] === 'camera' ? 1 : remaining,
        sourceType,
        sizeType: ['compressed'],
        success(imgRes) {
          const files = Array.isArray(imgRes.tempFiles) ? imgRes.tempFiles : [imgRes.tempFiles]
          const paths = Array.isArray(imgRes.tempFilePaths) ? imgRes.tempFilePaths : [imgRes.tempFilePaths]

          paths.forEach((filePath, idx) => {
            if (!filePath || images.value.length >= MAX_IMAGES) return
            const picked = files[idx]
            const rawName =
              picked && 'name' in picked && typeof picked.name === 'string' && picked.name
                ? picked.name
                : filePath.split(/[\\/]/).pop() || `feedback_${Date.now()}_${idx}.jpg`
            const size = picked && 'size' in picked && typeof picked.size === 'number' ? picked.size : 0
            // 小程序或 H5 部分临时路径（blob:/wxfile://）无扩展名时放行给后端魔数识别
            const allowEmptyExt =
              filePath.startsWith('blob:') || filePath.startsWith('wxfile:') || !extractExt(rawName)
            const err = validateCandidateImage(rawName, size, allowEmptyExt)
            if (err) {
              uni.showToast({ title: err, icon: 'none' })
              return
            }
            void enqueueAndUpload(filePath, rawName)
          })
        },
      })
    },
  })
}

/**
 * 新增图片占位并立即执行上传
 */
async function enqueueAndUpload(filePath: string, fileName: string): Promise<void> {
  if (images.value.length >= MAX_IMAGES) {
    return
  }
  const item: PendingFeedbackImage = {
    localId: imageSeq++,
    filePath,
    fileName,
    status: 'uploading',
    errorMsg: '',
  }
  images.value.push(item)
  await runUploadForImage(item.localId)
}

/**
 * 执行单张图片上传并更新状态
 */
async function runUploadForImage(localId: number): Promise<void> {
  const target = images.value.find((item) => item.localId === localId)
  if (!target) return
  target.status = 'uploading'
  target.errorMsg = ''
  try {
    const uploaded = await uploadFeedbackImage(target.filePath, target.fileName)
    target.status = 'done'
    target.uploaded = uploaded
  } catch (err) {
    target.status = 'error'
    target.errorMsg = err instanceof Error ? err.message : '上传失败，请重试'
  }
}

/**
 * 点击图片卡片：上传失败时触发重试，已上传时放大预览
 */
function handleThumbClick(item: PendingFeedbackImage): void {
  if (item.status === 'error') {
    void runUploadForImage(item.localId)
    return
  }
  if (item.status === 'uploading') {
    return
  }
  const previewUrls = images.value
    .filter((entry) => entry.status !== 'error')
    .map((entry) => entry.filePath)
  if (previewUrls.length === 0) return
  uni.previewImage({
    current: item.filePath,
    urls: previewUrls,
  })
}

/**
 * 移除指定待提交图片
 */
function removeImage(localId: number): void {
  if (submitting.value) return
  images.value = images.value.filter((item) => item.localId !== localId)
}

/**
 * 校验并提交意见反馈
 */
async function handleSubmit(): Promise<void> {
  if (submitting.value) return

  const trimmedContent = content.value.trim()
  if (!trimmedContent) {
    uni.showToast({ title: '请填写您的反馈意见', icon: 'none' })
    return
  }
  if (hasUploading.value) {
    uni.showToast({ title: '图片正在上传，请稍候', icon: 'none' })
    return
  }
  if (hasFailed.value) {
    uni.showToast({ title: '有图片上传失败，请重试或删除后再提交', icon: 'none' })
    return
  }

  submitting.value = true
  try {
    await submitFeedback({
      content: trimmedContent,
      imageFileIds: uploadedFileIds.value,
    })
    // 仅在服务端明确受理成功后才清空草稿并提示成功
    content.value = ''
    images.value = []
    uni.showToast({ title: '感谢您的反馈，我们已收到！', icon: 'success' })
    backTimer = setTimeout(() => {
      backTimer = null
      const pages = getCurrentPages()
      if (pages.length > 1) {
        uni.navigateBack()
      } else {
        uni.reLaunch({ url: '/pages/mine/index' })
      }
    }, 900)
  } catch {
    // 异常提示已由 http.ts 统一展示，保留当前输入与图片方便用户重试
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <view class="page-shell feedback-page">
    <AppNavBar title="反馈" :show-back="true" />

    <view class="feedback-body">
      <view class="feedback-form-area">
        <!-- 你的反馈正文区 -->
        <view class="feedback-section-title">你的反馈</view>
        <view class="feedback-textarea-card">
          <textarea
            v-model="content"
            class="feedback-textarea"
            :maxlength="MAX_CONTENT_LENGTH"
            placeholder="请填写您的反馈意见或想法，我们期待听到您的声音！您的反馈对我们而言意义重大！"
            placeholder-style="color: #C9CDD4"
          />
          <view class="feedback-counter">{{ content.length }}/{{ MAX_CONTENT_LENGTH }}</view>
        </view>

        <!-- 上传图片区 -->
        <view class="feedback-section-head">
          <text class="feedback-section-title inline">上传图片</text>
          <text class="feedback-section-hint">{{ images.length }}/{{ MAX_IMAGES }}（单张 ≤ 5MB）</text>
        </view>
        <view class="feedback-upload-card">
          <view class="feedback-upload-grid">
            <view
              v-for="item in images"
              :key="item.localId"
              class="feedback-thumb"
              @click="handleThumbClick(item)"
            >
              <image class="feedback-thumb-img" :src="item.filePath" mode="aspectFill" />

              <!-- 上传中 / 上传失败遮罩 -->
              <view v-if="item.status === 'uploading'" class="feedback-thumb-mask">
                <text class="feedback-mask-text">上传中...</text>
              </view>
              <view v-else-if="item.status === 'error'" class="feedback-thumb-mask is-error">
                <text class="feedback-mask-text">点击重试</text>
              </view>

              <!-- 右上角删除叉号 -->
              <button
                class="btn-reset feedback-thumb-close"
                aria-label="删除图片"
                @click.stop="removeImage(item.localId)"
              >
                <image class="feedback-thumb-close-icon" :src="ICON_CLOSE_WHITE_SM" mode="aspectFit" />
              </button>
            </view>

            <!-- 添加图片按钮（满 4 张隐藏） -->
            <button
              v-if="images.length < MAX_IMAGES"
              class="btn-reset feedback-add-btn"
              aria-label="添加图片"
              @click="handleAddImages"
            >
              <image class="feedback-add-icon" :src="ICON_UPLOAD_PLUS_GRAY" mode="aspectFit" />
            </button>
          </view>
        </view>
      </view>

      <!-- 底部主按钮提交区 -->
      <view class="feedback-submit-wrap">
        <button
          class="btn btn-primary"
          :class="{ disabled: submitting }"
          :disabled="submitting"
          @click="handleSubmit"
        >
          {{ submitting ? '提交中...' : '提交' }}
        </button>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
/* 1:1 复刻 static/css/mine.css 反馈页（state=34） */
.feedback-page {
  min-height: 100vh;
  background-color: var(--bg-page);
}

.feedback-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  background-color: var(--bg-page);
}

.feedback-form-area {
  flex-shrink: 0;
}

.feedback-section-title {
  padding: 12px 16px 10px;
  font-size: 14px;
  color: var(--text-3);
  line-height: 20px;

  &.inline {
    padding: 0;
  }
}

.feedback-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px 10px;
}

.feedback-section-hint {
  font-size: 12px;
  color: var(--text-4);
}

.feedback-textarea-card {
  background-color: var(--bg-card);
  padding: 14px 16px 12px;
}

.feedback-textarea {
  width: 100%;
  height: 88px;
  padding: 0;
  border: none;
  background: transparent;
  font-family: inherit;
  font-size: 15px;
  line-height: 22px;
  color: var(--text-1);
}

.feedback-counter {
  margin-top: 4px;
  text-align: right;
  font-size: 14px;
  color: var(--text-3);
  line-height: 20px;
}

.feedback-upload-card {
  background-color: var(--bg-card);
  padding: 16px;
}

.feedback-upload-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
}

.feedback-thumb {
  position: relative;
  width: 102px;
  height: 102px;
  background-color: #F4F5F7;
  overflow: hidden;
}

.feedback-thumb-img {
  width: 100%;
  height: 100%;
  display: block;
}

.feedback-thumb-mask {
  position: absolute;
  inset: 0;
  background-color: rgba(16, 24, 40, 0.52);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 8px;

  &.is-error {
    background-color: rgba(245, 63, 63, 0.72);
  }
}

.feedback-mask-text {
  font-size: 12px;
  color: #FFFFFF;
  text-align: center;
}

.feedback-thumb-close {
  position: absolute;
  top: 0;
  right: 0;
  width: 18px;
  height: 18px;
  background-color: #A9AEB8;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  z-index: 2;
}

.feedback-thumb-close-icon {
  width: 10px;
  height: 10px;
}

.feedback-add-btn {
  width: 102px;
  height: 102px;
  background-color: #F4F5F7;
  display: inline-flex;
  align-items: center;
  justify-content: center;

  &:active {
    background-color: #EBEDF0;
  }
}

.feedback-add-icon {
  width: 28px;
  height: 28px;
}

.feedback-submit-wrap {
  padding: 20px 16px calc(24px + env(safe-area-inset-bottom));
}
</style>
