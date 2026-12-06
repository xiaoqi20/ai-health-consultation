<script setup lang="ts">
/**
 * 用户意见反馈处理抽屉：展示反馈详情、带 JWT 鉴权加载并安全预览附图与提交工单处理结果
 */
import { computed, onBeforeUnmount, reactive, ref, shallowRef, watch } from 'vue';
import type { FormInstance, Rule } from 'ant-design-vue/es/form';
import { FEEDBACK_STATUS_META, type FeedbackStatus } from '/@/constants/business/medical-const';
import { feedbackApi, type AdminFeedback } from '/@/api/business/feedback-api';

/** 预览图片条目状态 */
interface PreviewImageItem {
  fileId: number;
  url: string;
  failed: boolean;
}

const props = withDefaults(
  defineProps<{
    /** 是否显示抽屉 */
    open: boolean;
    /** 当前查看与处理的反馈记录 */
    feedback?: AdminFeedback | null;
  }>(),
  {
    feedback: null,
  }
);

const emit = defineEmits<{
  /** 同步抽屉显隐 */
  (event: 'update:open', value: boolean): void;
  /** 处理提交完成通知父页面刷新 */
  (event: 'handled', feedback: AdminFeedback): void;
}>();

const formRef = ref<FormInstance | null>(null);
const submitting = shallowRef(false);
const loadingImages = shallowRef(false);
const detailFeedback = ref<AdminFeedback | null>(null);
const previewImages = ref<PreviewImageItem[]>([]);

/** 递增加载序号，避免异步返回覆盖或遗留对象 URL */
let loadSequence = 0;

/** 处理表单 */
const formState = reactive<{
  status: 'PROCESSING' | 'RESOLVED';
  adminReply: string;
}>({
  status: 'RESOLVED',
  adminReply: '',
});

/** 处理状态选项 */
const HANDLE_STATUS_OPTIONS = [
  { value: 'PROCESSING', label: '跟进处理中' },
  { value: 'RESOLVED', label: '已处理完成' },
];

const displayFeedback = computed(() => detailFeedback.value ?? props.feedback);

const statusMeta = computed(() => {
  if (!displayFeedback.value) {
    return null;
  }
  return FEEDBACK_STATUS_META[displayFeedback.value.status as FeedbackStatus];
});

const validPreviewUrls = computed(() =>
  previewImages.value.filter((item) => !item.failed && item.url)
);

const rules: Record<string, Rule[]> = {
  status: [{ required: true, message: '请选择处理状态', trigger: 'change' }],
  adminReply: [
    { required: true, message: '请填写反馈回复说明', trigger: 'blur' },
    { min: 2, max: 500, message: '回复长度需在 2-500 个字符之间', trigger: 'blur' },
  ],
};

/**
 * 释放已创建的所有预览 ObjectURL，防止内存泄漏
 */
function revokePreviewUrls(): void {
  for (const item of previewImages.value) {
    if (item.url) {
      URL.revokeObjectURL(item.url);
    }
  }
  previewImages.value = [];
}

/**
 * 加载最新反馈详情及带鉴权的图片附件预览
 *
 * @param feedbackId 反馈主键 ID
 */
async function loadFeedbackDetailAndImages(feedbackId: number): Promise<void> {
  const currentSeq = ++loadSequence;
  revokePreviewUrls();
  detailFeedback.value = props.feedback;

  let fileIds = props.feedback?.imageFileIds ?? [];
  try {
    const latest = await feedbackApi.getFeedbackDetail(feedbackId);
    if (!props.open || currentSeq !== loadSequence) {
      return;
    }
    detailFeedback.value = latest;
    fileIds = latest.imageFileIds;
    formState.status = latest.status === 'PROCESSING' ? 'PROCESSING' : 'RESOLVED';
    formState.adminReply = latest.adminReply || '';
  } catch {
    // 若详情刷新失败则保留列表行数据继续加载图片
  }

  if (fileIds.length === 0) {
    return;
  }

  loadingImages.value = true;
  try {
    const results = await Promise.allSettled(
      fileIds.map(async (fileId) => {
        const blob = await feedbackApi.fetchImagePreviewBlob(fileId);
        return { fileId, url: URL.createObjectURL(blob) };
      })
    );

    // 若加载期间抽屉被关闭或切换至另一条工单，立即释放刚刚创建的临时 URL
    if (!props.open || currentSeq !== loadSequence) {
      for (const res of results) {
        if (res.status === 'fulfilled') {
          URL.revokeObjectURL(res.value.url);
        }
      }
      return;
    }

    previewImages.value = results.map((res, index) => {
      if (res.status === 'fulfilled') {
        return {
          fileId: res.value.fileId,
          url: res.value.url,
          failed: false,
        };
      }
      return {
        fileId: fileIds[index],
        url: '',
        failed: true,
      };
    });
  } finally {
    if (currentSeq === loadSequence) {
      loadingImages.value = false;
    }
  }
}

