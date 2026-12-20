<script setup lang="ts">
/**
 * 语音医疗热词新增与编辑弹窗（真实对接后端管理接口）
 */
import { computed, reactive, ref, shallowRef, watch } from 'vue';
import { message } from 'ant-design-vue';
import type { FormInstance, Rule } from 'ant-design-vue/es/form';
import { ENABLE_STATUS_OPTIONS, type EnableStatus } from '/@/constants/business/warning-rule-const';
import {
  VOICE_HOTWORD_CATEGORY_OPTIONS,
  type VoiceHotwordCategory,
} from '/@/constants/business/voice-hotword-const';
import {
  voiceHotwordApi,
  type SaveVoiceHotwordForm,
  type VoiceHotword,
} from '/@/api/business/voice-hotword-api';

const props = withDefaults(
  defineProps<{
    /** 是否显示弹窗 */
    open: boolean;
    /** 编辑中的热词 */
    editingItem?: VoiceHotword | null;
  }>(),
  {
    editingItem: null,
  }
);

const emit = defineEmits<{
  /** 同步弹窗显隐 */
  (event: 'update:open', value: boolean): void;
  /** 保存成功通知父页面刷新 */
  (event: 'saved', item: VoiceHotword, isEdit: boolean): void;
}>();

const formRef = ref<FormInstance | null>(null);
const submitting = shallowRef(false);

/** 弹窗表单模型 */
const formState = reactive<SaveVoiceHotwordForm>({
  term: '',
  aliases: [],
  category: 'DRUG',
  weight: 4,
  status: 'ENABLED',
});

const isEdit = computed(() => Boolean(props.editingItem));
const modalTitle = computed(() => (isEdit.value ? `编辑热词 · ${props.editingItem?.term ?? ''}` : '新增语音热词'));

const rules: Record<string, Rule[]> = {
  term: [
    { required: true, message: '请输入标准医学术语', trigger: 'blur' },
    { max: 64, message: '长度不能超过 64 个字符', trigger: 'blur' },
  ],
  category: [{ required: true, message: '请选择医学分类', trigger: 'change' }],
  weight: [{ required: true, message: '请填写云端热词权重', trigger: 'change' }],
};

watch(
  () => props.open,
  (visible) => {
    if (!visible) {
      return;
    }
    if (props.editingItem) {
      formState.term = props.editingItem.term;
      formState.aliases = [...props.editingItem.aliases];
      formState.category = props.editingItem.category;
      formState.weight = props.editingItem.weight;
      formState.status = props.editingItem.status;
    } else {
      formState.term = '';
      formState.aliases = [];
      formState.category = 'DRUG';
      formState.weight = 4;
      formState.status = 'ENABLED';
    }
    formRef.value?.clearValidate();
  }
);

function handleCancel(): void {
  if (submitting.value) {
    return;
  }
  emit('update:open', false);
}

async function handleSubmit(): Promise<void> {
  try {
    await formRef.value?.validate();
  } catch {
    return;
  }
  submitting.value = true;
  try {
    const payload: SaveVoiceHotwordForm = {
      term: formState.term.trim(),
      aliases: formState.aliases.map((item) => item.trim()).filter(Boolean),
      category: formState.category as VoiceHotwordCategory,
      weight: formState.weight,
      status: formState.status as EnableStatus,
    };
    const saved = props.editingItem
      ? await voiceHotwordApi.updateHotword(props.editingItem.id, payload)
      : await voiceHotwordApi.createHotword(payload);
    message.success(props.editingItem ? `热词「${saved.term}」已更新` : `已新增热词「${saved.term}」`);
    emit('saved', saved, Boolean(props.editingItem));
    emit('update:open', false);
  } catch {
    // 错误提示已由 axios 统一弹窗
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <a-modal
    :open="open"
    :title="modalTitle"
    :confirm-loading="submitting"
    :width="560"
    ok-text="保存"
    cancel-text="取消"
    destroy-on-close
    @ok="handleSubmit"
    @cancel="handleCancel"
  >
    <a-form ref="formRef" :model="formState" :rules="rules" layout="vertical">
      <a-form-item label="标准医学术语" name="term">
        <a-input v-model:value="formState.term" placeholder="如：二甲双胍" :maxlength="64" allow-clear />
      </a-form-item>
      <a-form-item label="常见误识变体" name="aliases">
        <a-select
          v-model:value="formState.aliases"
          mode="tags"
          :token-separators="[',', '，', '、']"
          placeholder="输入误识变体后回车，如：二甲双瓜"
          :max-tag-count="8"
        />
        <div class="voice-hotword-form-hint">识别后自动将上述变体纠正为标准术语，最多维护 30 个</div>
      </a-form-item>
      <a-row :gutter="16">
        <a-col :span="8">
          <a-form-item label="医学分类" name="category">
            <a-select v-model:value="formState.category" :options="VOICE_HOTWORD_CATEGORY_OPTIONS" />
          </a-form-item>
        </a-col>
        <a-col :span="8">
          <a-form-item label="云端热词权重" name="weight">
            <a-input-number v-model:value="formState.weight" :min="1" :max="5" :step="1" style="width: 100%" />
          </a-form-item>
        </a-col>
        <a-col :span="8">
          <a-form-item label="启停状态" name="status">
            <a-select v-model:value="formState.status" :options="ENABLE_STATUS_OPTIONS" />
          </a-form-item>
        </a-col>
      </a-row>
    </a-form>
  </a-modal>
</template>

<style scoped lang="less">
.voice-hotword-form-hint {
  margin-top: 4px;
  color: rgba(0, 0, 0, 0.45);
  font-size: 12px;
  line-height: 1.5;
}
</style>
