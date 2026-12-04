<script setup lang="ts">
/**
 * 管理端主框架：协调侧边栏菜单、顶部控制栏、多页签栏与呼吸感内容画布
 */
import { ref, shallowRef, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import SideMenu from './components/SideMenu.vue';
import HeaderBar from './components/HeaderBar.vue';
import MultiTabBar, { type TabItem } from './components/MultiTabBar.vue';
import { HOME_PAGE_PATH } from '/@/constants/common-const';
import LocalStorageKeyConst from '/@/constants/local-storage-key-const';
import { findMenuEntryByPath } from '/@/router/menu';
import { localRead, localSave } from '/@/utils/local-util';

const route = useRoute();
const router = useRouter();

/**
 * 读取持久化的侧边栏主题偏好
 */
function readInitialTheme(): 'light' | 'dark' {
  return localRead(LocalStorageKeyConst.SIDEBAR_THEME) === 'dark' ? 'dark' : 'light';
}

/** 左侧菜单是否折叠 */
const collapsed = shallowRef(false);
/** 侧边栏主题（默认清透浅色智医风） */
const sidebarTheme = shallowRef<'light' | 'dark'>(readInitialTheme());
/** 用于局部刷新当前页面组件的递增标识 */
const viewRefreshKey = shallowRef(0);

/** 多页签集合（默认常驻工作台首页） */
const openedTabs = ref<TabItem[]>([
  {
    path: HOME_PAGE_PATH,
    title: '工作台',
    closable: false,
  },
]);

/**
 * 将当前路由登记到多页签列表
 *
 * @param path 当前路由路径
 */
function ensureTabExists(path: string): void {
  if (!path.startsWith('/')) {
    return;
  }
  const exists = openedTabs.value.some((tab) => tab.path === path);
  if (exists) {
    return;
  }
  const matched = findMenuEntryByPath(path);
  const title = matched?.title ?? (route.meta.title ? String(route.meta.title) : '页面');
  openedTabs.value.push({
    path,
    title,
    closable: path !== HOME_PAGE_PATH,
  });
}

watch(
  () => route.path,
  (path) => ensureTabExists(path),
  { immediate: true }
);

/**
 * 切换侧边栏明暗主题并持久化
 */
function handleToggleTheme(): void {
  sidebarTheme.value = sidebarTheme.value === 'light' ? 'dark' : 'light';
  localSave(LocalStorageKeyConst.SIDEBAR_THEME, sidebarTheme.value);
}

/**
 * 点击页签跳转页面
 *
 * @param path 目标路径
 */
function handleSelectTab(path: string): void {
  if (path !== route.path) {
    void router.push(path);
  }
}

/**
 * 关闭指定页签并在必要时切回相邻页签
 *
 * @param targetPath 待关闭页签路径
 */
function handleCloseTab(targetPath: string): void {
  const index = openedTabs.value.findIndex((tab) => tab.path === targetPath);
  if (index === -1 || !openedTabs.value[index].closable) {
    return;
  }
  openedTabs.value.splice(index, 1);
  if (route.path === targetPath) {
    const fallbackTab = openedTabs.value[index - 1] ?? openedTabs.value[0];
    void router.push(fallbackTab?.path ?? HOME_PAGE_PATH);
  }
}

/**
 * 关闭除首页与当前页之外的其他页签
 */
function handleCloseOtherTabs(): void {
  openedTabs.value = openedTabs.value.filter(
    (tab) => !tab.closable || tab.path === route.path
  );
}

/**
 * 关闭全部可关闭页签并回到工作台
 */
function handleCloseAllTabs(): void {
  openedTabs.value = openedTabs.value.filter((tab) => !tab.closable);
  if (route.path !== HOME_PAGE_PATH) {
    void router.push(HOME_PAGE_PATH);
  }
}

/**
 * 重新挂载当前路由内容组件
 */
function handleRefreshCurrent(): void {
  viewRefreshKey.value += 1;
}
</script>

<template>
  <a-layout class="med-admin-layout">
    <SideMenu :collapsed="collapsed" :sidebar-theme="sidebarTheme" />

    <a-layout class="med-main-column">
      <HeaderBar
        :collapsed="collapsed"
        :sidebar-theme="sidebarTheme"
        @toggle-collapse="collapsed = !collapsed"
        @toggle-theme="handleToggleTheme"
        @refresh-page="handleRefreshCurrent"
      />

      <MultiTabBar
        :tabs="openedTabs"
        :active-path="route.path"
        @select="handleSelectTab"
        @close="handleCloseTab"
        @close-others="handleCloseOtherTabs"
        @close-all="handleCloseAllTabs"
        @refresh-current="handleRefreshCurrent"
      />

      <a-layout-content class="med-content-canvas">
        <router-view v-slot="{ Component }">
          <transition name="page-fade" mode="out-in">
            <component :is="Component" :key="`${route.fullPath}-${viewRefreshKey}`" />
          </transition>
        </router-view>
      </a-layout-content>
    </a-layout>
  </a-layout>
</template>

<style scoped lang="less">
.med-admin-layout {
  min-height: 100vh;
  background: var(--med-bg-canvas);
}

.med-main-column {
  min-width: 0;
  background: var(--med-bg-canvas);
}

.med-content-canvas {
  padding: 20px;
  min-height: calc(100vh - 102px);
}

.page-fade-enter-active,
.page-fade-leave-active {
  transition: opacity 0.16s ease, transform 0.16s ease;
}

.page-fade-enter-from {
  opacity: 0;
  transform: translateY(4px);
}

.page-fade-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}
</style>
