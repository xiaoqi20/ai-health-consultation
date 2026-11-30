<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getConsultHome } from '@/api/consult'
import AppNavBar from '@/components/AppNavBar.vue'
import DisclaimerBar from '@/components/DisclaimerBar.vue'
import PageState from '@/components/PageState.vue'
import { useAppStore } from '@/store/app'
import type { ConsultHomeVO } from '@/types/consult'
import {
  ICON_ARROW_RIGHT_ORANGE,
  ICON_BULB_YELLOW,
  ICON_MIC,
  ICON_NAV_GRID,
  ICON_PLUS_BLUE,
  ICON_SEND_WHITE,
} from '@/utils/icons'

definePage({
  type: 'home',
  style: {
    navigationBarTitleText: '问一问',
  },
})

const appStore = useAppStore()
const loading = ref<boolean>(false)
const loadError = ref<boolean>(false)
const homeData = ref<ConsultHomeVO | null>(null)
const questionText = ref<string>('')
const activeQuickPill = ref<'symptom' | 'record' | null>(null)

async function fetchHomeData(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    homeData.value = await getConsultHome()
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void fetchHomeData()
})

function goMine(): void {
  uni.navigateTo({ url: '/pages/mine/index' })
}

function handleDrawerTip(): void {
  uni.showToast({ title: '实时数据与历史记录抽屉将在 Phase 2.1 开放', icon: 'none' })
}

function handleWarningBanner(): void {
  uni.showToast({ title: '健康预警详情将在 Phase 2.1 开放', icon: 'none' })
}

function handlePromptClick(prompt: string): void {
  questionText.value = prompt
}

function handleQuickPill(kind: 'symptom' | 'record'): void {
  activeQuickPill.value = activeQuickPill.value === kind ? null : kind
  const preset = kind === 'symptom' ? '我最近有些头晕咳嗽，需要注意什么？' : '请结合我的健康档案和病历做参考分析'
  questionText.value = preset
}

function handleAttachmentTip(): void {
  uni.showToast({ title: '病历/资料附件选择将在 Phase 1.4 开放', icon: 'none' })
}

function handleVoiceTip(): void {
  uni.showToast({ title: '语音输入属 P2 扩展能力，当前请使用文字提问', icon: 'none' })
}

function handleSend(): void {
  if (!questionText.value.trim()) {
    uni.showToast({ title: '请先输入您的健康问题', icon: 'none' })
    return
  }
  uni.showToast({
    title: '多轮 AI 健康问答引擎将在 Phase 1.4 接入，当前为首页视觉壳演示',
    icon: 'none',
    duration: 2500,
  })
}
</script>

<template>
  <view class="page-shell chat-shell">
    <!-- 顶部问一问导航栏 -->
    <AppNavBar title="问一问">
      <template #left>
        <button
          class="btn-reset nav-grid-btn"
          aria-label="打开健康数据与历史记录"
          @click="handleDrawerTip"
        >
          <image class="nav-grid-img" :src="ICON_NAV_GRID" mode="aspectFit" />
        </button>
      </template>
      <template #right>
        <button class="btn-reset nav-mine-btn" @click="goMine">
          <text>我的</text>
          <view v-if="appStore.hasUnreadWarning" class="nav-mine-dot" />
        </button>
      </template>
    </AppNavBar>

    <!-- 淡黄色血压预警横幅 -->
    <view v-if="homeData?.warningText" class="warning-banner" @click="handleWarningBanner">
      <text class="warning-banner-text">{{ homeData.warningText }}</text>
      <image class="warning-banner-arrow" :src="ICON_ARROW_RIGHT_ORANGE" mode="aspectFit" />
    </view>

    <!-- 主内容滚动区 -->
    <scroll-view scroll-y class="chat-scroll">
      <PageState v-if="loading" status="loading" message="正在准备健康参考内容..." />
      <PageState
        v-else-if="loadError"
        status="error"
        message="获取每日健康小常识失败"
        @retry="fetchHomeData"
      />
      <template v-else-if="homeData">
        <!-- 每日药物小常识卡片 -->
        <view class="tip-card">
          <view class="tip-card-header">
            <image class="tip-bulb-img" :src="ICON_BULB_YELLOW" mode="aspectFit" />
            <text class="tip-card-label">每日药物小常识</text>
          </view>
          <view class="tip-card-title">{{ homeData.dailyTip.title }}</view>
          <view class="tip-card-desc">{{ homeData.dailyTip.content }}</view>
        </view>

        <!-- 你可以这样问引导区 -->
        <view class="suggest-section">
          <view class="suggest-title">你可以这样问</view>
          <view class="suggest-list">
            <button
              v-for="prompt in homeData.quickPrompts"
              :key="prompt"
              class="btn-reset suggest-pill"
              @click="handlePromptClick(prompt)"
            >
              {{ prompt }}
            </button>
          </view>
        </view>

        <!-- 医疗安全免责声明条 -->
        <DisclaimerBar />
      </template>
    </scroll-view>

    <!-- 底部操作区：快捷胶囊按钮 + 白色输入卡片 -->
    <view class="chat-composer-wrap">
      <view class="quick-pills-row">
        <button
          class="btn-reset quick-pill-btn"
          :class="{ active: activeQuickPill === 'symptom' }"
          @click="handleQuickPill('symptom')"
        >
          症状分析
        </button>
        <button
          class="btn-reset quick-pill-btn"
          :class="{ active: activeQuickPill === 'record' }"
          @click="handleQuickPill('record')"
        >
          病历分析
        </button>
      </view>

      <view class="composer-card">
        <view class="composer-input-row">
          <button
            class="btn-reset plus-toggle-btn"
            aria-label="展开上传选项"
            @click="handleAttachmentTip"
          >
            <image class="plus-img" :src="ICON_PLUS_BLUE" mode="aspectFit" />
          </button>

          <view class="composer-input-box">
            <input
              v-model="questionText"
              class="composer-input"
              type="text"
              placeholder="有什么健康问题吗"
              placeholder-style="color: #C9CDD4;"
              confirm-type="send"
              @confirm="handleSend"
            />
          </view>

          <view class="composer-actions">
            <button
              class="btn-reset mic-btn"
              aria-label="语音输入"
              @click="handleVoiceTip"
            >
              <image class="mic-img" :src="ICON_MIC" mode="aspectFit" />
            </button>
            <button
              v-if="questionText.trim().length > 0"
              class="btn-reset send-btn"
              aria-label="发送消息"
              @click="handleSend"
            >
              <image class="send-img" :src="ICON_SEND_WHITE" mode="aspectFit" />
            </button>
          </view>
        </view>
      </view>
      <view class="safe-bottom-spacer" />
    </view>
  </view>
