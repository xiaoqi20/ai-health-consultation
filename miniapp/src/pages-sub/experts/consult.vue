<script setup lang="ts">
import { onLoad, onShow } from '@dcloudio/uni-app'
import { computed, nextTick, ref } from 'vue'
import { endExpertOrder, getExpertOrderDetail, sendExpertMessage } from '@/api/expert'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import SubscriptionModal from '@/components/SubscriptionModal.vue'
import { useUserStore } from '@/store/user'
import type { ExpertMessageVO, ExpertOrderDetailVO } from '@/types/expert'
import type { SubscriptionOrderResultVO } from '@/types/subscription'
import {
  ICON_BOLT_WHITE_LG,
  ICON_CLOSE_DARK,
  ICON_PHONE_BLUE,
  ICON_POINTS_CIRCLE_BLUE,
  ICON_SEND_WHITE,
  ICON_VIDEO_BLUE,
} from '@/utils/icons'
import { getNavBarMetrics } from '@/utils/navBar'

definePage({
  style: {
    navigationBarTitleText: '专家咨询',
  },
})

const userStore = useUserStore()
const hasCapsule = getNavBarMetrics().hasCapsule

const orderId = ref<number>(0)
const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const detail = ref<ExpertOrderDetailVO | null>(null)
const messages = ref<ExpertMessageVO[]>([])
const inputText = ref<string>('')
const sending = ref<boolean>(false)
const ending = ref<boolean>(false)
const showCostSheet = ref<boolean>(false)
const showPointsSheet = ref<boolean>(false)
const showSubModal = ref<boolean>(false)
const pendingMediaChannel = ref<'语音咨询' | '视频咨询'>('语音咨询')
const scrollTargetId = ref<string>('')

let localSeq = 1

const isSessionActive = computed(() => detail.value?.order.status === 'ACTIVE')

function scrollToBottom(): void {
  void nextTick(() => {
    scrollTargetId.value = ''
    void nextTick(() => {
      scrollTargetId.value = 'consult-msg-bottom'
    })
  })
}

