<script setup lang="ts">
import { computed } from 'vue'
import { ICON_NAV_BACK } from '@/utils/icons'
import { getNavBarMetrics } from '@/utils/navBar'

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

// 同步读取状态栏与胶囊避让尺寸，避免首帧闪烁跳动
const navMetrics = getNavBarMetrics()

const navBarStyle = computed(() => ({
  height: `${navMetrics.navBarHeight}px`,
  paddingRight: `${navMetrics.paddingRight}px`,
}))

const navTitleStyle = computed(() =>
  navMetrics.hasCapsule
    ? { maxWidth: `calc(100% - ${navMetrics.paddingRight * 2}px)` }
    : {},
)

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
    <view v-if="navMetrics.statusBarHeight > 0" :style="{ height: `${navMetrics.statusBarHeight}px` }" />
    <view class="app-nav-bar" :style="navBarStyle">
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
        <slot name="left-extra" />
      </view>
      <text v-if="title" class="nav-title" :style="navTitleStyle">{{ title }}</text>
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
  width: 100%;
  box-sizing: border-box;
  position: relative;
  padding-left: 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.nav-left,
.nav-right {
  display: flex;
  align-items: center;
  z-index: 2;
}

.nav-left {
  flex: none;
  min-width: 0;
  justify-content: flex-start;
  gap: 8px;
}

.nav-right {
  flex: none;
  min-width: 0;
  justify-content: flex-end;
  gap: 10px;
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
