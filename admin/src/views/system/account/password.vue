<script setup lang="ts">
/**
 * 修改密码页面：沿用个人设置左导航右面板极简结构
 */
import { computed, reactive, ref, shallowRef } from 'vue';
import { useRouter } from 'vue-router';
import { message, type FormInstance } from 'ant-design-vue';
import type { Rule } from 'ant-design-vue/es/form';
import { LockOutlined, UserOutlined } from '@ant-design/icons-vue';
import adminAvatarUrl from '/@/assets/images/avatar/admin-avatar.jpg';
import { loginApi } from '/@/api/system/login-api';
import { useUserStore } from '/@/store/modules/system/user';
import { PAGE_PATH_LOGIN } from '/@/constants/common-const';

const router = useRouter();
const userStore = useUserStore();

const formRef = ref<FormInstance | null>(null);

/** 修改密码表单 */
const passwordForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
});

/** 提交进行中 */
const submitting = shallowRef(false);

/** 密码强度计算 */
const passwordStrength = computed(() => {
  const pwd = passwordForm.newPassword;
  if (!pwd) {
    return { percent: 0, label: '', color: '#E2E8F0' };
  }
  let score = 0;
  if (pwd.length >= 6) score += 25;
  if (pwd.length >= 10) score += 15;
  if (/[a-z]/.test(pwd)) score += 15;
  if (/[A-Z]/.test(pwd)) score += 15;
  if (/\d/.test(pwd)) score += 15;
  if (/[^a-zA-Z0-9]/.test(pwd)) score += 15;

  if (score < 45) {
    return { percent: 35, label: '弱', color: '#DC2626' };
  }
  if (score < 75) {
    return { percent: 68, label: '中', color: '#D97706' };
  }
  return { percent: 100, label: '强', color: '#16A34A' };
});

/** 表单校验规则 */
const rules: Record<string, Rule[]> = {
  oldPassword: [
    { required: true, message: '请输入当前登录密码', trigger: 'blur' },
    { min: 6, max: 64, message: '密码长度为 6-64 个字符', trigger: 'blur' },
  ],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 64, message: '新密码长度为 6-64 个字符', trigger: 'blur' },
    {
      validator: (_rule, value: string) => {
        if (value && value === passwordForm.oldPassword) {
          return Promise.reject(new Error('新密码不能与原密码相同'));
        }
        return Promise.resolve();
      },
      trigger: 'blur',
    },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value: string) => {
        if (value !== passwordForm.newPassword) {
          return Promise.reject(new Error('两次输入的新密码不一致'));
        }
        return Promise.resolve();
      },
      trigger: 'blur',
    },
  ],
};

/**
 * 提交修改密码并退出重新登录
 */
async function handleSubmit(): Promise<void> {
  submitting.value = true;
  try {
    await loginApi.changePassword({
      oldPassword: passwordForm.oldPassword,
      newPassword: passwordForm.newPassword,
    });
    message.success('密码修改成功，请重新登录');
    userStore.logout();
    await router.replace(PAGE_PATH_LOGIN);
  } catch {
    // 统一错误提示已由 axios 处理
  } finally {
    submitting.value = false;
  }
}

/**
 * 重置表单
 */
function handleReset(): void {
  formRef.value?.resetFields();
}

/**
 * 左侧子导航切换
 */
function handleSideNav(info: { key: string | number }): void {
  if (String(info.key) === 'profile') {
    void router.push('/account');
  }
}
</script>