</template>

<style lang="scss" scoped>
/* 1:1 复刻 static/css/ai-health.css */
.chat-shell {
  height: 100vh;
  background-color: var(--bg-page);
}

.nav-grid-btn {
  width: 32px;
  height: 32px;
  padding: 4px;
  border-radius: 6px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.nav-grid-img {
  width: 20px;
  height: 20px;
}

.nav-mine-btn {
  position: relative;
  font-size: 16px;
  font-weight: 400;
  color: var(--text-1);
  padding: 4px 8px 4px 4px;
}

.nav-mine-dot {
  position: absolute;
  top: 2px;
  right: 0;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background-color: #FF7D00;
}

/* 顶部淡黄色血压预警横幅 */
.warning-banner {
  flex: none;
  height: 38px;
  padding: 0 14px 0 16px;
  background-color: #FFF7E8;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.warning-banner-text {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  color: #C96A00;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.warning-banner-arrow {
  flex: none;
  width: 14px;
  height: 14px;
}

/* 主滚动区 */
.chat-scroll {
  flex: 1;
  min-height: 0;
  padding: 14px 16px 16px;
}

/* 每日药物小常识卡片 */
.tip-card {
  background-color: #FFFFFF;
  border-radius: 12px;
  padding: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.025);
  margin-bottom: 22px;
}

.tip-card-header {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
}

.tip-bulb-img {
  width: 18px;
  height: 18px;
}

.tip-card-label {
  font-size: 15px;
  color: #C96A00;
  font-weight: 400;
}

.tip-card-title {
  font-size: 16px;
  font-weight: 500;
  color: var(--text-1);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  margin-bottom: 8px;
}

.tip-card-desc {
  font-size: 14px;
  line-height: 1.55;
  color: #4E5969;
}

/* 你可以这样问引导区 */
.suggest-section {
  margin-bottom: 18px;
}

.suggest-title {
  font-size: 14px;
  color: var(--text-1);
  margin-bottom: 12px;
}

.suggest-list {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
}

.suggest-pill {
  display: inline-flex;
  align-items: center;
  padding: 10px 18px;
  background-color: #FFFFFF;
  border-radius: 999px;
  font-size: 14px;
  color: #4E5969;
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.02);
  text-align: left;
}

/* 底部输入与快捷胶囊区 */
.chat-composer-wrap {
  flex: none;
  padding: 4px 16px 0;
  background-color: var(--bg-page);
}

.quick-pills-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}

.quick-pill-btn {
  height: 36px;
  padding: 0 18px;
  border-radius: 999px;
  background-color: #E8F1FF;
  color: #165DFF;
  font-size: 14px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.quick-pill-btn.active {
  background-color: #165DFF;
  color: #FFFFFF;
}

.composer-card {
  background-color: #FFFFFF;
  border-radius: 14px;
  padding: 10px 12px;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.035);
}

.composer-input-row {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 32px;
}

.plus-toggle-btn {
  flex: none;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background-color: #E8F3FF;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.plus-img {
  width: 14px;
  height: 14px;
}

.composer-input-box {
  flex: 1;
  min-width: 0;
}

.composer-input {
  width: 100%;
  font-size: 15px;
  color: var(--text-1);
  line-height: 22px;
}

.composer-actions {
  flex: none;
  display: flex;
  align-items: center;
  gap: 10px;
}

.mic-btn {
  padding: 2px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.mic-img {
  width: 20px;
  height: 20px;
}

.send-btn {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background-color: #165DFF;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.send-img {
  width: 15px;
  height: 15px;
}
</style>
