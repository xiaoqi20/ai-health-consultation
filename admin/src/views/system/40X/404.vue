<script setup lang="ts">
/**
 * 404 页面
 */
import { useRouter } from 'vue-router';
import { HOME_PAGE_PATH } from '/@/constants/common-const';

const router = useRouter();

/**
 * 返回工作台首页
 */
function goHome(): void {
  void router.push(HOME_PAGE_PATH);
}
</script>

<template>
  <div class="not-found-page">
    <a-card :bordered="false" class="not-found-card">
      <a-result status="404" title="页面不存在" sub-title="您访问的页面不存在或暂未开放，请返回控制台首页。">
        <template #extra>
          <a-button type="primary" size="large" @click="goHome">返回工作台</a-button>
        </template>
      </a-result>
    </a-card>
  </div>
</template>

<style scoped lang="less">
.not-found-page {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 24px;
  background: var(--med-bg-canvas);
}

.not-found-card {
  width: 100%;
  max-width: 520px;
  border-radius: 16px;
}
</style>
