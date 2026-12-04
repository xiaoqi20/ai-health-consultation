<script setup lang="ts">
/**
 * 管理员登录页：极简居中卡片风格（无图形验证码与国密加解密）
 */
import { reactive, shallowRef } from 'vue';
import { useRouter } from 'vue-router';
import { message } from 'ant-design-vue';
import type { Rule } from 'ant-design-vue/es/form';
import { LockOutlined, UserOutlined } from '@ant-design/icons-vue';
import BrandLogo from '/@/components/support/brand-logo/index.vue';
import { loginApi } from '/@/api/system/login-api';
import { useUserStore } from '/@/store/modules/system/user';
import { HOME_PAGE_PATH } from '/@/constants/common-const';
import LocalStorageKeyConst from '/@/constants/local-storage-key-const';
import { localRead, localRemove, localSave } from '/@/utils/local-util';

const router = useRouter();
const userStore = useUserStore();

const rememberedUser = localRead(LocalStorageKeyConst.REMEMBER_USERNAME);

/** 登录表单数据 */
const form = reactive({
  username: rememberedUser,
  password: '',
});

/** 是否记住登录账号（仅记用户名，不存密码） */
const rememberUsername = shallowRef(Boolean(rememberedUser));
/** 登录提交进行中 */
const loading = shallowRef(false);

/** 表单校验规则 */
const rules: Record<string, Rule[]> = {
  username: [
    { required: true, message: '请输入管理员账号', trigger: 'blur' },
    { min: 3, max: 64, message: '管理员账号长度为 3-64 个字符', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入登录密码', trigger: 'blur' },
    { min: 6, max: 64, message: '登录密码长度为 6-64 个字符', trigger: 'blur' },
  ],
};

/**
 * 提交登录并写入管理员会话
 */
async function handleSubmit(): Promise<void> {
  const cleanUsername = form.username.trim();
  loading.value = true;
  try {
    const result = await loginApi.login({
      username: cleanUsername,
      password: form.password,
    });
    if (rememberUsername.value) {
      localSave(LocalStorageKeyConst.REMEMBER_USERNAME, cleanUsername);
    } else {
      localRemove(LocalStorageKeyConst.REMEMBER_USERNAME);
    }
    userStore.setLoginInfo(result.token, result.admin);
    message.success('欢迎回来，' + result.admin.realName);
    await router.replace(HOME_PAGE_PATH);
  } catch {
    // 统一错误提示已由 axios 拦截器处理
  } finally {
    loading.value = false;
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-container">
      <div class="login-brand">
        <BrandLogo :size="44" />
        <h1 class="brand-title">AI 健康问诊管理后台</h1>
        <p class="brand-subtitle">智医云内容与运营控制台</p>
      </div>

      <a-card :bordered="false" class="login-card">
        <a-form :model="form" :rules="rules" layout="vertical" @finish="handleSubmit">
          <a-form-item label="账号" name="username">
            <a-input
              v-model:value="form.username"
              size="large"
              placeholder="请输入管理员账号"
              allow-clear
              autocomplete="username"
            >
              <template #prefix>
                <UserOutlined class="input-icon" />
              </template>
            </a-input>
          </a-form-item>

          <a-form-item label="密码" name="password">
            <a-input-password
              v-model:value="form.password"
              size="large"
              placeholder="请输入登录密码"
              autocomplete="current-password"
            >
              <template #prefix>
                <LockOutlined class="input-icon" />
              </template>
            </a-input-password>
          </a-form-item>

          <div class="login-options">
            <a-checkbox v-model:checked="rememberUsername">记住账号</a-checkbox>
          </div>

          <a-button type="primary" html-type="submit" size="large" block :loading="loading">
            登录
          </a-button>
        </a-form>
      </a-card>
    </div>
  </div>
</template>

<style scoped lang="less">
.login-page {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 24px;
  background: #f3f6fb;
}

.login-container {
  width: 100%;
  max-width: 396px;
}

.login-brand {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  margin-bottom: 24px;
}

.brand-title {
  margin: 14px 0 6px;
  font-size: 22px;
  font-weight: 700;
  color: #1d2129;
}

.brand-subtitle {
  margin: 0;
  font-size: 13px;
  color: #86909c;
}

.login-card {
  border-radius: 14px;
  box-shadow: 0 10px 30px rgba(15, 42, 85, 0.06);

  :deep(.ant-card-body) {
    padding: 28px;
  }
}

.input-icon {
  color: #94a3b8;
}

.login-options {
  margin-bottom: 18px;
}
</style>
