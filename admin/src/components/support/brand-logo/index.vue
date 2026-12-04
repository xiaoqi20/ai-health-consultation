<script setup lang="ts">
/**
 * 智医云专属品牌徽标组件：展示医疗商务蓝十字脉冲图标
 */
import { computed } from 'vue';
import brandLogoUrl from '/@/assets/images/logo/brand-logo.png';

const props = withDefaults(
  defineProps<{
    /** 徽标宽高尺寸（px） */
    size?: number;
    /** 外观风格保留兼容参数：gradient / light */
    variant?: 'gradient' | 'light';
  }>(),
  {
    size: 36,
    variant: 'gradient',
  }
);

/** 根据尺寸计算外框宽高与圆角 */
const boxStyle = computed(() => ({
  width: `${props.size}px`,
  height: `${props.size}px`,
  borderRadius: `${Math.round(props.size * 0.26)}px`,
}));
</script>

<template>
  <div class="brand-logo-wrap" :style="boxStyle">
    <img :src="brandLogoUrl" class="brand-logo-img" alt="智医云管理台" />
  </div>
</template>

<style scoped>
.brand-logo-wrap {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  flex-shrink: 0;
  background: #ffffff;
  border: 1px solid rgba(22, 93, 255, 0.12);
  box-shadow: 0 3px 10px rgba(15, 42, 85, 0.08);
}

.brand-logo-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
</style>