watch(
  () => props.open,
  (visible) => {
    if (!visible) {
      loadSequence += 1;
      loadingImages.value = false;
      revokePreviewUrls();
      detailFeedback.value = null;
      return;
    }
    if (!props.feedback) {
      return;
    }
    formState.status = props.feedback.status === 'PROCESSING' ? 'PROCESSING' : 'RESOLVED';
    formState.adminReply = props.feedback.adminReply || '';
    formRef.value?.clearValidate();
    void loadFeedbackDetailAndImages(props.feedback.id);
  }
);

onBeforeUnmount(() => {
  loadSequence += 1;
  revokePreviewUrls();
});

function handleClose(): void {
  if (submitting.value) {
    return;
  }
  emit('update:open', false);
}

/**
 * 校验并提交处理状态与管理员回复至后端接口
 */
async function handleSubmit(): Promise<void> {
  if (!formRef.value || !displayFeedback.value || submitting.value) {
    return;
  }
  try {
    await formRef.value.validate();
  } catch {
    return;
  }

  submitting.value = true;
  try {
    const updated = await feedbackApi.handleFeedback(displayFeedback.value.id, {
      status: formState.status,
      adminReply: formState.adminReply.trim(),
    });
    emit('handled', updated);
    emit('update:open', false);
  } catch {
    // 错误提示已由 axios 统一处理
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <a-drawer
    :open="props.open"
    :title="displayFeedback ? `反馈工单 #${displayFeedback.id}` : '反馈处理'"
    width="600px"
    :closable="!submitting"
    :mask-closable="!submitting"
    :destroy-on-close="true"
    @close="handleClose"
  >
    <template v-if="displayFeedback">
      <!-- 用户反馈基本信息 -->
      <a-descriptions :column="2" bordered size="small" class="feedback-meta">
        <a-descriptions-item label="提交用户">
          <span class="tabular-nums">{{ displayFeedback.userPhoneMasked || '-' }}</span>
        </a-descriptions-item>
        <a-descriptions-item label="当前状态">
          <a-tag v-if="statusMeta" :color="statusMeta.color">{{ statusMeta.label }}</a-tag>
        </a-descriptions-item>
        <a-descriptions-item label="联系方式">
          {{ displayFeedback.contact || '未填写' }}
        </a-descriptions-item>
        <a-descriptions-item label="提交时间">
          <span class="tabular-nums">{{ displayFeedback.createdAt }}</span>
        </a-descriptions-item>
      </a-descriptions>

      <div class="feedback-section">
        <div class="section-label">反馈正文内容</div>
        <div class="feedback-content-box">{{ displayFeedback.content }}</div>
      </div>

      <div v-if="displayFeedback.imageFileIds.length > 0" class="feedback-section">
        <div class="section-label">反馈附图（已通过管理员鉴权安全加载）</div>
        <a-spin :spinning="loadingImages">
          <a-image-preview-group v-if="validPreviewUrls.length > 0">
            <div class="attachment-grid">
              <a-image
                v-for="item in validPreviewUrls"
                :key="item.fileId"
                :src="item.url"
                :width="112"
                :height="112"
                class="attachment-thumb"
              />
            </div>
          </a-image-preview-group>
          <div v-if="previewImages.some((item) => item.failed)" class="attachment-error-hint">
            部分附图加载失败（附件文件可能已失效）
          </div>
        </a-spin>
      </div>

      <a-divider />

      <a-form ref="formRef" :model="formState" :rules="rules" layout="vertical">
        <a-form-item label="更新处理状态" name="status">
          <a-radio-group v-model:value="formState.status" :options="HANDLE_STATUS_OPTIONS" option-type="button" />
        </a-form-item>
        <a-form-item label="管理员处理回复" name="adminReply">
          <a-textarea
            v-model:value="formState.adminReply"
            :rows="4"
            show-count
            :maxlength="500"
            placeholder="请输入向用户展示的处理结果或排查跟进说明"
          />
        </a-form-item>
      </a-form>
    </template>

    <template #footer>
      <a-space class="drawer-footer-actions">
        <a-button :disabled="submitting" @click="handleClose">取消</a-button>
        <a-button type="primary" :loading="submitting" @click="handleSubmit">保存处理结果</a-button>
      </a-space>
    </template>
  </a-drawer>
</template>

<style scoped lang="less">
.feedback-meta {
  margin-bottom: 16px;
}

.feedback-section {
  margin-bottom: 16px;
}

.section-label {
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #334155;
}

.feedback-content-box {
  padding: 12px 14px;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background-color: #f8fafc;
  color: #1d2129;
  line-height: 1.65;
  white-space: pre-wrap;
}

.attachment-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.attachment-thumb {
  object-fit: cover;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
}

.attachment-error-hint {
  margin-top: 8px;
  font-size: 12px;
  color: #f53f3f;
}

.drawer-footer-actions {
  display: flex;
  justify-content: flex-end;
  width: 100%;
}
</style>
