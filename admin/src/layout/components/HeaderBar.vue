<script setup lang="ts">
/**
 * 管理端顶部控制栏：折叠控制、层级面包屑、快捷菜单直达、主题与全屏切换、管理员档案入口
 */
import { computed, onBeforeUnmount, onMounted, shallowRef } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  BgColorsOutlined,
  FullscreenExitOutlined,
  FullscreenOutlined,
  HomeOutlined,
  LockOutlined,
  LogoutOutlined,
  MenuFoldOutlined,
  MenuUnfoldOutlined,
  ReloadOutlined,
  SearchOutlined,
  UserOutlined,
} from '@ant-design/icons-vue';
import { message } from 'ant-design-vue';
import adminAvatarUrl from '/@/assets/images/avatar/admin-avatar.jpg';
import { findMenuEntryByPath, getFlatMenuEntries } from '/@/router/menu';
import { useUserStore } from '/@/store/modules/system/user';
import { loginApi } from '/@/api/system/login-api';
import { HOME_PAGE_PATH, PAGE_PATH_LOGIN } from '/@/constants/common-const';

const props = defineProps<{
  /** 左侧菜单是否折叠 */
  collapsed: boolean;
  /** 当前侧边栏明暗风格 */
  sidebarTheme: 'light' | 'dark';
}>();

const emit = defineEmits<{
  /** 切换菜单折叠 */
  (event: 'toggle-collapse'): void;
  /** 切换侧边栏明暗主题 */
  (event: 'toggle-theme'): void;
  /** 刷新当前路由视图 */
  (event: 'refresh-page'): void;
}>();

const route = useRoute();
const router = useRouter();
const userStore = useUserStore();

/** 快捷跳转框绑定值 */
const quickRoute = shallowRef<string | undefined>(undefined);
/** 浏览器全屏状态 */
const isFullscreen = shallowRef(false);

/** 所有可搜索跳转的菜单项 */
const quickMenuOptions = computed(() =>
  getFlatMenuEntries().map((item) => ({
    value: item.path,
    label: item.parentTitle ? `${item.parentTitle} / ${item.title}` : item.title,
  }))
);

/** 当前路由对应的菜单层级信息 */
const currentMenuEntry = computed(() => findMenuEntryByPath(route.path));

/** 当前页面标题 */
const currentPageTitle = computed(
  () => currentMenuEntry.value?.title ?? (route.meta.title ? String(route.meta.title) : '工作台')
);

/**
 * 同步浏览器全屏状态变化
 */
function handleFullscreenChange(): void {
  isFullscreen.value = Boolean(document.fullscreenElement);
}

onMounted(() => {
  document.addEventListener('fullscreenchange', handleFullscreenChange);
});

onBeforeUnmount(() => {
  document.removeEventListener('fullscreenchange', handleFullscreenChange);
});

/**
 * 切换浏览器全屏
 */
function toggleFullscreen(): void {
  if (document.fullscreenElement) {
    void document.exitFullscreen();
    return;
  }
  void document.documentElement.requestFullscreen();
}

/**
 * 快捷菜单下拉选中后跳转到目标页面
 *
 * @param value 选中路由路径
 */
function handleQuickJump(value: unknown): void {
  const path = typeof value === 'string' ? value : '';
  if (path && path !== route.path) {
    void router.push(path);
  }
  quickRoute.value = undefined;
}

/**
 * 下拉筛选匹配菜单中文名与路径
 *
 * @param input 用户输入关键字
 * @param option 选项对象
 * @returns 是否匹配
 */
function filterMenuOption(input: string, option?: { label?: unknown; value?: unknown }): boolean {
  const kw = input.trim().toLowerCase();
  if (!kw) {
    return true;
  }
  const label = String(option?.label ?? '').toLowerCase();
  const value = String(option?.value ?? '').toLowerCase();
  return label.includes(kw) || value.includes(kw);
}

/**
 * 顶部管理员下拉菜单操作
 *
 * @param info 菜单项事件
 */
async function handleUserMenuClick(info: { key: string | number }): Promise<void> {
  const key = String(info.key);
  if (key === 'account') {
    if (route.path !== '/account') {
      void router.push('/account');
    }
    return;
  }
  if (key === 'password') {
    if (route.path !== '/account/password') {
      void router.push('/account/password');
    }
    return;
  }
  if (key !== 'logout') {
    return;
  }
  try {
    await loginApi.logout();
  } catch {
    // 后端退出接口异常也要清理本地登录态，避免停留在失效页面
  }
  userStore.logout();
  message.success('已安全退出登录');
  await router.replace(PAGE_PATH_LOGIN);
}
</script>

