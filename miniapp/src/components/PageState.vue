<script setup lang="ts">
interface Props {
  status: 'loading' | 'empty' | 'error'
  message?: string
  retryText?: string
}

withDefaults(defineProps<Props>(), {
  message: '',
  retryText: '重新加载',
})

const emit = defineEmits<{
  retry: []
}>()
</script>

<template>
  <view class="page-state">
    <view v-if="status === 'loading'" class="state-loading">
      <wd-loading size="28px" />
      <text class="state-msg">{{ message || '正在加载中...' }}</text>
    </view>

    <view v-else-if="status === 'empty'" class="state-box">
      <text class="state-msg">{{ message || '暂无相关记录' }}</text>
    </view>

    <view v-else class="state-box">
      <text class="state-msg">{{ message || '加载失败，请稍后重试' }}</text>
      <button class="btn-reset retry-btn" @click="emit('retry')">
        {{ retryText }}
      </button>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.page-state {
  padding: 40px 20px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
}

.state-loading,
.state-box {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  text-align: center;
}

.state-msg {
  font-size: 13px;
  color: var(--text-3);
  line-height: 1.5;
}

.retry-btn {
  padding: 7px 18px;
  border-radius: 999px;
  background-color: var(--primary-light);
  color: var(--primary);
  font-size: 13px;
  font-weight: 500;
}
</style>