async function fetchOrderDetail(): Promise<void> {
  if (!orderId.value) {
    loadError.value = true
    loading.value = false
    return
  }
  loading.value = true
  loadError.value = false
  try {
    const res = await getExpertOrderDetail(orderId.value)
    detail.value = res
    messages.value = res.messages
    userStore.updateProfile({ pointsBalance: res.userPointsBalance })
    scrollToBottom()
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onLoad((query) => {
  const parsed = Number(query?.orderId ?? 0)
  orderId.value = Number.isFinite(parsed) && parsed > 0 ? parsed : 0
  void fetchOrderDetail()
})

onShow(() => {
  // 从订阅或积分账本页返回时静默刷新最新积分余额
  if (orderId.value > 0 && detail.value) {
    void getExpertOrderDetail(orderId.value)
      .then((res) => {
        detail.value = res
        userStore.updateProfile({ pointsBalance: res.userPointsBalance })
      })
      .catch(() => {
        // 保持当前会话展示，不打断用户对话
      })
  }
})

function goExpertDetail(): void {
  if (!detail.value) return
  uni.navigateTo({ url: `/pages-sub/experts/detail?id=${detail.value.expert.id}` })
}

function openMediaConsultSheet(channelLabel: '语音咨询' | '视频咨询'): void {
  pendingMediaChannel.value = channelLabel
  showCostSheet.value = true
}

function openPointsFromCost(): void {
  showCostSheet.value = false
  showPointsSheet.value = true
}

function handleUpgradeTip(): void {
  showPointsSheet.value = false
  showSubModal.value = true
}

function handleSubPaid(res: SubscriptionOrderResultVO): void {
  if (detail.value) {
    detail.value = {
      ...detail.value,
      userPointsBalance: res.pointsBalance,
    }
  }
  userStore.updateProfile({
    memberStatus: res.memberStatus,
    pointsBalance: res.pointsBalance,
  })
}

function goPointsLedger(): void {
  showPointsSheet.value = false
  uni.navigateTo({ url: '/pages-sub/subscription/points' })
}

function handleEndSession(): void {
  if (!detail.value || !isSessionActive.value || ending.value) return
  uni.showModal({
    title: '结束本次咨询',
    content: '结束后本次咨询会话将转为历史回看状态，后续如需提问需重新发起咨询。确认结束吗？',
    confirmColor: '#165DFF',
    success: async (res) => {
      if (!res.confirm) return
      ending.value = true
      try {
        await endExpertOrder(orderId.value)
        await fetchOrderDetail()
        uni.showToast({ title: '已结束本次咨询', icon: 'success' })
      } catch {
        // 错误由请求拦截器统一提示
      } finally {
        ending.value = false
      }
    },
  })
}

async function handleSend(text?: string, retryMessageId?: number): Promise<void> {
  if (!detail.value || !isSessionActive.value || sending.value) return
  const content = (text ?? inputText.value).trim()
  if (!content) {
    uni.showToast({ title: '您有什么症状吗，请输入后发送', icon: 'none' })
    return
  }

  let tempId = retryMessageId
  if (tempId !== undefined) {
    messages.value = messages.value.map((m) =>
      m.id === tempId ? { ...m, sendStatus: 'SENDING' } : m,
    )
  } else {
    tempId = -(localSeq++)
    inputText.value = ''
    messages.value.push({
      id: tempId,
      orderId: orderId.value,
      senderRole: 'USER',
      msgType: 'TEXT',
      content,
      sendStatus: 'SENDING',
      createdAt: '',
    })
  }
  scrollToBottom()

  sending.value = true
  try {
    const res = await sendExpertMessage(orderId.value, { content })
    messages.value = messages.value
      .filter((m) => m.id !== tempId)
      .concat([res.userMessage, res.expertMessage])
    scrollToBottom()
  } catch {
    messages.value = messages.value.map((m) =>
      m.id === tempId ? { ...m, sendStatus: 'FAILED' } : m,
    )
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <view class="page-shell consult-page">
    <!-- 顶部透明导航栏（1:1 复刻原型 53，同时避让微信胶囊） -->
    <AppNavBar title="咨询" :show-back="true" variant="transparent">
      <template #left-extra>
        <button
          v-if="hasCapsule && detail"
          class="btn-reset eh-points-badge"
          aria-label="可用积分"
          @click="showPointsSheet = true"
        >
          <image class="eh-points-circle-img" :src="ICON_POINTS_CIRCLE_BLUE" mode="aspectFit" />
          <text class="eh-points-num">{{ detail.userPointsBalance }}</text>
        </button>
      </template>
      <template #right>
        <button
          v-if="!hasCapsule && detail"
          class="btn-reset eh-points-badge"
          aria-label="可用积分"
          @click="showPointsSheet = true"
        >
          <image class="eh-points-circle-img" :src="ICON_POINTS_CIRCLE_BLUE" mode="aspectFit" />
          <text class="eh-points-num">{{ detail.userPointsBalance }}</text>
        </button>
      </template>
    </AppNavBar>

    <PageState v-if="loading" status="loading" message="正在连接专家咨询会话..." />
    <PageState
      v-else-if="loadError || !detail"
      status="error"
      message="咨询会话加载失败，请重试"
      @retry="fetchOrderDetail"
    />

    <template v-else>
      <scroll-view
        scroll-y
        class="eh-consult-scroll"
        :scroll-into-view="scrollTargetId"
      >
        <!-- 医生名片卡片（1:1 复刻原型 53） -->
        <view class="eh-doc-card">
          <image
            v-if="detail.expert.avatarUrl"
            class="eh-avatar-img"
            :src="detail.expert.avatarUrl"
            mode="aspectFill"
          />
          <view v-else class="eh-avatar">{{ detail.expert.initial }}</view>
          <view class="eh-doc-card-mid">
            <view class="eh-doc-card-name">{{ detail.expert.name }}</view>
            <view class="eh-doc-card-role">
              {{ detail.expert.department }} · {{ detail.expert.title }}
            </view>
            <button class="btn-reset eh-doc-detail-link" @click="goExpertDetail">
              查看详情
            </button>
          </view>
          <view class="eh-doc-actions">
            <button
              class="btn-reset eh-doc-action-btn"
              aria-label="语音咨询"
              @click="openMediaConsultSheet('语音咨询')"
            >
              <image class="eh-doc-phone-icon" :src="ICON_PHONE_BLUE" mode="aspectFit" />
            </button>
            <button
              class="btn-reset eh-doc-action-btn"
              aria-label="视频咨询"
              @click="openMediaConsultSheet('视频咨询')"
            >
              <image class="eh-doc-video-icon" :src="ICON_VIDEO_BLUE" mode="aspectFit" />
            </button>
          </view>
        </view>

        <!-- 健康咨询快捷问题（紧接医生名片，复刻原型 53） -->
        <view v-if="isSessionActive" class="eh-quick-section">
          <view class="eh-quick-title">健康咨询</view>
          <view class="eh-quick-sub">与专业医生在线交流，获得专业建议</view>
          <view class="eh-quick-tags">
            <button
              v-for="tag in detail.quickQuestions"
              :key="tag"
              class="btn-reset eh-quick-pill"
              @click="handleSend(tag)"
            >
              {{ tag }}
            </button>
          </view>
        </view>

        <!-- 聊天对话列表 -->
        <view class="eh-chat-list">
          <view
            v-for="msg in messages"
            :key="msg.id"
            class="eh-msg-wrap"
          >
            <view v-if="msg.senderRole === 'SYSTEM'" class="eh-sys-msg">
              <text class="eh-sys-bubble">{{ msg.content }}</text>
            </view>

            <view v-else-if="msg.senderRole === 'EXPERT'" class="eh-msg-row">
              <image
                v-if="detail.expert.avatarUrl"
                class="eh-avatar-sm-img"
                :src="detail.expert.avatarUrl"
                mode="aspectFill"
              />
              <view v-else class="eh-avatar-sm">{{ detail.expert.initial }}</view>
              <view class="eh-bubble doctor">{{ msg.content }}</view>
            </view>

            <view v-else class="eh-msg-row user">
              <view class="eh-user-msg-col">
                <view class="eh-bubble user">{{ msg.content }}</view>
                <text v-if="msg.sendStatus === 'SENDING'" class="eh-msg-state">发送中...</text>
                <button
                  v-else-if="msg.sendStatus === 'FAILED'"
                  class="btn-reset eh-msg-retry"
                  @click="handleSend(msg.content, msg.id)"
                >
                  发送失败，点击重试
                </button>
              </view>
            </view>
          </view>
          <view id="consult-msg-bottom" class="eh-bottom-anchor" />
        </view>
      </scroll-view>

      <!-- 底部输入卡片与极简合规/结束条（1:1 复刻原型 53） -->
      <view v-if="isSessionActive" class="eh-input-dock">
        <view class="eh-foot-hint-row">
          <text class="eh-foot-disclaimer">仅供健康参考，不能替代面诊</text>
          <button
            class="btn-reset eh-foot-end-link"
            :disabled="ending"
            @click="handleEndSession"
          >
            结束本次咨询
          </button>
        </view>
        <view class="eh-input-card">
          <view class="eh-input-label">问一问</view>
          <view class="eh-input-row">
            <input
              v-model="inputText"
              class="eh-input"
              placeholder="您有什么症状吗"
              confirm-type="send"
              @confirm="handleSend()"
            >
            <button
              class="btn-reset eh-send-btn"
              :disabled="sending"
              aria-label="发送"
              @click="handleSend()"
            >
              <image class="eh-send-icon" :src="ICON_SEND_WHITE" mode="aspectFit" />
            </button>
          </view>
        </view>
      </view>
      <view v-else class="eh-ended-dock">
        <text class="eh-ended-tip">本次咨询已结束，当前为历史记录回看</text>
        <button class="btn-reset eh-reconsult-btn" @click="goExpertDetail">
          重新发起咨询
        </button>
      </view>
    </template>

    <!-- 原型 54：语音/视频咨询提示弹窗（未开放时明确告知且不扣分） -->
    <view v-if="showCostSheet && detail" class="dialog-mask" @click="showCostSheet = false">
      <view class="eh-sheet-box" @click.stop>
        <view class="eh-sheet-header">
          <text class="eh-sheet-title">{{ pendingMediaChannel }}</text>
          <button class="btn-reset eh-sheet-close" @click="showCostSheet = false">
            <image class="eh-close-icon" :src="ICON_CLOSE_DARK" mode="aspectFit" />
          </button>
        </view>
        <view class="eh-sheet-center">
          <view class="eh-diamond-icon">
            <image class="eh-diamond-bolt" :src="ICON_BOLT_WHITE_LG" mode="aspectFit" />
          </view>
          <view class="eh-cost-desc">{{ pendingMediaChannel }} 将消耗</view>
          <view class="eh-cost-num">{{ detail.expert.textConsultPoints }}积分/次</view>
          <view class="eh-media-disabled-tip">
            语音/视频咨询将在服务商、排班与计费规则确认后开放，当前请使用线上文字咨询。
          </view>
          <button class="btn-reset eh-sheet-cta" @click="showCostSheet = false">
            继续使用文字咨询
          </button>
          <view class="eh-sheet-foot-note" @click="openPointsFromCost">
            当前可用积分：{{ detail.userPointsBalance }}
          </view>
        </view>
      </view>
    </view>

    <!-- 原型 55：我的积分弹窗（统一 300 积分口径） -->
    <view v-if="showPointsSheet && detail" class="dialog-mask" @click="showPointsSheet = false">
      <view class="eh-sheet-box" @click.stop>
        <view class="eh-sheet-header">
          <text class="eh-sheet-title">我的积分</text>
          <button class="btn-reset eh-sheet-close" @click="showPointsSheet = false">
            <image class="eh-close-icon" :src="ICON_CLOSE_DARK" mode="aspectFit" />
          </button>
        </view>
        <view class="eh-sheet-center">
          <view class="eh-balance-row">
            <view class="eh-diamond-icon">
              <image class="eh-diamond-bolt" :src="ICON_BOLT_WHITE_LG" mode="aspectFit" />
            </view>
            <text class="eh-balance-val">{{ detail.userPointsBalance }}</text>
          </view>
          <view class="eh-vip-tip">
            升级订阅用户，每月<text class="eh-vip-highlight">赠送300积分</text>
          </view>
          <button class="btn-reset eh-sheet-cta" @click="handleUpgradeTip">
            升级订阅用户 ¥19.9/月
          </button>
          <button class="btn-reset eh-sheet-ledger-link" @click="goPointsLedger">
            查看积分账本明细 ›
          </button>
        </view>
      </view>
    </view>

    <SubscriptionModal v-model="showSubModal" @paid="handleSubPaid" />
  </view>
</template>

<style lang="scss" scoped>
.consult-page {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background: #f7f8fa;
}

.eh-points-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 2px 0;
}

.eh-points-circle-img {
  width: 24px;
  height: 24px;
  flex: none;
}

.eh-points-num {
  font-size: 18px;
  font-weight: 500;
  color: #1d2129;
  line-height: 1;
}

.eh-consult-scroll {
  flex: 1;
  min-height: 0;
  padding: 6px 14px 16px;
  box-sizing: border-box;
}

.eh-doc-card {
  background: #ffffff;
  border-radius: 12px;
  padding: 16px 18px;
  display: flex;
  align-items: flex-start;
  gap: 14px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.03);
}

.eh-avatar,
.eh-avatar-img {
  width: 56px;
  height: 56px;
  border-radius: 50%;
  flex: none;
}

.eh-avatar-img {
  display: block;
}

.eh-avatar {
  background: #c9cdd4;
  color: #ffffff;
  font-size: 20px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;
}

.eh-doc-card-mid {
  flex: 1;
  min-width: 0;
}

.eh-doc-card-name {
  font-size: 17px;
  font-weight: 500;
  color: #1d2129;
}

.eh-doc-card-role {
  font-size: 14px;
  color: #86909c;
  margin-top: 3px;
}

.eh-doc-detail-link {
  display: inline-block;
  margin-top: 8px;
  font-size: 13px;
  color: #165dff;
}

.eh-doc-actions {
  display: flex;
  align-items: center;
  gap: 18px;
  padding-top: 4px;
}

.eh-doc-action-btn {
  padding: 4px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.eh-doc-phone-icon {
  width: 20px;
  height: 20px;
}

.eh-doc-video-icon {
  width: 22px;
  height: 22px;
}

.eh-quick-section {
  padding: 20px 18px 14px;
}

.eh-quick-title {
  font-size: 18px;
  font-weight: 500;
  color: #1d2129;
}

.eh-quick-sub {
  font-size: 13px;
  color: #86909c;
  margin-top: 5px;
}

.eh-quick-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 14px;
}

.eh-quick-pill {
  background: #e8f3ff;
  color: #165dff;
  border-radius: 999px;
  padding: 9px 15px;
  font-size: 13px;
  line-height: 1.2;
}

.eh-chat-list {
  display: flex;
  flex-direction: column;
  gap: 18px;
  padding: 12px 4px 8px;
}

.eh-sys-msg {
  text-align: center;
  padding: 0 8px;
}

.eh-sys-bubble {
  display: inline-block;
  background: #f2f3f5;
  color: #86909c;
  border-radius: 8px;
  padding: 6px 12px;
  font-size: 11px;
  line-height: 1.5;
}

.eh-msg-row {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.eh-msg-row.user {
  justify-content: flex-end;
}

.eh-avatar-sm,
.eh-avatar-sm-img {
  width: 38px;
  height: 38px;
  border-radius: 50%;
  flex: none;
}

.eh-avatar-sm-img {
  display: block;
}

.eh-avatar-sm {
  background: #c9cdd4;
  color: #ffffff;
  font-size: 15px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;
}

.eh-bubble {
  max-width: 266px;
  padding: 14px 16px;
  border-radius: 12px;
  font-size: 14px;
  line-height: 1.55;
  word-break: break-word;
}

.eh-bubble.doctor {
  background: #ffffff;
  color: #1d2129;
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.03);
}

.eh-user-msg-col {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  max-width: 224px;
}

.eh-bubble.user {
  max-width: 100%;
  background: #165dff;
  color: #ffffff;
}

.eh-msg-state {
  margin-top: 4px;
  font-size: 11px;
  color: #86909c;
}

.eh-msg-retry {
  margin-top: 4px;
  font-size: 11px;
  color: #f53f3f;
}

.eh-bottom-anchor {
  height: 4px;
}

.eh-input-dock {
  flex: none;
  padding: 2px 14px calc(env(safe-area-inset-bottom) + 12px);
  background: #f7f8fa;
}

.eh-foot-hint-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 4px 6px;
}

.eh-foot-disclaimer {
  font-size: 11px;
  color: #86909c;
}

.eh-foot-end-link {
  font-size: 11px;
  color: #86909c;
  text-decoration: underline;
}

.eh-input-card {
  background: #ffffff;
  border-radius: 14px;
  padding: 12px 14px 12px 16px;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.04);
}

