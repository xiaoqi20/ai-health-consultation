<script setup lang="ts">
/**
 * 通用医疗模块建设过渡页：克制极简的单卡展示，避免堆砌冗余信息框
 */
import type { Component } from 'vue';
import { useRouter } from 'vue-router';
import { AppstoreOutlined } from '@ant-design/icons-vue';
import { HOME_PAGE_PATH } from '/@/constants/common-const';

/** 模块核心能力项（保留类型导出以兼容各业务菜单页） */
export interface ModuleFeatureItem {
  /** 能力标题 */
  title: string;
  /** 能力说明 */
  detail: string;
}

const props = withDefaults(
  defineProps<{
    /** 模块标题 */
    title: string;
    /** 模块定位描述 */
    description: string;
    /** 计划接入阶段标签 */
    phaseTip?: string;
    /** 模块专属图标 */
    icon?: Component;
    /** 模块主题色 */
    accentColor?: string;
    /** 对应管理端接口域 */
    endpointScope?: string;
    /** 角色与合规边界说明 */
    permissionNote?: string;
    /** 核心功能列表 */
    features?: ModuleFeatureItem[];
  }>(),
  {
    phaseTip: '功能建设中',
    icon: AppstoreOutlined,
    accentColor: '#165DFF',
    endpointScope: '/api/admin/**',
    permissionNote: '',
    features: () => [],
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

<template>
  <a-card :bordered="false" class="placeholder-card">
    <a-result :title="props.title" :sub-title="props.description">
      <template #icon>
        <div class="placeholder-icon-wrap" :style="{ color: props.accentColor, backgroundColor: `${props.accentColor}12` }">
          <component :is="props.icon" />
        </div>
      </template>
      <template #extra>
        <a-space>
          <a-tag color="blue">{{ props.phaseTip }}</a-tag>
          <a-button type="primary" @click="goHome">返回工作台</a-button>
        </a-space>
      </template>
    </a-result>
  </a-card>
</template>

<style scoped lang="less">
.placeholder-card {
  border-radius: 12px;

  :deep(.ant-card-body) {
    padding: 56px 24px;
  }
}

.placeholder-icon-wrap {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 64px;
  height: 64px;
  border-radius: 16px;
  font-size: 28px;
}
</style>
