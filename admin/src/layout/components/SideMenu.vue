<script setup lang="ts">
/**
 * 管理端侧边栏菜单组件：支持浅色智医风与深海暗色风切换
 */
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import BrandLogo from '/@/components/support/brand-logo/index.vue';
import { menuConfig, type AppMenuItem } from '/@/router/menu';
import { HOME_PAGE_PATH } from '/@/constants/common-const';
import { useUserStore } from '/@/store/modules/system/user';

const props = defineProps<{
  /** 菜单是否处于折叠状态 */
  collapsed: boolean;
  /** 侧边栏明暗风格 */
  sidebarTheme: 'light' | 'dark';
}>();

const route = useRoute();
const router = useRouter();
const userStore = useUserStore();

/** 按当前管理员角色过滤可见菜单列表 */
const visibleMenus = computed<AppMenuItem[]>(() =>
  menuConfig
    .filter((menu) => !menu.superAdminOnly || userStore.isSuperAdmin)
    .map((menu) => {
      if (!menu.children) {
        return menu;
      }
      return {
        ...menu,
        children: menu.children.filter((child) => !child.superAdminOnly || userStore.isSuperAdmin),
      };
    })
    .filter((menu) => !menu.children || menu.children.length > 0)
);

/** 当前选中的菜单路径列表 */
const selectedKeys = ref<string[]>([]);
/** 当前展开的子菜单分组列表 */
const openKeys = ref<string[]>([]);

/**
 * 同步当前路由对应的菜单选中态和展开分组
 *
 * @param path 当前路由路径
 */
function syncMenuState(path: string): void {
  selectedKeys.value = [path];
  if (props.collapsed) {
    return;
  }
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

watch(
  () => props.collapsed,
  (isCollapsed) => {
    if (!isCollapsed) {
      syncMenuState(route.path);
    }
  }
);

/**
 * 菜单点击跳转对应页面
 *
 * @param info AntDV Menu 点击参数
 */
function handleMenuClick(info: { key: string | number }): void {
  const targetPath = String(info.key);
  if (targetPath.startsWith('/') && targetPath !== route.path) {
    void router.push(targetPath);
  }
}

/**
 * 点击顶部品牌区返回工作台首页
 */
function handleBrandClick(): void {
  if (route.path !== HOME_PAGE_PATH) {
    void router.push(HOME_PAGE_PATH);
  }
}
</script>

<template>
  <a-layout-sider
    :collapsed="props.collapsed"
    :trigger="null"
    collapsible
    :width="244"
    :collapsed-width="76"
    :theme="props.sidebarTheme"
    class="med-sider"
    :class="`med-sider--${props.sidebarTheme}`"
  >
    <!-- 品牌 Logo 区 -->
    <div class="sider-brand" :class="{ 'sider-brand--collapsed': props.collapsed }" @click="handleBrandClick">
      <BrandLogo :size="36" :variant="props.sidebarTheme === 'dark' ? 'light' : 'gradient'" />
      <span v-show="!props.collapsed" class="brand-name">智医云管理台</span>
    </div>

    <!-- 医疗业务菜单 -->
    <div class="sider-menu-scroll">
      <a-menu
        v-model:selected-keys="selectedKeys"
        v-model:open-keys="openKeys"
        :theme="props.sidebarTheme"
        mode="inline"
        class="med-menu"
        @click="handleMenuClick"
      >
        <template v-for="menu in visibleMenus" :key="menu.path ?? menu.title">
          <a-sub-menu v-if="menu.children && menu.children.length > 0" :key="menu.path ?? menu.title">
            <template #icon>
              <component :is="menu.icon" />
            </template>
            <template #title>{{ menu.title }}</template>
            <a-menu-item v-for="child in menu.children" :key="child.path ?? child.title">
              <template #icon>
                <component :is="child.icon" />
              </template>
              <div class="menu-item-inner">
                <span class="menu-item-label">{{ child.title }}</span>
                <span v-if="child.superAdminOnly" class="role-badge">超管</span>
              </div>
            </a-menu-item>
          </a-sub-menu>

          <a-menu-item v-else :key="menu.path ?? menu.title">
            <template #icon>
              <component :is="menu.icon" />
            </template>
            <div class="menu-item-inner">
              <span class="menu-item-label">{{ menu.title }}</span>
              <span v-if="menu.superAdminOnly" class="role-badge">超管</span>
            </div>
          </a-menu-item>
        </template>
      </a-menu>
    </div>
  </a-layout-sider>
</template>

<style scoped lang="less">
.med-sider {
  position: sticky;
  top: 0;
  display: flex;
  flex-direction: column;
  height: 100vh;
  z-index: 20;
  transition: all 0.22s cubic-bezier(0.2, 0, 0, 1);
  user-select: none;

  :deep(.ant-layout-sider-children) {
    display: flex;
    flex-direction: column;
    height: 100%;
  }
}

.med-sider--light {
  background: #ffffff !important;
  border-right: 1px solid #e7edf6;
  box-shadow: 4px 0 20px rgba(15, 42, 85, 0.03);
}

.med-sider--dark {
  background: #0f1d35 !important;
  box-shadow: 4px 0 24px rgba(8, 18, 36, 0.22);
}

.sider-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  height: 68px;
  padding: 0 20px;
  cursor: pointer;
  flex-shrink: 0;
  border-bottom: 1px solid rgba(148, 163, 184, 0.14);
}

