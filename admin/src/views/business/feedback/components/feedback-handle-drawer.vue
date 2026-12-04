<script setup lang="ts">
/**
 * 用户意见反馈处理抽屉：展示反馈详情、附图预览与状态/回复提交
 */
import { computed, reactive, ref, shallowRef, watch } from 'vue';
import type { FormInstance, Rule } from 'ant-design-vue/es/form';
import { FEEDBACK_STATUS_META, type FeedbackStatus } from '/@/constants/business/medical-const';
import type { AdminFeedback, HandleFeedbackForm } from '/@/api/business/feedback-api';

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
  /** 提交处理结果 */
  (event: 'handle', id: number, payload: HandleFeedbackForm): void;
}>();

const formRef = ref<FormInstance | null>(null);
const submitting = shallowRef(false);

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

const statusMeta = computed(() => {
  if (!props.feedback) {
    return null;
  }
  return FEEDBACK_STATUS_META[props.feedback.status as FeedbackStatus];
});

const rules: Record<string, Rule[]> = {
  status: [{ required: true, message: '请选择处理状态', trigger: 'change' }],
  adminReply: [
    { required: true, message: '请填写反馈回复说明', trigger: 'blur' },
    { min: 4, max: 500, message: '回复长度需在 4-500 个字符之间', trigger: 'blur' },
  ],
};

watch(
  () => props.open,
  (visible) => {
    if (!visible || !props.feedback) {
      return;
    }
    formState.status = props.feedback.status === 'PROCESSING' ? 'PROCESSING' : 'RESOLVED';
    formState.adminReply = props.feedback.adminReply || '';
    formRef.value?.clearValidate();
  }
);

function handleClose(): void {
  emit('update:open', false);
}

async function handleSubmit(): Promise<void> {
  if (!formRef.value || !props.feedback) {
    return;
  }
  try {
    await formRef.value.validate();
  } catch {
    return;
  }

  submitting.value = true;
  try {
    emit('handle', props.feedback.id, {
      status: formState.status,
      adminReply: formState.adminReply.trim(),
    });
    emit('update:open', false);
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <a-drawer
    :open="props.open"
    :title="props.feedback ? `反馈工单 #${props.feedback.id}` : '反馈处理'"
    width="600px"
    :destroy-on-close="true"
    @close="handleClose"
  >
    <template v-if="props.feedback">
      <!-- 用户反馈基本信息 -->
      <a-descriptions :column="2" bordered size="small" class="feedback-meta">
        <a-descriptions-item label="提交用户">
          <span class="tabular-nums">{{ props.feedback.userPhoneMasked }}</span>
        </a-descriptions-item>
        <a-descriptions-item label="当前状态">
          <a-tag v-if="statusMeta" :color="statusMeta.color">{{ statusMeta.label }}</a-tag>
        </a-descriptions-item>
        <a-descriptions-item label="联系方式">
          {{ props.feedback.contact || '未填写' }}
        </a-descriptions-item>
        <a-descriptions-item label="提交时间">
          <span class="tabular-nums">{{ props.feedback.createdAt }}</span>
        </a-descriptions-item>
      </a-descriptions>

      <div class="feedback-section">
        <div class="section-label">反馈正文内容</div>
        <div class="feedback-content-box">{{ props.feedback.content }}</div>
      </div>

      <div v-if="props.feedback.imagePreviews.length > 0" class="feedback-section">
        <div class="section-label">反馈附图（点击缩略图放大预览，对接后端后将经鉴权接口加载）</div>
        <a-image-preview-group>
          <div class="attachment-grid">
            <a-image
              v-for="(src, idx) in props.feedback.imagePreviews"
              :key="idx"
              :src="src"
              :width="112"
              :height="112"
              class="attachment-thumb"
            />
          </div>
        </a-image-preview-group>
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
        <a-button @click="handleClose">取消</a-button>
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

.drawer-footer-actions {
  display: flex;
  justify-content: flex-end;
  width: 100%;
}
</style>
