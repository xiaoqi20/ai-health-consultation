<!-- 管理员登录页：账号密码登录，无图形验证码与国密加解密 -->
<template>
  <div class="login-page">
    <div class="login-panel">
      <div class="login-brand">
        <img :src="logoUrl" class="brand-logo" alt="AI 健康问诊管理后台" />
        <h1 class="brand-title">AI 健康问诊管理后台</h1>
        <p class="brand-desc">医疗知识库、健康内容与运营数据的一体化管理平台</p>
      </div>

      <a-card class="login-card" :bordered="false">
        <h2 class="login-title">管理员登录</h2>
        <p class="login-subtitle">仅限已授权的运营与内容管理员使用</p>
        <a-form :model="form" :rules="rules" layout="vertical" @finish="handleSubmit">
          <a-form-item label="账号" name="username">
            <a-input v-model:value="form.username" size="large" placeholder="请输入管理员账号" allow-clear>
              <template #prefix>
                <UserOutlined />
              </template>
            </a-input>
          </a-form-item>
          <a-form-item label="密码" name="password">
            <a-input-password v-model:value="form.password" size="large" placeholder="请输入登录密码">
              <template #prefix>
                <LockOutlined />
              </template>
            </a-input-password>
          </a-form-item>
          <a-button type="primary" html-type="submit" size="large" block :loading="loading">登录</a-button>
        </a-form>
      </a-card>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { message } from 'ant-design-vue';
import type { Rule } from 'ant-design-vue/es/form';
import { LockOutlined, UserOutlined } from '@ant-design/icons-vue';
import logoUrl from '/@/assets/images/logo/logo.png';
import { loginApi } from '/@/api/system/login-api';
import { useUserStore } from '/@/store/modules/system/user';
import { HOME_PAGE_PATH } from '/@/constants/common-const';

const router = useRouter();
const userStore = useUserStore();

/** 登录表单数据 */
const form = reactive({
  username: '',
  password: '',
});

/** 登录表单校验规则 */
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

/** 登录请求进行中 */
const loading = ref(false);

/**
 * 提交登录：成功后写入登录态并进入工作台
 */
async function handleSubmit(): Promise<void> {
  loading.value = true;
  try {
    const result = await loginApi.login({
      username: form.username.trim(),
      password: form.password,
    });
    userStore.setLoginInfo(result.token, result.admin);
    message.success('登录成功');
    await router.replace(HOME_PAGE_PATH);
  } catch {
    // 具体错误提示已由 axios 统一弹出，这里只结束加载状态
  } finally {
    loading.value = false;
  }
}
</script>

<style scoped lang="less">
.login-page {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 24px;
  background: linear-gradient(135deg, #0f2847 0%, #184b86 55%, #2a7fb8 100%);
}

.login-panel {
  display: flex;
  align-items: center;
  gap: 64px;
  width: 100%;
  max-width: 980px;
}

.login-brand {
  flex: 1;
  color: #fff;
}

.brand-logo {
  width: 56px;
  height: 56px;
  margin-bottom: 20px;
}

.brand-title {
  margin: 0 0 12px;
  color: #fff;
  font-size: 30px;
  font-weight: 700;
}

.brand-desc {
  margin: 0;
  color: rgba(255, 255, 255, 0.78);
  font-size: 15px;
  line-height: 1.8;
}

.login-card {
  width: 380px;
  flex-shrink: 0;
  border-radius: 10px;
  box-shadow: 0 18px 48px rgba(0, 0, 0, 0.24);
}

.login-title {
  margin: 0 0 6px;
  font-size: 20px;
  font-weight: 600;
}

.login-subtitle {
  margin: 0 0 24px;
  color: #8c8c8c;
  font-size: 13px;
}

@media (max-width: 768px) {
  .login-panel {
    flex-direction: column;
    gap: 32px;
  }

  .login-brand {
    text-align: center;
  }

  .login-card {
    width: 100%;
    max-width: 380px;
  }
}
</style>
