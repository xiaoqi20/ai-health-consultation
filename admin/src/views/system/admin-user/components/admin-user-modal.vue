<script setup lang="ts">
/**
 * 管理员账号新增与编辑弹窗
 */
import { computed, reactive, ref, shallowRef, watch } from 'vue';
import type { FormInstance, Rule } from 'ant-design-vue/es/form';
import {
  ADMIN_ACCOUNT_STATUS_OPTIONS,
  ADMIN_ROLE_OPTIONS,
  type AdminAccountStatus,
  type AdminRoleCode,
} from '/@/constants/business/medical-const';
import type {
  AdminAccount,
  CreateAdminAccountForm,
  UpdateAdminAccountForm,
} from '/@/api/system/admin-user-api';

const props = withDefaults(
  defineProps<{
    /** 是否显示弹窗 */
    open: boolean;
    /** 编辑中的管理员账号 */
    editingAccount?: AdminAccount | null;
    /** 是否为当前登录管理员自身 */
    isSelfAccount?: boolean;
  }>(),
  {
    editingAccount: null,
    isSelfAccount: false,
  }
);

const emit = defineEmits<{
  /** 同步显隐 */
  (event: 'update:open', value: boolean): void;
  /** 新增提交 */
  (event: 'create', payload: CreateAdminAccountForm): void;
  /** 编辑提交 */
  (event: 'update', id: number, payload: UpdateAdminAccountForm): void;
}>();

const formRef = ref<FormInstance | null>(null);
const submitting = shallowRef(false);

const formState = reactive<{
  username: string;
  password: string;
  realName: string;
  roleCode: AdminRoleCode;
  status: AdminAccountStatus;
}>({
  username: '',
  password: '',
  realName: '',
  roleCode: 'CONTENT_ADMIN',
  status: 'ACTIVE',
});

const isEdit = computed(() => Boolean(props.editingAccount));

const rules = computed<Record<string, Rule[]>>(() => ({
  username: [
    { required: true, message: '请输入登录账号', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]{3,32}$/, message: '账号需为 3-32 位字母、数字或下划线', trigger: 'blur' },
  ],
  password: isEdit.value
    ? []
    : [
        { required: true, message: '请输入初始登录密码', trigger: 'blur' },
        { min: 6, max: 32, message: '密码长度为 6-32 位字符', trigger: 'blur' },
      ],
  realName: [
    { required: true, message: '请输入管理员姓名', trigger: 'blur' },
    { min: 2, max: 64, message: '姓名长度为 2-64 位字符', trigger: 'blur' },
  ],
  roleCode: [{ required: true, message: '请选择角色', trigger: 'change' }],
}));

watch(
  () => props.open,
  (visible) => {
    if (!visible) {
      return;
    }
    if (props.editingAccount) {
      formState.username = props.editingAccount.username;
      formState.password = '';
      formState.realName = props.editingAccount.realName;
      formState.roleCode = props.editingAccount.roleCode;
      formState.status = props.editingAccount.status;
      formRef.value?.clearValidate();
      return;
    }

    formState.username = '';
    formState.password = '';
    formState.realName = '';
    formState.roleCode = 'CONTENT_ADMIN';
    formState.status = 'ACTIVE';
    formRef.value?.clearValidate();
  }
);

function handleCancel(): void {
  emit('update:open', false);
}

async function handleSubmit(): Promise<void> {
  if (!formRef.value) {
    return;
  }
  try {
    await formRef.value.validate();
  } catch {
    return;
  }

  submitting.value = true;
  try {
    if (props.editingAccount) {
      emit('update', props.editingAccount.id, {
        realName: formState.realName.trim(),
        roleCode: formState.roleCode,
        status: formState.status,
      });
    } else {
      emit('create', {
        username: formState.username.trim(),
        password: formState.password,
        realName: formState.realName.trim(),
        roleCode: formState.roleCode,
        status: formState.status,
      });
    }
    emit('update:open', false);
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <a-modal
    :open="props.open"
    :title="isEdit ? `编辑管理员 · ${props.editingAccount?.username}` : '新增管理员账号'"
    width="480px"
    :confirm-loading="submitting"
    :destroy-on-close="true"
    @ok="handleSubmit"
    @cancel="handleCancel"
  >
    <a-form ref="formRef" :model="formState" :rules="rules" layout="vertical" class="account-modal-form">
      <a-form-item label="登录账号" name="username">
        <a-input
          v-model:value="formState.username"
          :disabled="isEdit"
          placeholder="例如：content_editor"
          autocomplete="off"
        />
      </a-form-item>

      <a-form-item v-if="!isEdit" label="初始密码" name="password">
        <a-input-password
          v-model:value="formState.password"
          placeholder="请输入 6-32 位初始密码"
          autocomplete="new-password"
        />
      </a-form-item>

      <a-form-item label="管理员姓名" name="realName">
        <a-input v-model:value="formState.realName" placeholder="请输入真实姓名或岗位称呼" />
      </a-form-item>

      <a-row :gutter="16">
        <a-col :span="12">
          <a-form-item label="角色权限" name="roleCode">
            <a-select
              v-model:value="formState.roleCode"
              :options="ADMIN_ROLE_OPTIONS"
              :disabled="props.isSelfAccount"
            />
          </a-form-item>
        </a-col>
        <a-col :span="12">
          <a-form-item label="账号状态" name="status">
            <a-select
              v-model:value="formState.status"
              :options="ADMIN_ACCOUNT_STATUS_OPTIONS"
              :disabled="props.isSelfAccount"
            />
          </a-form-item>
        </a-col>
      </a-row>
    </a-form>
  </a-modal>
</template>

<style scoped lang="less">
.account-modal-form {
  padding-top: 8px;
}
</style>