.eh-input-label {
  font-size: 13px;
  color: #1d2129;
  margin-bottom: 8px;
}

.eh-input-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.eh-input {
  flex: 1;
  min-width: 0;
  font-size: 15px;
  color: #1d2129;
}

.eh-send-btn {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: #165dff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: none;
}

.eh-send-icon {
  width: 16px;
  height: 16px;
}

.eh-ended-dock {
  flex: none;
  background: #ffffff;
  padding: 12px 16px calc(env(safe-area-inset-bottom) + 12px);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  border-top: 1px solid #f2f3f5;
}

.eh-ended-tip {
  font-size: 12px;
  color: #86909c;
  flex: 1;
}

.eh-reconsult-btn {
  flex: none;
  height: 36px;
  line-height: 36px;
  padding: 0 16px;
  border-radius: 999px;
  background: #165dff;
  color: #ffffff;
  font-size: 13px;
}

.dialog-mask {
  position: fixed;
  inset: 0;
  z-index: 80;
  background: rgba(0, 0, 0, 0.48);
  display: flex;
  align-items: flex-end;
}

.eh-sheet-box {
  width: 100%;
  background: #ffffff;
  border-radius: 16px 16px 0 0;
  padding: 18px 20px calc(env(safe-area-inset-bottom) + 28px);
  box-shadow: 0 -4px 20px rgba(0, 0, 0, 0.08);
}

