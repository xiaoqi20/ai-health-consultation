<!-- 管理端主框架：左侧静态医疗菜单 + 顶部信息栏 + 内容区 -->
<template>
  <a-layout class="admin-layout">
    <a-layout-sider v-model:collapsed="collapsed" :trigger="null" collapsible :width="232" theme="dark">
      <div class="logo">
        <img :src="logoUrl" class="logo-img" alt="AI 健康问诊管理后台" />
        <span v-show="!collapsed" class="logo-text">AI 健康问诊管理后台</span>
      </div>
      <a-menu
        v-model:selected-keys="selectedKeys"
        v-model:open-keys="openKeys"
        theme="dark"
        mode="inline"
        @click="handleMenuClick"
      >
        <template v-for="menu in menuConfig" :key="menu.path ?? menu.title">
          <a-sub-menu v-if="menu.children" :key="menu.path ?? menu.title">
            <template #icon>
              <component :is="menu.icon" />
            </template>
            <template #title>{{ menu.title }}</template>
            <a-menu-item v-for="child in menu.children" :key="child.path ?? child.title">
              {{ child.title }}
            </a-menu-item>
          </a-sub-menu>
          <a-menu-item v-else :key="menu.path ?? menu.title">
            <template #icon>
              <component :is="menu.icon" />
            </template>
            <span>{{ menu.title }}</span>
          </a-menu-item>
        </template>
      </a-menu>
    </a-layout-sider>

    <a-layout>
      <a-layout-header class="header">
        <a-button type="text" class="collapse-btn" @click="collapsed = !collapsed">
          <MenuUnfoldOutlined v-if="collapsed" />
          <MenuFoldOutlined v-else />
        </a-button>
        <a-breadcrumb class="breadcrumb">
          <a-breadcrumb-item>管理后台</a-breadcrumb-item>
          <a-breadcrumb-item>{{ currentTitle }}</a-breadcrumb-item>
        </a-breadcrumb>
        <div class="header-right">
          <a-tag color="blue">{{ userStore.roleLabel }}</a-tag>
          <a-dropdown>
            <a class="admin-entry" @click.prevent>
              <UserOutlined />
              <span>{{ userStore.admin?.realName ?? '管理员' }}</span>
            </a>
            <template #overlay>
              <a-menu @click="handleUserMenu">
                <a-menu-item key="logout">退出登录</a-menu-item>
              </a-menu>
            </template>
          </a-dropdown>
        </div>
      </a-layout-header>

      <a-layout-content class="content">
        <router-view />
      </a-layout-content>
    </a-layout>
  </a-layout>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { MenuFoldOutlined, MenuUnfoldOutlined, UserOutlined } from '@ant-design/icons-vue';
import { message } from 'ant-design-vue';
import logoUrl from '/@/assets/images/logo/logo.png';
import { menuConfig } from '/@/router/menu';
import { useUserStore } from '/@/store/modules/system/user';
import { loginApi } from '/@/api/system/login-api';
import { PAGE_PATH_LOGIN } from '/@/constants/common-const';

const route = useRoute();
const router = useRouter();
const userStore = useUserStore();

/** 左侧菜单是否折叠 */
const collapsed = ref(false);
/** 当前选中菜单项 */
const selectedKeys = ref<string[]>([]);
/** 当前展开的父级菜单 */
const openKeys = ref<string[]>([]);
/** 顶部面包屑展示的当前页面名 */
const currentTitle = computed(() => route.meta.title ?? '工作台');

/**
 * 根据当前路由同步菜单选中项与展开项
 *
 * @param path 当前路由路径
 */
function syncMenuState(path: string): void {
  selectedKeys.value = [path];
  const parent = menuConfig.find((menu) => menu.children?.some((child) => child.path === path));
  if (parent) {
    const parentKey = parent.path ?? parent.title;
    if (!openKeys.value.includes(parentKey)) {
      openKeys.value = [...openKeys.value, parentKey];
    }
  }
}

watch(
  () => route.path,
  (path) => syncMenuState(path),
  { immediate: true }
);

/**
 * 点击菜单跳转页面
 *
 * @param info 菜单点击事件
 */
function handleMenuClick(info: { key: string | number }): void {
  const key = String(info.key);
  if (key.startsWith('/') && key !== route.path) {
    void router.push(key);
  }
}

/**
 * 顶部管理员下拉菜单操作：退出登录
 *
 * @param info 菜单点击事件
 */
async function handleUserMenu(info: { key: string | number }): Promise<void> {
  if (String(info.key) !== 'logout') {
    return;
  }
  try {
    await loginApi.logout();
  } catch {
    // 后端退出接口异常也要清理本地登录态，避免停留在失效页面
  }
  userStore.logout();
  message.success('已退出登录');
  await router.replace(PAGE_PATH_LOGIN);
}
</script>

<style scoped lang="less">
.admin-layout {
  min-height: 100vh;
}

.logo {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 56px;
  padding: 0 16px;
  overflow: hidden;
}

.logo-img {
  width: 32px;
  height: 32px;
  flex-shrink: 0;
}

.logo-text {
  color: #fff;
  font-size: 15px;
  font-weight: 600;
  white-space: nowrap;
}

.header {
  display: flex;
  align-items: center;
  gap: 12px;
  height: 56px;
  padding: 0 16px;
  background: #fff;
  box-shadow: 0 1px 4px rgba(0, 21, 41, 0.08);
}

.collapse-btn {
  font-size: 16px;
}

.breadcrumb {
  flex: 1;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.admin-entry {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: rgba(0, 0, 0, 0.75);
}

.content {
  margin: 16px;
  padding: 16px;
  background: #fff;
  border-radius: 6px;
  min-height: calc(100vh - 88px);
}
</style>
