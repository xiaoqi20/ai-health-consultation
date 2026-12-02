<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { getHealthWarnings } from '@/api/health'
import { getCurrentUser } from '@/api/user'
import AppNavBar from '@/components/AppNavBar.vue'
import { useAppStore } from '@/store/app'
import { useUserStore } from '@/store/user'
import {
  ICON_ARROW_RIGHT_GRAY,
  ICON_BOLT_WHITE_LG,
  ICON_BOLT_WHITE_SM,
  ICON_NAV_SETTINGS,
} from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '我的',
  },
})

const userStore = useUserStore()
const appStore = useAppStore()
const showSubPreviewModal = ref<boolean>(false)

const profile = computed(() => userStore.userInfo)

onShow(() => {
  // 每次进入个人中心刷新最新资料、积分余额及未读预警状态
  if (userStore.isLoggedIn) {
    void getCurrentUser()
      .then((res) => {
        userStore.updateProfile(res)
      })
      .catch(() => {
        // 保持本地缓存视图，避免打断展示
      })
    void getHealthWarnings(1, 1, 'UNREAD')
      .then((page) => {
        appStore.setHasUnreadWarning(page.total > 0)
      })
      .catch(() => {
        // 静默忽略未读角标刷新异常
      })
  }
})

function goBack(): void {
  const pages = getCurrentPages()
  if (pages.length > 1) {
    uni.navigateBack()
  } else {
    uni.reLaunch({ url: '/pages/ai-chat/index' })
  }
}

function goSettings(): void {
  uni.navigateTo({ url: '/pages-sub/settings/index' })
}

function goAbout(): void {
  uni.navigateTo({ url: '/pages-sub/settings/about' })
}

function goHealthProfile(): void {
  uni.navigateTo({ url: '/pages-sub/profile/index' })
}

function goWarnings(): void {
  uni.navigateTo({ url: '/pages-sub/warning/index' })
}

function goMedications(): void {
  uni.navigateTo({ url: '/pages-sub/medication/index' })
}

function goDevices(): void {
  uni.navigateTo({ url: '/pages-sub/devices/index' })
}

function goLibrary(docType?: string): void {
  const query = docType ? `?docType=${encodeURIComponent(docType)}` : ''
  uni.navigateTo({ url: `/pages-sub/library/index${query}` })
}

function showPhaseTip(featureName: string, phaseLabel: string): void {
  uni.showToast({
    title: `${featureName}将在 ${phaseLabel} 落地`,
    icon: 'none',
  })
}

function handleShare(): void {
  uni.showToast({ title: '可在微信小程序右上角菜单分享给好友', icon: 'none' })
}
</script>

