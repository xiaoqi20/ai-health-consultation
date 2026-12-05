<script setup lang="ts">
/**
 * 管理端根组件：统一中文语言包与智医云视觉 Design Token
 */
import { computed } from 'vue';
import { theme } from 'ant-design-vue';
import zhCN from 'ant-design-vue/es/locale/zh_CN';

/** 全局医疗健康科技主题令牌 */
const themeConfig = computed(() => ({
  algorithm: theme.defaultAlgorithm,
  token: {
    colorPrimary: '#165DFF',
    colorInfo: '#165DFF',
    colorSuccess: '#00B42A',
    colorWarning: '#FF7D00',
    colorError: '#F53F3F',
    colorBgLayout: '#F3F6FB',
    colorBgContainer: '#FFFFFF',
    colorBorderSecondary: '#E8EEF7',
    colorTextHeading: '#1D2129',
    colorText: '#2E3746',
    colorTextSecondary: '#64748B',
    borderRadius: 8,
    borderRadiusLG: 12,
    fontFamily:
      '-apple-system, BlinkMacSystemFont, "PingFang SC", "Microsoft YaHei", "Segoe UI", Roboto, sans-serif',
  },
  components: {
    Card: {
      borderRadiusLG: 14,
    },
    Button: {
      borderRadius: 8,
      controlHeight: 36,
      colorPrimary: '#1677FF',
      colorPrimaryHover: '#4096FF',
      colorPrimaryActive: '#0958D9',
      colorLink: '#1677FF',
      colorLinkHover: '#4096FF',
      colorLinkActive: '#0958D9',
      primaryShadow: '0 2px 6px rgba(22, 119, 255, 0.25)',
    },
    Input: {
      borderRadius: 8,
      controlHeight: 36,
    },
    Select: {
      borderRadius: 8,
      controlHeight: 36,
    },
    Table: {
      borderRadiusLG: 12,
      headerBg: '#F7F9FD',
      headerColor: '#334155',
      rowHoverBg: '#F4F8FF',
    },
  },
}));
</script>

<template>
  <a-config-provider :locale="zhCN" :theme="themeConfig">
    <router-view />
  </a-config-provider>
</template>