<template>
  <a-layout-header class="med-header">
    <div class="header-left">
      <a-tooltip :title="props.collapsed ? '展开菜单' : '收起菜单'">
        <a-button type="text" class="icon-trigger" @click="emit('toggle-collapse')">
          <MenuUnfoldOutlined v-if="props.collapsed" />
          <MenuFoldOutlined v-else />
        </a-button>
      </a-tooltip>

      <a-breadcrumb class="med-breadcrumb">
        <a-breadcrumb-item>
          <a href="#/home" class="crumb-home" @click.prevent="router.push(HOME_PAGE_PATH)">
            <HomeOutlined />
            <span>智医云</span>
          </a>
        </a-breadcrumb-item>
        <a-breadcrumb-item v-if="currentMenuEntry?.parentTitle">
          {{ currentMenuEntry.parentTitle }}
        </a-breadcrumb-item>
        <a-breadcrumb-item class="crumb-current">{{ currentPageTitle }}</a-breadcrumb-item>
      </a-breadcrumb>
    </div>

    <div class="header-right">
      <!-- 菜单快捷检索直达 -->
      <a-select
        v-model:value="quickRoute"
        show-search
        allow-clear
        placeholder="快速跳转菜单..."
        class="quick-search-select"
        :options="quickMenuOptions"
        :filter-option="filterMenuOption"
        @select="handleQuickJump"
      >
        <template #suffixIcon>
          <SearchOutlined />
        </template>
      </a-select>

      <a-tooltip title="刷新当前页">
        <a-button type="text" class="icon-trigger" @click="emit('refresh-page')">
          <ReloadOutlined />
        </a-button>
      </a-tooltip>

      <a-tooltip :title="props.sidebarTheme === 'light' ? '切换深海暗色菜单' : '切换清透浅色菜单'">
        <a-button type="text" class="icon-trigger" @click="emit('toggle-theme')">
          <BgColorsOutlined />
        </a-button>
      </a-tooltip>

      <a-tooltip :title="isFullscreen ? '退出全屏' : '全屏显示'">
        <a-button type="text" class="icon-trigger" @click="toggleFullscreen">
          <FullscreenExitOutlined v-if="isFullscreen" />
          <FullscreenOutlined v-else />
        </a-button>
      </a-tooltip>

      <a-dropdown placement="bottomRight">
        <div class="admin-pill">
          <a-avatar :size="30" :src="adminAvatarUrl" class="admin-avatar" />
          <div class="admin-meta">
            <span class="admin-name">{{ userStore.admin?.realName ?? '管理员' }}</span>
          </div>
        </div>
        <template #overlay>
          <a-menu @click="handleUserMenuClick">
            <a-menu-item key="account">
              <UserOutlined />
              <span>个人中心</span>
            </a-menu-item>
            <a-menu-item key="password">
              <LockOutlined />
              <span>修改密码</span>
            </a-menu-item>
            <a-menu-divider />
            <a-menu-item key="logout">
              <LogoutOutlined />
              <span>退出登录</span>
            </a-menu-item>
          </a-menu>
        </template>
      </a-dropdown>
    </div>
  </a-layout-header>
</template>

<style scoped lang="less">
.med-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  height: 60px;
  padding: 0 20px;
  background: rgba(255, 255, 255, 0.92);
  backdrop-filter: blur(10px);
  border-bottom: 1px solid #e7edf6;
  position: sticky;
  top: 0;
  z-index: 15;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.icon-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 8px;
  color: #475569;
  font-size: 16px;

  &:hover {
    background: #eef4ff;
    color: #165dff;
  }
}

.med-breadcrumb {
  font-size: 13px;
}

.crumb-home {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: #64748b;

  &:hover {
    color: #165dff;
  }
}

.crumb-current {
  font-weight: 600;
  color: #1e293b;
}

.quick-search-select {
  width: 196px;
}

.admin-pill {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 4px 10px 4px 4px;
  border-radius: 999px;
  cursor: pointer;
  transition: background 0.2s ease;

  &:hover {
    background: #f1f5f9;
  }
}

.admin-avatar {
  flex-shrink: 0;
  border: 1px solid #e2e8f0;
}

.admin-meta {
  display: flex;
  flex-direction: column;
}

.admin-name {
  font-size: 13px;
  font-weight: 600;
  color: #1e293b;
  line-height: 1.2;
}

@media (max-width: 960px) {
  .quick-search-select {
    display: none;
  }
}
</style>