<template>
  <view class="page-shell mine-page">
    <!-- 顶部导航栏：左返回、右设置齿轮 -->
    <AppNavBar :show-back="true" @back="goBack">
      <template #right>
        <button class="btn-reset nav-settings-btn" aria-label="设置" @click="goSettings">
          <image class="nav-settings-img" :src="ICON_NAV_SETTINGS" mode="aspectFit" />
        </button>
      </template>
    </AppNavBar>

    <scroll-view scroll-y class="mine-scroll">
      <!-- 顶部白色个人信息与订阅横幅 -->
      <view class="mine-header-section">
        <view class="mine-user-row">
          <image
            class="mine-avatar"
            :src="profile?.avatarUrl || '/static/avatar.png'"
            mode="aspectFill"
          />
          <view class="mine-user-meta">
            <view class="mine-user-name">{{ profile?.nickname || '未设置昵称' }}</view>
            <view class="mine-points-row">
              <view class="mine-bolt-badge">
                <image class="mine-bolt-sm" :src="ICON_BOLT_WHITE_SM" mode="aspectFit" />
              </view>
              <text class="mine-points-num">{{ profile?.pointsBalance ?? 0 }}</text>
            </view>
          </view>
          <button
            class="btn-reset mine-warning-link"
            @click="goWarnings"
          >
            <text>健康预警</text>
            <view v-if="appStore.hasUnreadWarning" class="mine-warning-dot" />
          </button>
        </view>

        <!-- 紫蓝渐变订阅卡片 -->
        <view class="mine-sub-banner" @click="showSubPreviewModal = true">
          <image class="mine-sub-bolt" :src="ICON_BOLT_WHITE_LG" mode="aspectFit" />
          <view class="mine-sub-text">
            <view class="mine-sub-title">开通订阅</view>
            <view class="mine-sub-desc">解锁全部高级功能 · 每月赠 300 积分</view>
          </view>
          <button
            class="btn-reset mine-sub-btn"
            @click.stop="showSubPreviewModal = true"
          >
            立即开通
          </button>
        </view>
      </view>

      <!-- 健康档案卡片 -->
      <view class="mine-block" @click="goHealthProfile">
        <view class="mine-block-head">
          <text class="mine-cell-title">健康档案</text>
          <image class="mine-cell-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
        </view>
        <view class="mine-block-subtitle">个人档案，过敏史、慢性病史、家族病史</view>
      </view>

      <!-- 健康资料库卡片 -->
      <view class="mine-block" @click="goLibrary()">
        <view class="mine-block-head">
          <text class="mine-cell-title">健康资料库</text>
          <image class="mine-cell-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
        </view>
        <view class="mine-tags-wrap">
          <text
            v-for="item in profile?.libraryTags || []"
            :key="item.docType"
            class="mine-lib-tag"
            @click.stop="goLibrary(item.docType)"
          >
            {{ item.label }} ({{ item.count }})
          </text>
        </view>
      </view>

      <!-- 我的用药 / 设备管理 -->
      <view class="mine-group">
        <button
          class="btn-reset mine-cell"
          @click="goMedications"
        >
          <text class="mine-cell-title">我的用药</text>
          <image class="mine-cell-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
        </button>
        <button
          class="btn-reset mine-cell has-divider"
          @click="goDevices"
        >
          <text class="mine-cell-title">设备管理</text>
          <image class="mine-cell-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
        </button>
      </view>

      <!-- 分享 / 关于我们 / 反馈 -->
      <view class="mine-group last-group">
        <button class="btn-reset mine-cell" @click="handleShare">
          <text class="mine-cell-title">分享</text>
          <image class="mine-cell-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
        </button>
        <button class="btn-reset mine-cell has-divider" @click="goAbout">
          <text class="mine-cell-title">关于我们</text>
          <image class="mine-cell-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
        </button>
        <button
          class="btn-reset mine-cell has-divider"
          @click="showPhaseTip('意见反馈', 'Phase 3.2')"
        >
          <text class="mine-cell-title">反馈</text>
          <image class="mine-cell-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
        </button>
      </view>

      <view class="safe-bottom-spacer" />
    </scroll-view>

    <!-- 开通订阅权益预览弹窗（完整订阅支付链路在 Phase 3 实现） -->
    <view v-if="showSubPreviewModal" class="dialog-mask" @click="showSubPreviewModal = false">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body sub-preview-body">
          <view class="dialog-title">会员订阅权益预览</view>
          <view class="sub-preview-list">
            <view class="sub-preview-item">• AI 智能健康问答不限次数参考</view>
            <view class="sub-preview-item">• 个性化健康趋势分析与预警</view>
            <view class="sub-preview-item">• 每月赠送 300 积分（用于专家一对一咨询）</view>
            <view class="sub-preview-item">• 智能病历资料库分析与管理</view>
          </view>
          <view class="sub-preview-note">完整开通订阅与积分账本将在 Phase 3 实现。</view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn primary" @click="showSubPreviewModal = false">
            我知道了
          </button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
/* 1:1 复刻 static/css/mine.css */
.mine-page {
  height: 100vh;
  background-color: var(--bg-page);
}

.nav-settings-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 4px;
}

.nav-settings-img {
  width: 22px;
  height: 22px;
}

.mine-scroll {
  flex: 1;
  min-height: 0;
}