.sider-brand--collapsed {
  justify-content: center;
  padding: 0;
}

.brand-name {
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.3px;
  line-height: 1.25;
  white-space: nowrap;
}

.med-sider--light .brand-name {
  color: #16243d;
}

.med-sider--dark .brand-name {
  color: #f8fafc;
}

.sider-menu-scroll {
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 12px 10px;
}

.med-menu {
  background: transparent !important;
  border-inline-end: none !important;

  :deep(.ant-menu-item),
  :deep(.ant-menu-submenu-title) {
    margin: 4px 0 !important;
    width: 100% !important;
    border-radius: 10px !important;
    height: 42px;
    line-height: 42px;
    font-weight: 500;
    transition: all 0.2s ease;
  }

  :deep(.ant-menu-sub.ant-menu-inline) {
    background: transparent !important;
  }
}

.med-sider--light .med-menu {
  :deep(.ant-menu-item),
  :deep(.ant-menu-submenu-title) {
    color: #475569;

    &:hover {
      background: #eef4ff !important;
      color: #165dff !important;
    }
  }

  :deep(.ant-menu-item-selected) {
    position: relative;
    background: #eff6ff !important;
    color: #165dff !important;
    font-weight: 600;

    &::before {
      content: '';
      position: absolute;
      left: 0;
      top: 9px;
      bottom: 9px;
      width: 3.5px;
      border-radius: 0 4px 4px 0;
      background: #165dff;
    }
  }
}

.med-sider--dark .med-menu {
  :deep(.ant-menu-item),
  :deep(.ant-menu-submenu-title) {
    color: rgba(226, 232, 240, 0.8);

    &:hover {
      background: rgba(255, 255, 255, 0.08) !important;
      color: #ffffff !important;
    }
  }

  :deep(.ant-menu-item-selected) {
    background: #165dff !important;
    color: #ffffff !important;
    font-weight: 600;
    box-shadow: 0 4px 12px rgba(22, 93, 255, 0.28);
  }
}

.menu-item-inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.menu-item-label {
  overflow: hidden;
  text-overflow: ellipsis;
}

.role-badge {
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 10px;
  line-height: 16px;
  font-weight: 600;
  background: rgba(255, 125, 0, 0.14);
  color: #d97706;
  flex-shrink: 0;
}

.med-sider--dark .role-badge {
  background: rgba(255, 255, 255, 0.16);
  color: #fde68a;
}
</style>
