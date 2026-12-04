<!-- 通用占位页：用于尚未进入开发阶段的医疗业务模块 -->
<template>
  <a-card :bordered="false">
    <a-result :title="props.title" :sub-title="props.description">
      <template #icon>
        <ToolOutlined style="color: #1677ff" />
      </template>
      <template #extra>
        <a-space>
          <a-tag color="processing">{{ props.phaseTip }}</a-tag>
          <a-button type="primary" @click="goHome">返回工作台</a-button>
        </a-space>
      </template>
    </a-result>
  </a-card>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router';
import { ToolOutlined } from '@ant-design/icons-vue';
import { HOME_PAGE_PATH } from '/@/constants/common-const';

const props = withDefaults(
  defineProps<{
    /** 页面标题 */
    title: string;
    /** 一句话功能说明 */
    description: string;
    /** 计划接入的阶段说明 */
    phaseTip?: string;
  }>(),
  {
    phaseTip: '功能建设中',
  }
);

const router = useRouter();

/**
 * 返回工作台首页
 */
function goHome(): void {
  void router.push(HOME_PAGE_PATH);
}
</script>