/* 顶部白色个人信息与订阅横幅容器 */
.mine-header-section {
  background-color: var(--bg-card);
  padding-bottom: 16px;
}

.mine-user-row {
  display: flex;
  align-items: center;
  padding: 10px 18px 16px 20px;
  gap: 14px;
}

.mine-avatar {
  width: 58px;
  height: 58px;
  border-radius: 50%;
  flex-shrink: 0;
  background-color: #9BB648;
}

.mine-user-meta {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.mine-user-name {
  font-size: 18px;
  font-weight: 500;
  color: var(--text-1);
  line-height: 24px;
}

.mine-points-row {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.mine-bolt-badge {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background-color: var(--primary);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.mine-bolt-sm {
  width: 13px;
  height: 14px;
}

.mine-points-num {
  font-size: 20px;
  font-weight: 500;
  color: var(--text-1);
  line-height: 22px;
  letter-spacing: -0.2px;
}

.mine-warning-link {
  position: relative;
  display: inline-flex;
  align-items: center;
  padding: 4px 8px 4px 4px;
  margin-top: 18px;
  font-size: 14px;
  color: var(--text-1);
  flex-shrink: 0;
}

.mine-warning-dot {
  position: absolute;
  top: 2px;
  right: 1px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background-color: var(--warning);
}

/* 紫蓝渐变订阅卡片 */
.mine-sub-banner {
  margin: 0 16px;
  padding: 14px 16px;
  border-radius: 12px;
  background: var(--sub-gradient);
  display: flex;
  align-items: center;
  gap: 12px;
}

.mine-sub-bolt {
  width: 26px;
  height: 26px;
  flex-shrink: 0;
}

.mine-sub-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.mine-sub-title {
  font-size: 16px;
  font-weight: 600;
  color: #FFFFFF;
  line-height: 22px;
}

.mine-sub-desc {
  font-size: 12px;
  color: rgba(255, 255, 255, 0.9);
  line-height: 17px;
}

.mine-sub-btn {
  height: 32px;
  padding: 0 16px;
  border-radius: var(--radius-pill);
  background-color: var(--primary);
  color: #FFFFFF;
  font-size: 14px;
  font-weight: 500;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 2px 8px rgba(22, 93, 255, 0.35);
}

/* 通栏功能区块 */
.mine-group {
  margin-top: 10px;
  background-color: var(--bg-card);
}

.mine-group.last-group {
  margin-bottom: 12px;
}

.mine-cell {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 15px 16px;
  background-color: var(--bg-card);
  width: 100%;
  text-align: left;
  position: relative;
}

.mine-cell.has-divider::before {
  content: '';
  position: absolute;
  top: 0;
  left: 16px;
  right: 16px;
  height: 1px;
  background-color: var(--divider-color);
}

.mine-cell-title {
  font-size: 16px;
  font-weight: 400;
  color: var(--text-1);
  line-height: 22px;
}

.mine-cell-arrow {
  width: 16px;
  height: 16px;
  flex-shrink: 0;
}

/* 健康档案与健康资料库扩展块 */
.mine-block {
  margin-top: 10px;
  padding: 15px 16px 16px;
  background-color: var(--bg-card);
}

.mine-block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.mine-block-subtitle {
  margin-top: 8px;
  font-size: 13px;
  color: var(--text-3);
  line-height: 19px;
}

.mine-tags-wrap {
  margin-top: 12px;
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.mine-lib-tag {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 5px 12px;
  border-radius: var(--radius-pill);
  background-color: var(--primary-light);
  color: var(--primary);
  font-size: 13px;
  line-height: 18px;
  white-space: nowrap;
}

.sub-preview-body {
  text-align: left;
}

.sub-preview-body .dialog-title {
  text-align: center;
  margin-bottom: 12px;
}

.sub-preview-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 13px;
  color: var(--text-2);
  line-height: 1.5;
}

.sub-preview-note {
  margin-top: 12px;
  font-size: 12px;
  color: var(--text-3);
}
</style>
