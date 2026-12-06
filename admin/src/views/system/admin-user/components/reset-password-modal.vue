<script setup lang="ts">
/**
 * 重置管理员登录密码弹窗：直连后台密码重置接口
 */
import { reactive, ref, shallowRef, watch } from 'vue';
import type { FormInstance, Rule } from 'ant-design-vue/es/form';
import { adminUserApi, type AdminAccount } from '/@/api/system/admin-user-api';

const props = withDefaults(
  defineProps<{
    /** 是否显示弹窗 */
    open: boolean;
    /** 目标管理员账号 */
    targetAccount?: AdminAccount | null;
  }>(),
  {
    targetAccount: null,
  }
);

const emit = defineEmits<{
  /** 同步显隐 */
  (event: 'update:open', value: boolean): void;
  /** 重置完成通知父页面提示 */
  (event: 'confirmed', account: AdminAccount): void;
}>();

const formRef = ref<FormInstance | null>(null);
const submitting = shallowRef(false);

const formState = reactive({
  newPassword: '',
  confirmPassword: '',
});

const rules: Record<string, Rule[]> = {
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度为 6-32 位字符', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value: string) => {
        if (!value || value === formState.newPassword) {
          return Promise.resolve();
        }
        return Promise.reject(new Error('两次输入的密码不一致'));
      },
      trigger: 'blur',
    },
  ],
};

watch(
  () => props.open,
  (visible) => {
    if (!visible) {
      return;
    }
    formState.newPassword = '';
    formState.confirmPassword = '';
    formRef.value?.clearValidate();
  }
);

function handleCancel(): void {
  if (submitting.value) {
    return;
  }
  emit('update:open', false);
}

/**
 * 校验并调用后端接口重置目标管理员密码
 */
async function handleSubmit(): Promise<void> {
  if (!formRef.value || !props.targetAccount || submitting.value) {
    return;
  }
  try {
    await formRef.value.validate();
  } catch {
    return;
  }

  submitting.value = true;
  try {
    await adminUserApi.resetPassword(props.targetAccount.id, {
      newPassword: formState.newPassword,
    });
    emit('confirmed', props.targetAccount);
    emit('update:open', false);
  } catch {
    // 错误提示已由 axios 统一处理
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <a-modal
    :open="props.open"
    :title="props.targetAccount ? `重置密码 · ${props.targetAccount.username}` : '重置密码'"
    width="440px"
    :confirm-loading="submitting"
    :closable="!submitting"
    :mask-closable="!submitting"
    :destroy-on-close="true"
    @ok="handleSubmit"
    @cancel="handleCancel"
  >
    <a-form ref="formRef" :model="formState" :rules="rules" layout="vertical" class="reset-pwd-form">
      <a-form-item label="新登录密码" name="newPassword">
        <a-input-password
          v-model:value="formState.newPassword"
          placeholder="请输入 6-32 位新密码"
          autocomplete="new-password"
        />
      </a-form-item>

      <a-form-item label="确认新密码" name="confirmPassword">
        <a-input-password
          v-model:value="formState.confirmPassword"
          placeholder="请再次输入新密码"
          autocomplete="new-password"
        />
      </a-form-item>
    </a-form>
  </a-modal>
</template>

<style scoped lang="less">
.reset-pwd-form {
  padding-top: 8px;
}
</style>
