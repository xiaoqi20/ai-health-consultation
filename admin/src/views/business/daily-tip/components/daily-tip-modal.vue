<script setup lang="ts">
/**
 * 每日健康小常识 / 问一问推荐提问新增与编辑弹窗（真实对接后端管理接口）
 */
import { computed, reactive, ref, shallowRef, watch } from 'vue';
import type { Dayjs } from 'dayjs';
import dayjs from 'dayjs';
import type { FormInstance, Rule } from 'ant-design-vue/es/form';
import type { DailyTipType } from '/@/constants/business/medical-const';
import { ENABLE_STATUS_OPTIONS, type EnableStatus } from '/@/constants/business/warning-rule-const';
import {
  dailyTipApi,
  type DailyHealthTip,
  type SaveDailyTipForm,
} from '/@/api/business/daily-tip-api';

const props = withDefaults(
  defineProps<{
    /** 是否显示弹窗 */
    open: boolean;
    /** 默认所属类型 */
    defaultTipType: DailyTipType;
    /** 编辑中的条目 */
    editingItem?: DailyHealthTip | null;
  }>(),
  {
    editingItem: null,
  }
);

const emit = defineEmits<{
  /** 同步显隐 */
  (event: 'update:open', value: boolean): void;
  /** 保存成功通知父页面刷新 */
  (event: 'saved', item: DailyHealthTip, isEdit: boolean): void;
}>();

const formRef = ref<FormInstance | null>(null);
const submitting = shallowRef(false);

/** 弹窗表单模型 */
const formState = reactive<{
  tipType: DailyTipType;
  title: string;
  content: string;
  source: string;
  publishDateValue: Dayjs | undefined;
  sortOrder: number;
  status: EnableStatus;
}>({
  tipType: 'DAILY_TIP',
  title: '',
  content: '',
  source: '',
  publishDateValue: undefined,
  sortOrder: 10,
  status: 'ENABLED',
});

const isEdit = computed(() => Boolean(props.editingItem));
const isDailyTip = computed(() => formState.tipType === 'DAILY_TIP');

const modalTitle = computed(() => {
  const typeLabel = isDailyTip.value ? '健康小常识' : '推荐提问';
  return isEdit.value ? `编辑${typeLabel}` : `新增${typeLabel}`;
});

const rules: Record<string, Rule[]> = {
  title: [
    { required: true, message: '请输入标题或推荐提问文案', trigger: 'blur' },
    { max: 128, message: '长度不能超过 128 个字符', trigger: 'blur' },
  ],
  content: [
    { required: true, message: '请填写正文或提问补充说明', trigger: 'blur' },
    { max: 2000, message: '长度不能超过 2000 个字符', trigger: 'blur' },
  ],
  sortOrder: [{ required: true, message: '请填写排序权重', trigger: 'change' }],
};

watch(
  () => props.open,
  (visible) => {
    if (!visible) {
      return;
    }
    if (props.editingItem) {
      formState.tipType = props.editingItem.tipType;
      formState.title = props.editingItem.title;
      formState.content = props.editingItem.content;
      formState.source = props.editingItem.source;
      formState.publishDateValue = props.editingItem.publishDate
        ? dayjs(props.editingItem.publishDate, 'YYYY-MM-DD')
        : undefined;
      formState.sortOrder = props.editingItem.sortOrder;
      formState.status = props.editingItem.status;
      formRef.value?.clearValidate();
      return;
    }

    formState.tipType = props.defaultTipType;
    formState.title = '';
    formState.content = '';
    formState.source = props.defaultTipType === 'DAILY_TIP' ? '科普资料库（健康参考）' : '';
    formState.publishDateValue = props.defaultTipType === 'DAILY_TIP' ? dayjs() : undefined;
    formState.sortOrder = 10;
    formState.status = 'ENABLED';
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
  if (!formRef.value || submitting.value) {
    return;
  }
  try {
    await formRef.value.validate();
  } catch {
    return;
  }

  const payload: SaveDailyTipForm = {
    tipType: formState.tipType,
    title: formState.title.trim(),
    content: formState.content.trim(),
    source: formState.source.trim(),
    publishDate:
      isDailyTip.value && formState.publishDateValue
        ? formState.publishDateValue.format('YYYY-MM-DD')
        : null,
    sortOrder: formState.sortOrder,
    status: formState.status,
  };

  submitting.value = true;
  try {
    const savedItem = props.editingItem
      ? await dailyTipApi.updateTip(props.editingItem.id, payload)
      : await dailyTipApi.createTip(payload);
    emit('saved', savedItem, Boolean(props.editingItem));
    emit('update:open', false);
  } catch {
    // 错误提示已由 axios 统一弹出
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <a-modal
    :open="props.open"
    :title="modalTitle"
    width="560px"
    :confirm-loading="submitting"
    :closable="!submitting"
    :mask-closable="!submitting"
    :destroy-on-close="true"
    @ok="handleSubmit"
    @cancel="handleCancel"
  >
    <a-form ref="formRef" :model="formState" :rules="rules" layout="vertical" class="tip-modal-form">
      <a-form-item :label="isDailyTip ? '小常识标题' : '推荐提问文案'" name="title">
        <a-input
          v-model:value="formState.title"
          :placeholder="isDailyTip ? '如：合理用药小贴士：避免同类退热镇痛药叠加使用' : '如：出现咽喉不适时居家护理需要注意什么？'"
        />
      </a-form-item>

      <a-form-item
        :label="isDailyTip ? '科普正文内容' : '提问引导说明（问一问背景参考）'"
        name="content"
      >
        <a-textarea
          v-model:value="formState.content"
          :rows="4"
          show-count
          :maxlength="500"
          :placeholder="isDailyTip ? '请输入经审核的健康/用药科普内容' : '请输入该推荐问题对应的回答导向说明或适用场景'"
        />
      </a-form-item>

      <a-row v-if="isDailyTip" :gutter="16">
        <a-col :span="14">
          <a-form-item label="内容出处" name="source">
            <a-input v-model:value="formState.source" placeholder="例如：科普资料库（健康参考）" />
          </a-form-item>
        </a-col>
        <a-col :span="10">
          <a-form-item label="指定展示日期" name="publishDateValue">
            <a-date-picker
              v-model:value="formState.publishDateValue"
              placeholder="选择展示日期"
              style="width: 100%"
            />
          </a-form-item>
        </a-col>
      </a-row>

      <a-row :gutter="16">
        <a-col :span="12">
          <a-form-item label="展示排序（越小越靠前）" name="sortOrder">
            <a-input-number v-model:value="formState.sortOrder" :min="0" :max="9999" style="width: 100%" />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="启停状态" name="status">
            <a-select v-model:value="formState.status" :options="ENABLE_STATUS_OPTIONS" />
          </a-form-item>
        </a-col>
      </a-row>
    </a-form>
  </a-modal>
</template>

<style scoped lang="less">
.tip-modal-form {
  padding-top: 8px;
}
</style>
