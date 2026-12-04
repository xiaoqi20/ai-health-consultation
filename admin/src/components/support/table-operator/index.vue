<!-- 通用表格操作栏：刷新与全屏 -->
<template>
  <span class="table-operator">
    <a-tooltip title="刷新">
      <a-button type="text" size="small" @click="props.refresh">
        <template #icon>
          <ReloadOutlined />
        </template>
      </a-button>
    </a-tooltip>
    <a-tooltip :title="fullScreen ? '退出全屏' : '全屏'">
      <a-button type="text" size="small" @click="toggleFullScreen">
        <template #icon>
          <FullscreenExitOutlined v-if="fullScreen" />
          <FullscreenOutlined v-else />
        </template>
      </a-button>
    </a-tooltip>
  </span>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { FullscreenExitOutlined, FullscreenOutlined, ReloadOutlined } from '@ant-design/icons-vue';

const props = defineProps<{
  /** 刷新表格的回调函数 */
  refresh: () => void;
}>();

/** 当前是否处于浏览器全屏状态 */
const fullScreen = ref(false);

/**
 * 切换浏览器全屏
 */
function toggleFullScreen(): void {
  if (document.fullscreenElement) {
    void document.exitFullscreen();
    fullScreen.value = false;
    return;
  }
  void document.documentElement.requestFullscreen();
  fullScreen.value = true;
}
</script>

<style scoped lang="less">
.table-operator {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
</style>
