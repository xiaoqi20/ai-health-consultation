<script setup lang="ts">
/**
 * 个人中心：采用 Ant Design Pro / SmartAdmin 经典左导航右面板极简布局
 */
import { computed, onMounted, reactive, shallowRef } from 'vue';
import { useRouter } from 'vue-router';
import { message } from 'ant-design-vue';
import type { Rule } from 'ant-design-vue/es/form';
import { LockOutlined, ReloadOutlined, UserOutlined } from '@ant-design/icons-vue';
import adminAvatarUrl from '/@/assets/images/avatar/admin-avatar.jpg';
import { loginApi } from '/@/api/system/login-api';
import { useUserStore } from '/@/store/modules/system/user';

const router = useRouter();
const userStore = useUserStore();

/** 基本资料表单 */
const profileForm = reactive({
  realName: userStore.admin?.realName ?? '',
});

/** 同步与保存状态 */
const syncing = shallowRef(false);
const saving = shallowRef(false);

/** 表单校验规则 */
const rules: Record<string, Rule[]> = {
  realName: [
    { required: true, message: '请输入管理员姓名', trigger: 'blur' },
    { min: 2, max: 64, message: '姓名长度为 2-64 个字符', trigger: 'blur' },
  ],
};

/** 最近登录时间 */
const lastLoginText = computed(() => {
  const raw = userStore.admin?.lastLoginAt;
  return raw ? raw.replace('T', ' ') : '-';
});

/**
 * 同步最新管理员资料
 */
async function syncProfile(showToast = false): Promise<void> {
  syncing.value = true;
  try {
    const profile = await loginApi.getCurrentAdmin();
    userStore.setAdminInfo(profile);
    profileForm.realName = profile.realName;
    if (showToast) {
      message.success('已同步最新资料');
    }
  } catch {
    // 统一错误提示已由 axios 处理
  } finally {
    syncing.value = false;
  }
}

/**
 * 保存姓名修改
 */
async function handleSave(): Promise<void> {
  saving.value = true;
  try {
    const updated = await loginApi.updateProfile({
      realName: profileForm.realName.trim(),
    });
    userStore.setAdminInfo(updated);
    profileForm.realName = updated.realName;
    message.success('保存成功');
  } catch {
    // 统一错误提示已由 axios 处理
  } finally {
    saving.value = false;
  }
}

/**
 * 左侧子导航切换
 */
function handleSideNav(info: { key: string | number }): void {
  if (String(info.key) === 'password') {
    void router.push('/account/password');
  }
}

onMounted(() => {
  void syncProfile(false);
});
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
          :selected-keys="['profile']"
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

      <!-- 右侧基本资料表单面板 -->
      <main class="account-main">
        <div class="panel-header">
          <h3 class="panel-title">基本资料</h3>
          <a-button size="small" :loading="syncing" @click="syncProfile(true)">
            <template #icon>
              <ReloadOutlined />
            </template>
            刷新
          </a-button>
        </div>

        <a-descriptions :column="2" size="small" class="meta-descriptions">
          <a-descriptions-item label="管理员 ID">{{ userStore.admin?.adminId ?? '-' }}</a-descriptions-item>
          <a-descriptions-item label="账号状态">
            <a-badge
              :status="userStore.admin?.status === 'ACTIVE' ? 'success' : 'error'"
              :text="userStore.admin?.status === 'ACTIVE' ? '正常启用' : '已禁用'"
            />
          </a-descriptions-item>
          <a-descriptions-item label="登录账号">{{ userStore.admin?.username ?? '-' }}</a-descriptions-item>
          <a-descriptions-item label="角色编码">{{ userStore.admin?.roleCode ?? '-' }}</a-descriptions-item>
          <a-descriptions-item label="最近登录" :span="2">{{ lastLoginText }}</a-descriptions-item>
        </a-descriptions>

        <a-divider class="panel-divider" />

        <a-form
          :model="profileForm"
          :rules="rules"
          layout="vertical"
          class="setting-form"
          @finish="handleSave"
        >
          <a-form-item label="管理员姓名" name="realName">
            <a-input
              v-model:value="profileForm.realName"
              placeholder="请输入管理员姓名"
              :maxlength="64"
              allow-clear
            />
          </a-form-item>

          <a-form-item class="submit-item">
            <a-button type="primary" html-type="submit" :loading="saving">更新基本信息</a-button>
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
  display: flex;
  align-items: center;
  justify-content: space-between;
  max-width: 520px;
  margin-bottom: 20px;
}

.panel-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: #1d2129;
}

.meta-descriptions {
  max-width: 520px;
}

.panel-divider {
  max-width: 520px;
  margin: 20px 0;
}

.setting-form {
  max-width: 400px;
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