.eh-sheet-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.eh-sheet-title {
  font-size: 17px;
  font-weight: 500;
  color: #1d2129;
}

.eh-sheet-close {
  width: 28px;
  height: 28px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.eh-close-icon {
  width: 16px;
  height: 16px;
}

.eh-sheet-center {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 20px 16px 0;
}

.eh-diamond-icon {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  background: #165dff;
  transform: rotate(45deg);
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.eh-diamond-bolt {
  width: 20px;
  height: 20px;
  transform: rotate(-45deg);
}

.eh-cost-desc {
  margin-top: 18px;
  font-size: 14px;
  color: #4e5969;
}

.eh-cost-num {
  margin-top: 6px;
  font-size: 20px;
  font-weight: 500;
  color: #1d2129;
}

.eh-media-disabled-tip {
  margin-top: 10px;
  font-size: 12px;
  line-height: 1.6;
  color: #86909c;
}

.eh-sheet-cta {
  width: 100%;
  max-width: 300px;
  height: 46px;
  line-height: 46px;
  margin-top: 22px;
  border-radius: 999px;
  background: #165dff;
  color: #ffffff;
  font-size: 16px;
  font-weight: 500;
  text-align: center;
}

.eh-sheet-foot-note {
  margin-top: 14px;
  font-size: 14px;
  color: #1d2129;
}

.eh-balance-row {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 14px;
  margin-top: 10px;
}

.eh-balance-val {
  font-size: 22px;
  font-weight: 500;
  color: #1d2129;
}

.eh-vip-tip {
  margin-top: 32px;
  font-size: 14px;
  color: #1d2129;
}

.eh-vip-highlight {
  color: #165dff;
}

.eh-sheet-ledger-link {
  margin-top: 14px;
  font-size: 13px;
  color: #165dff;
}
</style>