<template>
  <a-card :bordered="false" class="account-shell-card">
    <div class="account-layout">
      <!-- 左侧设置导航 -->
      <aside class="account-aside">
        <div class="aside-user">
          <a-avatar :size="44" :src="adminAvatarUrl" class="aside-avatar" />
          <div class="aside-user-meta">
            <div class="aside-user-name">{{ userStore.admin?.realName ?? '管理员' }}</div>
            <div class="aside-user-role">{{ userStore.roleLabel }}</div>
          </div>
        </div>

        <a-menu
          :selected-keys="['password']"
          mode="inline"
          class="aside-menu"
          @click="handleSideNav"
        >
          <a-menu-item key="profile">
            <template #icon>
              <UserOutlined />
            </template>
            基本资料
          </a-menu-item>
          <a-menu-item key="password">
            <template #icon>
              <LockOutlined />
            </template>
            修改密码
          </a-menu-item>
        </a-menu>
      </aside>

      <!-- 右侧改密表单面板 -->
      <main class="account-main">
        <div class="panel-header">
          <h3 class="panel-title">修改密码</h3>
          <p class="panel-note">修改成功后当前登录态将失效，需使用新密码重新登录。</p>
        </div>

        <a-form
          ref="formRef"
          :model="passwordForm"
          :rules="rules"
          layout="vertical"
          class="setting-form"
          @finish="handleSubmit"
        >
          <a-form-item label="当前密码" name="oldPassword">
            <a-input-password
              v-model:value="passwordForm.oldPassword"
              placeholder="请输入当前登录密码"
              autocomplete="new-password"
            />
          </a-form-item>

          <a-form-item label="新密码" name="newPassword">
            <a-input-password
              v-model:value="passwordForm.newPassword"
              placeholder="请输入 6-64 位新密码"
              autocomplete="new-password"
            />
          </a-form-item>

          <div v-if="passwordForm.newPassword" class="strength-row">
            <span class="strength-label">强度</span>
            <a-progress
              :percent="passwordStrength.percent"
              :stroke-color="passwordStrength.color"
              :show-info="false"
              size="small"
              class="strength-bar"
            />
            <span class="strength-text" :style="{ color: passwordStrength.color }">
              {{ passwordStrength.label }}
            </span>
          </div>

          <a-form-item label="确认新密码" name="confirmPassword">
            <a-input-password
              v-model:value="passwordForm.confirmPassword"
              placeholder="请再次输入新密码"
              autocomplete="new-password"
            />
          </a-form-item>

          <a-form-item class="submit-item">
            <a-space>
              <a-button type="primary" html-type="submit" :loading="submitting">确认修改</a-button>
              <a-button @click="handleReset">重置</a-button>
            </a-space>
          </a-form-item>
        </a-form>
      </main>
    </div>
  </a-card>
</template>

<style scoped lang="less">
.account-shell-card {
  border-radius: 12px;

  :deep(.ant-card-body) {
    padding: 0;
  }
}

.account-layout {
  display: flex;
  min-height: 500px;
}

.account-aside {
  width: 224px;
  flex-shrink: 0;
  padding: 20px 0;
  border-right: 1px solid #f0f0f0;
}

.aside-user {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 0 20px 18px;
  margin-bottom: 8px;
  border-bottom: 1px solid #f5f5f5;
}

.aside-avatar {
  border: 1px solid #e2e8f0;
  flex-shrink: 0;
}

.aside-user-meta {
  min-width: 0;
}

.aside-user-name {
  font-size: 15px;
  font-weight: 600;
  color: #1d2129;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.aside-user-role {
  font-size: 12px;
  color: #86909c;
}

.aside-menu {
  border-inline-end: none !important;
}

.account-main {
  flex: 1;
  min-width: 0;
  padding: 24px 32px;
}

.panel-header {
  margin-bottom: 20px;
}

.panel-title {
  margin: 0 0 4px;
  font-size: 18px;
  font-weight: 600;
  color: #1d2129;
}

.panel-note {
  margin: 0;
  font-size: 13px;
  color: #86909c;
}

.setting-form {
  max-width: 400px;
}

.strength-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: -10px 0 18px;
}

.strength-label {
  font-size: 12px;
  color: #64748b;
}

.strength-bar {
  flex: 1;
}

.strength-text {
  font-size: 12px;
  font-weight: 600;
}

.submit-item {
  margin-bottom: 0;
}

@media (max-width: 768px) {
  .account-layout {
    flex-direction: column;
  }

  .account-aside {
    width: 100%;
    border-right: none;
    border-bottom: 1px solid #f0f0f0;
  }

  .account-main {
    padding: 20px;
  }
}
</style>
