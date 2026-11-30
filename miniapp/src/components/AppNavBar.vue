<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ICON_NAV_BACK } from '@/utils/icons'

interface Props {
  title?: string
  showBack?: boolean
  /** 导航栏背景模式：white | sky | transparent */
  variant?: 'white' | 'sky' | 'transparent'
}

const props = withDefaults(defineProps<Props>(), {
  title: '',
  showBack: false,
  variant: 'white',
})

const emit = defineEmits<{
  back: []
}>()

const statusBarHeight = ref<number>(0)

onMounted(() => {
  try {
    const info = uni.getSystemInfoSync()
    statusBarHeight.value = info.statusBarHeight ?? 0
  } catch {
    statusBarHeight.value = 0
  }
})

const bgClass = computed(() => {
  if (props.variant === 'sky') return 'is-sky'
  if (props.variant === 'transparent') return 'is-transparent'
  return 'is-white'
})

function handleBack(): void {
  emit('back')
  const pages = getCurrentPages()
  if (pages.length > 1) {
    uni.navigateBack()
  } else {
    uni.reLaunch({ url: '/pages/ai-chat/index' })
  }
}
</script>

<template>
  <view class="app-nav-wrap" :class="bgClass">
    <!-- 顶部状态栏安全区占位 -->
    <view v-if="statusBarHeight > 0" :style="{ height: `${statusBarHeight}px` }" />
    <view class="app-nav-bar">
      <view class="nav-left">
        <slot name="left">
          <button
            v-if="showBack"
            class="btn-reset nav-icon-btn"
            aria-label="返回"
            @click="handleBack"
          >
            <image class="nav-back-img" :src="ICON_NAV_BACK" mode="aspectFit" />
          </button>
        </slot>
      </view>
      <text v-if="title" class="nav-title">{{ title }}</text>
      <view class="nav-right">
        <slot name="right" />
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.app-nav-wrap {
  flex: none;
  width: 100%;
  position: relative;
  z-index: 20;

  &.is-white {
    background-color: var(--bg-card);
  }

  &.is-sky {
    background-color: var(--header-sky);
  }

  &.is-transparent {
    background-color: transparent;
  }
}

.app-nav-bar {
  position: relative;
  height: 44px;
  padding: 0 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.nav-left,
.nav-right {
  min-width: 48px;
  display: flex;
  align-items: center;
  z-index: 2;
}

.nav-left {
  justify-content: flex-start;
}

.nav-right {
  justify-content: flex-end;
  gap: 12px;
}

.nav-title {
  position: absolute;
  left: 50%;
  transform: translateX(-50%);
  font-size: 17px;
  font-weight: 600;
  color: var(--text-1);
  white-space: nowrap;
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
}

.nav-icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 4px;
}

.nav-back-img {
  width: 22px;
  height: 22px;
}
</style>
