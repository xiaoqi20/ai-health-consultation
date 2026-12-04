<!-- 404 页面 -->
<template>
  <div class="not-found">
    <a-result status="404" title="页面不存在" sub-title="您访问的页面不存在或已被移除。">
      <template #extra>
        <a-button type="primary" @click="goHome">返回工作台</a-button>
      </template>
    </a-result>
  </div>
</template>

<script setup lang="ts">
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

<style scoped lang="less">
.not-found {
  padding: 120px 16px;
}
</style>
