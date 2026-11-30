<script setup lang="ts">
interface Props {
  text?: string
}

withDefaults(defineProps<Props>(), {
  text: '以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。如遇急症请立即就医。',
})
</script>

<template>
  <view class="disclaimer-bar">
    <text class="disclaimer-dot">i</text>
    <text class="disclaimer-text">{{ text }}</text>
  </view>
</template>

<style lang="scss" scoped>
.disclaimer-bar {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 10px 12px;
  border-radius: 10px;
  background-color: var(--primary-lighter);
}

.disclaimer-dot {
  flex: none;
  width: 15px;
  height: 15px;
  margin-top: 1px;
  border-radius: 50%;
  background-color: var(--primary);
  color: #FFFFFF;
  font-size: 11px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.disclaimer-text {
  flex: 1;
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-2);
}
</style>
