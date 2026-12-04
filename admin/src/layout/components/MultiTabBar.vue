<script setup lang="ts">
/**
 * 多页签快捷切换栏：记录已打开菜单页面，支持切换、关闭与刷新当前页
 */
import { computed } from 'vue';
import { CloseOutlined, DownOutlined, ReloadOutlined } from '@ant-design/icons-vue';
import { HOME_PAGE_PATH } from '/@/constants/common-const';

/** 单个页签数据结构 */
export interface TabItem {
  /** 路由路径 */
  path: string;
  /** 页签标题 */
  title: string;
  /** 是否常驻不可关闭 */
  closable: boolean;
}

const props = defineProps<{
  /** 已打开的页签集合 */
  tabs: TabItem[];
  /** 当前激活的页签路径 */
  activePath: string;
}>();

const emit = defineEmits<{
  /** 切换到目标页签 */
  (event: 'select', path: string): void;
  /** 关闭指定页签 */
  (event: 'close', path: string): void;
  /** 关闭其他页签 */
  (event: 'close-others'): void;
  /** 关闭除首页外的全部页签 */
  (event: 'close-all'): void;
  /** 刷新当前页签内容 */
  (event: 'refresh-current'): void;
}>();

/** 是否存在可关闭的页签 */
const hasClosableTabs = computed(() => props.tabs.some((tab) => tab.closable));

/**
 * 处理右侧操作菜单点击
 *
 * @param info 菜单点击参数
 */
function handleActionMenu(info: { key: string | number }): void {
  const key = String(info.key);
  if (key === 'refresh') {
    emit('refresh-current');
  } else if (key === 'close-others') {
    emit('close-others');
  } else if (key === 'close-all') {
    emit('close-all');
  }
}
</script>

<template>
  <div class="multi-tab-bar">
    <div class="tabs-scroll">
      <div
        v-for="tab in props.tabs"
        :key="tab.path"
        class="tab-chip"
        :class="{ 'tab-chip--active': tab.path === props.activePath }"
        @click="emit('select', tab.path)"
      >
        <span v-if="tab.path === HOME_PAGE_PATH" class="tab-home-dot" />
        <span class="tab-title">{{ tab.title }}</span>
        <CloseOutlined
          v-if="tab.closable"
          class="tab-close-icon"
          @click.stop="emit('close', tab.path)"
        />
      </div>
    </div>

    <div class="tab-actions">
      <a-dropdown placement="bottomRight">
        <a-button size="small" type="text" class="tab-more-btn">
          <span>页签操作</span>
          <DownOutlined />
        </a-button>
        <template #overlay>
          <a-menu @click="handleActionMenu">
            <a-menu-item key="refresh">
              <ReloadOutlined />
              <span>刷新当前页面</span>
            </a-menu-item>
            <a-menu-item key="close-others" :disabled="!hasClosableTabs">
              <span>关闭其他页签</span>
            </a-menu-item>
            <a-menu-item key="close-all" :disabled="!hasClosableTabs">
              <span>关闭全部页签</span>
            </a-menu-item>
          </a-menu>
        </template>
      </a-dropdown>
    </div>
  </div>
</template>

<style scoped lang="less">
.multi-tab-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  height: 42px;
  padding: 0 20px;
  background: #ffffff;
  border-bottom: 1px solid #e7edf6;
}

.tabs-scroll {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: 1;
  overflow-x: auto;
  overflow-y: hidden;
  padding: 4px 0;

  &::-webkit-scrollbar {
    height: 3px;
  }
}

.tab-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 12px;
  border-radius: 7px;
  font-size: 12.5px;
  color: #475569;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  cursor: pointer;
  white-space: nowrap;
  transition: all 0.16s ease;

  &:hover {
    color: #165dff;
    border-color: #bfd4ff;
    background: #f3f7ff;
  }
}

.tab-chip--active {
  color: #165dff;
  font-weight: 600;
  background: #eef4ff;
  border-color: #b4cdff;
}

.tab-home-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #165dff;
}

.tab-close-icon {
  font-size: 10px;
  color: #94a3b8;
  padding: 2px;
  border-radius: 4px;

  &:hover {
    color: #ef4444;
    background: rgba(239, 68, 68, 0.12);
  }
}

.tab-actions {
  flex-shrink: 0;
}

.tab-more-btn {
  color: #64748b;
  font-size: 12px;
}
</style>
