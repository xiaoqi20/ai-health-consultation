<!-- 通用文件上传组件：按传入接口地址提交 multipart/form-data 并复用统一鉴权请求 -->
<template>
  <a-upload
    v-model:file-list="fileList"
    :accept="props.accept"
    :multiple="props.multiple"
    :before-upload="beforeUpload"
    :custom-request="customRequest"
  >
    <a-button :loading="uploading">
      <template #icon>
        <UploadOutlined />
      </template>
      {{ props.buttonText }}
    </a-button>
  </a-upload>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { message } from 'ant-design-vue';
import type { UploadFile, UploadProps } from 'ant-design-vue';
import { UploadOutlined } from '@ant-design/icons-vue';
import { postRequest } from '/@/lib/axios';

const props = withDefaults(
  defineProps<{
    /** 上传接口地址（不含 /api 前缀） */
    action: string;
    /** 允许的文件类型，如 .pdf,.txt,.md */
    accept?: string;
    /** 是否允许多选 */
    multiple?: boolean;
    /** 单文件大小上限（MB） */
    maxSizeMb?: number;
    /** 上传按钮文案 */
    buttonText?: string;
  }>(),
  {
    accept: '.pdf,.txt,.md',
    multiple: false,
    maxSizeMb: 10,
    buttonText: '选择文件上传',
  }
);

const emit = defineEmits<{
  /** 上传成功回调 */
  (event: 'success', result: unknown): void;
  /** 上传失败回调 */
  (event: 'error', error: Error): void;
}>();

/** 上传列表 */
const fileList = ref<UploadFile[]>([]);
/** 上传进行中 */
const uploading = ref(false);

/** 上传前校验文件大小 */
const beforeUpload: UploadProps['beforeUpload'] = (file) => {
  if (file.size > props.maxSizeMb * 1024 * 1024) {
    message.error('文件大小不能超过 ' + props.maxSizeMb + 'MB');
    return false;
  }
  return true;
};

/** 自定义上传：通过统一请求封装携带 Bearer Token 提交 */
const customRequest: UploadProps['customRequest'] = async (options) => {
  const file = options.file as File;
  const formData = new FormData();
  formData.append('file', file);
  uploading.value = true;
  try {
    const result = await postRequest<unknown>(props.action, formData);
    options.onSuccess?.(result);
    emit('success', result);
  } catch (error) {
    const uploadError = error instanceof Error ? error : new Error('文件上传失败');
    options.onError?.(uploadError);
    emit('error', uploadError);
  } finally {
    uploading.value = false;
  }
};
</script>
