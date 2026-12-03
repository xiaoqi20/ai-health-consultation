<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import {
  cancelSubscription,
  createSubscriptionOrder,
  getSubscriptionOrders,
  getSubscriptionOverview,
  restoreSubscription,
} from '@/api/subscription'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import { useUserStore } from '@/store/user'
import type {
  SubscriptionOverviewVO,
  SubscriptionPayChannel,
  SubscriptionPlanVO,
  UserSubscriptionVO,
} from '@/types/subscription'
import {
  ICON_ALIPAY_WHITE,
  ICON_BANK_BLUE,
  ICON_BOLT_WATERMARK,
  ICON_BOLT_WHITE_LG,
  ICON_CHECK_DARK,
  ICON_CHECK_WHITE,
  ICON_CLOSE_DARK,
  ICON_MEDICAL_BADGE_BLUE,
  ICON_WECHAT_WHITE,
} from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '开通订阅',
  },
})

interface PayMethodOption {
  /** 支付渠道编码 */
  channel: SubscriptionPayChannel
  /** 支付方式名称 */
  name: string
  /** 推荐角标文案 */
  badge?: string
  /** 图标类型 */
  iconKind: 'wechat' | 'alipay' | 'bank'
}

const PAY_METHODS: PayMethodOption[] = [
  { channel: 'MOCK_WECHAT', name: '微信支付', badge: '推荐', iconKind: 'wechat' },
  { channel: 'MOCK_ALIPAY', name: '支付宝', iconKind: 'alipay' },
  { channel: 'MOCK_BANK', name: '银行卡支付', iconKind: 'bank' },
]

const userStore = useUserStore()

const loading = ref<boolean>(true)
const errorMsg = ref<string>('')
const overview = ref<SubscriptionOverviewVO | null>(null)
const orders = ref<UserSubscriptionVO[]>([])

const agreedTerms = ref<boolean>(true)
const showPaySheet = ref<boolean>(false)
const showAgreementModal = ref<boolean>(false)
const selectedChannel = ref<SubscriptionPayChannel>('MOCK_WECHAT')
const pendingRequestId = ref<string>('')

const submitting = ref<boolean>(false)
const restoring = ref<boolean>(false)
const cancelling = ref<boolean>(false)

/** 当前主推订阅方案（优先取 MONTHLY_VIP_300） */
const activePlan = computed<SubscriptionPlanVO | null>(() => {
  const plans = overview.value?.plans ?? []
  if (plans.length === 0) return null
  return plans.find((item) => item.planCode === 'MONTHLY_VIP_300') ?? plans[0]
})

/** 当前是否处于生效中的连续自动续费状态 */
const canCancelAutoRenew = computed<boolean>(() => {
  return Boolean(
    overview.value?.isVipActive &&
      overview.value.activeSubscription &&
      overview.value.activeSubscription.status === 'ACTIVE',
  )
})

/** 生成前端防重复提交请求标识 */
function buildRequestId(): string {
  return `sub_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`
}

/** 格式化日期展示（仅保留年月日或精确到分钟） */
function formatDisplayDate(raw: string | null | undefined, withTime = false): string {
  if (!raw) return '--'
  const normalized = raw.replace('T', ' ')
  return withTime ? normalized.slice(0, 16) : normalized.slice(0, 10)
}

/** 格式化金额为两位小数 */
function formatAmount(amount: number | undefined): string {
  if (typeof amount !== 'number' || Number.isNaN(amount)) return '19.90'
  return amount.toFixed(2)
}

/** 加载订阅方案总览与历史订单记录 */
async function loadData(): Promise<void> {
  loading.value = true
  errorMsg.value = ''
  try {
    const [overviewRes, ordersRes] = await Promise.all([
      getSubscriptionOverview(),
      getSubscriptionOrders(),
    ])
    overview.value = overviewRes
    orders.value = ordersRes
    userStore.updateProfile({
      memberStatus: overviewRes.memberStatus,
      pointsBalance: overviewRes.pointsBalance,
    })
  } catch (err) {
    errorMsg.value = err instanceof Error ? err.message : '加载订阅信息失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void loadData()
})

function goBack(): void {
  const pages = getCurrentPages()
  if (pages.length > 1) {
    uni.navigateBack()
  } else {
    uni.reLaunch({ url: '/pages/mine/index' })
  }
}

function goPointsLedger(): void {
  uni.navigateTo({ url: '/pages-sub/subscription/points' })
}

/** 打开确认支付底部弹层 */
function openPaySheet(): void {
  if (!activePlan.value) {
    uni.showToast({ title: '暂无可开通的订阅方案', icon: 'none' })
    return
  }
  if (!agreedTerms.value) {
    uni.showToast({ title: '请先阅读并勾选会员服务与自动续费协议', icon: 'none' })
    return
  }
  pendingRequestId.value = buildRequestId()
  showPaySheet.value = true
}

/** 确认支付开通并同步 300 积分到账 */
async function handleConfirmPay(): Promise<void> {
  if (!activePlan.value || submitting.value) return
  if (!agreedTerms.value) {
    uni.showToast({ title: '请先同意会员服务与自动续费协议', icon: 'none' })
    return
  }
  submitting.value = true
  try {
    const res = await createSubscriptionOrder({
      planCode: activePlan.value.planCode,
      payChannel: selectedChannel.value,
      agreedTerms: true,
      clientRequestId: pendingRequestId.value || buildRequestId(),
    })
    showPaySheet.value = false
    userStore.updateProfile({
      memberStatus: res.memberStatus,
      pointsBalance: res.pointsBalance,
    })
    await loadData()
    uni.showModal({
      title: res.idempotentHit ? '订单已核验' : '开通成功',
      content: `${res.idempotentHit ? '已同步您的订阅状态，' : '已成功开通连续包月会员，'}到账 ${res.grantedPoints} 积分，当前可用积分 ${res.pointsBalance}。`,
      confirmText: '查看积分账本',
      cancelText: '留在当前页',
      confirmColor: '#165DFF',
      success: (modalRes) => {
        if (modalRes.confirm) {
          goPointsLedger()
        }
      },
    })
  } catch (err) {
    const msg = err instanceof Error ? err.message : '模拟支付失败，请重试'
    uni.showToast({ title: msg, icon: 'none' })
  } finally {
    submitting.value = false
  }
}

/** 核验并恢复购买（不扣费、不重复发分） */
async function handleRestore(): Promise<void> {
  if (restoring.value) return
  restoring.value = true
  try {
    const res = await restoreSubscription()
    userStore.updateProfile({
      memberStatus: res.memberStatus,
      pointsBalance: res.pointsBalance,
    })
    await loadData()
    uni.showModal({
      title: res.restored ? '恢复购买成功' : '未发现有效订阅',
      content: res.message,
      showCancel: false,
      confirmText: '我知道了',
      confirmColor: '#165DFF',
    })
  } catch (err) {
    const msg = err instanceof Error ? err.message : '恢复核验失败，请稍后重试'
    uni.showToast({ title: msg, icon: 'none' })
  } finally {
    restoring.value = false
  }
}

/** 取消连续订阅二次确认 */
function handleCancelAutoRenew(): void {
  if (!canCancelAutoRenew.value || cancelling.value) return
  uni.showModal({
    title: '取消连续订阅',
    content: '取消后下期不再自动续费，当前已生效会员权益有效期与剩余可用积分均不受影响。确认取消吗？',
    confirmColor: '#F53F3F',
    confirmText: '确认取消',
    success: async (modalRes) => {
      if (!modalRes.confirm) return
      cancelling.value = true
      try {
        const nextOverview = await cancelSubscription()
        overview.value = nextOverview
        orders.value = await getSubscriptionOrders()
        uni.showToast({ title: '已取消下期自动续费', icon: 'success' })
      } catch (err) {
        const msg = err instanceof Error ? err.message : '取消失败，请稍后重试'
        uni.showToast({ title: msg, icon: 'none' })
      } finally {
        cancelling.value = false
      }
    },
  })
}
</script>

<template>
  <view class="page-shell sub-page">
    <AppNavBar title="开通订阅" :show-back="true" @back="goBack" />

    <PageState
      v-if="loading || errorMsg"
      :status="loading ? 'loading' : 'error'"
      :message="loading ? '正在加载会员权益...' : errorMsg"
      @retry="loadData"
    />

    <scroll-view v-else-if="overview" scroll-y class="sub-scroll">
      <!-- 原型 20：1:1 对齐 static/css/mine.css 亮蓝渐变英雄卡片 + 白色羽化与权益清单 -->
      <view class="sub-hero-card">
        <view class="sub-hero-head">
          <view class="sub-hero-icon-wrap">
            <image class="sub-hero-bolt" :src="ICON_BOLT_WHITE_LG" mode="aspectFit" />
          </view>
          <view class="sub-hero-title-group">
            <view class="sub-hero-title-row">
              <text class="sub-hero-title">
                {{ overview.isVipActive ? '连续包月会员生效中' : '开通订阅' }}
              </text>
              <text v-if="overview.isVipActive" class="sub-vip-pill">VIP</text>
            </view>
            <view class="sub-hero-sub">
              {{
                overview.isVipActive
                  ? `有效期至 ${formatDisplayDate(overview.memberExpireAt)} · 当前积分 ${overview.pointsBalance}`
                  : '解锁全部高级功能'
              }}
            </view>
          </view>
          <image class="sub-hero-watermark" :src="ICON_BOLT_WATERMARK" mode="aspectFit" />
          <view class="sub-hero-fade" />
        </view>

        <view class="sub-benefit-card">
          <view class="sub-benefit-list">
            <view
              v-for="(benefit, idx) in activePlan?.benefits || []"
              :key="idx"
              class="sub-benefit-item"
            >
              <image class="sub-benefit-check" :src="ICON_CHECK_DARK" mode="aspectFit" />
              <text class="sub-benefit-text">{{ benefit }}</text>
            </view>
          </view>

          <view class="sub-cta-wrap">
            <button class="btn-reset sub-cta-btn" @click="openPaySheet">
              {{ overview.isVipActive ? `立即续订 ¥${formatAmount(activePlan?.priceAmount)}/月` : '立即开通 ¥19.9/月' }}
            </button>
          </view>

          <view class="sub-agree-row" @click="agreedTerms = !agreedTerms">
            <view class="sub-agree-box" :class="{ unchecked: !agreedTerms }">
              <image v-if="agreedTerms" class="sub-agree-check" :src="ICON_CHECK_WHITE" mode="aspectFit" />
            </view>
            <text class="sub-agree-text">
              我已阅读并同意本平台
              <text class="sub-agree-link" @click.stop="showAgreementModal = true">
                《会员服务协议》《自动扣费协议》
              </text>
              ，虚拟商品一经支付不支持退款
            </text>
          </view>
        </view>
      </view>

      <!-- 当前权益与快捷入口 -->
      <view class="sub-section-card">
        <view class="sub-status-row">
          <view>
            <view class="sub-status-title">我的可用积分</view>
            <view class="sub-status-desc">每月赠送 300 积分 · 每次专家文字咨询消耗 10 积分</view>
          </view>
          <view class="sub-points-pill" @click="goPointsLedger">
            <text class="sub-points-val">{{ overview.pointsBalance }}</text>
            <text class="sub-points-link">明细 ›</text>
          </view>
        </view>

        <view class="sub-action-bar">
          <button class="btn-reset sub-action-btn" @click="goPointsLedger">
            查看积分账本
          </button>
          <button
            class="btn-reset sub-action-btn"
            :disabled="restoring"
            @click="handleRestore"
          >
            {{ restoring ? '核验中...' : '恢复购买' }}
          </button>
          <button
            v-if="canCancelAutoRenew"
            class="btn-reset sub-action-btn danger"
            :disabled="cancelling"
            @click="handleCancelAutoRenew"
          >
            {{ cancelling ? '处理中...' : '取消连续订阅' }}
          </button>
        </view>

        <view class="sub-notice-box">
          <view>• {{ overview.renewNotice }}</view>
          <view>• {{ overview.mockPayNotice }}</view>
        </view>
      </view>

      <!-- 订阅历史记录 -->
      <view class="sub-section-card">
        <view class="sub-block-head">
          <text class="sub-block-title">订阅记录</text>
          <text class="sub-block-count">共 {{ orders.length }} 笔</text>
        </view>

        <view v-if="orders.length === 0" class="sub-empty-orders">
          暂无订阅订单记录，开通后可在此查看有效期与状态。
        </view>

        <view v-else class="sub-order-list">
          <view v-for="order in orders" :key="order.id" class="sub-order-item">
            <view class="sub-order-top">
              <text class="sub-order-name">{{ order.planName }}</text>
              <text
                class="sub-order-status"
                :class="{
                  active: order.status === 'ACTIVE',
                  cancelled: order.status === 'CANCELLED',
                }"
              >
                {{ order.statusLabel }}
              </text>
            </view>
            <view class="sub-order-meta">
              <text>订单号：{{ order.subNo }}</text>
              <text class="sub-order-amount">¥{{ formatAmount(order.payAmount) }}</text>
            </view>
            <view class="sub-order-meta">
              <text>支付方式：{{ order.payChannelLabel }}</text>
              <text>有效期：{{ formatDisplayDate(order.startAt) }} 至 {{ formatDisplayDate(order.expireAt) }}</text>
            </view>
          </view>
        </view>
      </view>

      <view class="safe-bottom-spacer" />
    </scroll-view>

    <!-- 原型 21：跨端通用确认支付底部弹层 -->
    <view v-if="showPaySheet && overview && activePlan" class="sheet-mask" @click="showPaySheet = false">
      <view class="pay-sheet" @click.stop>
        <view class="pay-sheet-header">
          <text class="pay-sheet-title">确认支付</text>
          <button class="btn-reset pay-close-btn" aria-label="关闭" @click="showPaySheet = false">
            <image class="pay-close-icon" :src="ICON_CLOSE_DARK" mode="aspectFit" />
          </button>
        </view>

        <view class="pay-amount-box">
          <view class="pay-amount-main">
            <text class="pay-currency">¥</text>{{ formatAmount(activePlan.priceAmount) }}
          </view>
          <view class="pay-amount-tags">
            <text class="pay-discount-tag">{{ activePlan.promoTag }}</text>
            <text class="pay-origin-price">¥{{ formatAmount(activePlan.originPriceAmount) }}/月</text>
          </view>
        </view>

        <view class="pay-card">
          <view class="pay-card-row pay-product-row">
            <view class="pay-product-icon">
              <image class="pay-product-badge" :src="ICON_MEDICAL_BADGE_BLUE" mode="aspectFit" />
            </view>
            <view class="pay-product-info">
              <view class="pay-product-title">{{ activePlan.planName }}</view>
              <view class="pay-product-sub">
                AI 健康问诊 · 每月赠送 {{ activePlan.monthlyPointsGrant }} 积分
              </view>
            </view>
          </view>
          <view class="pay-card-row pay-meta-row">
            <text class="pay-meta-label">开通账号</text>
            <text class="pay-meta-value">{{ overview.accountDisplay }}</text>
          </view>
          <view class="pay-card-row pay-meta-row">
            <text class="pay-meta-label">续费说明</text>
            <text class="pay-meta-value">到期自动续费，可随时取消</text>
          </view>
        </view>

        <view class="pay-card pay-method-card">
          <view class="pay-section-label">支付方式（模拟回执确认）</view>
          <view class="pay-method-list">
            <button
              v-for="item in PAY_METHODS"
              :key="item.channel"
              class="btn-reset pay-method-item"
              :class="{ selected: selectedChannel === item.channel }"
              @click="selectedChannel = item.channel"
            >
              <view class="pay-method-left">
                <view class="pay-method-icon" :class="`pay-icon-${item.iconKind}`">
                  <image
                    class="pay-method-svg"
                    :src="
                      item.iconKind === 'wechat'
                        ? ICON_WECHAT_WHITE
                        : item.iconKind === 'alipay'
                          ? ICON_ALIPAY_WHITE
                          : ICON_BANK_BLUE
                    "
                    mode="aspectFit"
                  />
                </view>
                <text class="pay-method-name">{{ item.name }}</text>
                <text v-if="item.badge" class="pay-method-badge">{{ item.badge }}</text>
              </view>
              <view class="pay-radio">
                <image
                  v-if="selectedChannel === item.channel"
                  class="pay-radio-check"
                  :src="ICON_CHECK_WHITE"
                  mode="aspectFit"
                />
              </view>
            </button>
          </view>
        </view>

        <view class="pay-footer">
          <button
            class="btn btn-primary pay-confirm-btn"
            :class="{ disabled: submitting }"
            :disabled="submitting"
            @click="handleConfirmPay"
          >
            {{ submitting ? '支付确认中...' : `确认支付 ¥${formatAmount(activePlan.priceAmount)}` }}
          </button>
          <view class="pay-footer-note">支付即代表同意《会员服务协议》与《自动续费协议》</view>
        </view>
      </view>
    </view>

    <!-- 协议摘要弹窗 -->
    <view v-if="showAgreementModal && overview" class="dialog-mask" @click="showAgreementModal = false">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">会员服务与自动续费说明</view>
          <view class="agreement-content">{{ overview.agreementSummary }}</view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn primary" @click="showAgreementModal = false">我知道了</button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.sub-page {
  height: 100vh;
  background-color: var(--bg-page);
}

.sub-scroll {
  flex: 1;
  min-height: 0;
  padding: 12px 14px 20px;
}

.sub-hero-card {
  border-radius: 16px;
  overflow: hidden;
  background: #ffffff;
}

.sub-hero-head {
  position: relative;
  height: 150px;
  padding: 26px 20px 0;
  background: linear-gradient(125deg, #165dff 0%, #2c6fff 55%, #5a7eff 100%);
  display: flex;
  align-items: flex-start;
  gap: 12px;
  overflow: hidden;
}

.sub-hero-fade {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 54px;
  background: linear-gradient(180deg, rgba(255, 255, 255, 0) 0%, #ffffff 100%);
  pointer-events: none;
  z-index: 2;
}

.sub-hero-icon-wrap {
  position: relative;
  z-index: 3;
  margin-top: 2px;
  flex-shrink: 0;
}

.sub-hero-bolt {
  width: 24px;
  height: 26px;
}

.sub-hero-title-group {
  position: relative;
  z-index: 3;
  flex: 1;
  min-width: 0;
}

.sub-hero-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.sub-hero-title {
  font-size: 20px;
  font-weight: 600;
  color: #ffffff;
  line-height: 26px;
}

.sub-vip-pill {
  padding: 1px 7px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.24);
  color: #ffffff;
  font-size: 11px;
  font-weight: 600;
}

.sub-hero-sub {
  margin-top: 4px;
  font-size: 13px;
  color: rgba(255, 255, 255, 0.92);
  line-height: 18px;
}

.sub-hero-watermark {
  position: absolute;
  right: -4px;
  top: 6px;
  width: 136px;
  height: 148px;
  z-index: 1;
  opacity: 0.82;
  pointer-events: none;
}

.sub-benefit-card {
  position: relative;
  z-index: 4;
  margin: -58px 14px 0;
  padding: 24px 22px 26px;
  background: #ffffff;
  border-radius: 14px 14px 0 0;
}

.sub-benefit-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.sub-benefit-item {
  display: flex;
  align-items: center;
  gap: 12px;
}

.sub-benefit-check {
  width: 16px;
  height: 16px;
  flex-shrink: 0;
}

.sub-benefit-text {
  font-size: 14px;
  color: var(--text-1);
  line-height: 20px;
}

.sub-cta-wrap {
  margin-top: 30px;
  display: flex;
  justify-content: center;
}

.sub-cta-btn {
  width: 212px;
  height: 44px;
  line-height: 44px;
  border-radius: var(--radius-pill);
  background: var(--primary);
  color: #ffffff;
  font-size: 16px;
  font-weight: 500;
  text-align: center;
}

.sub-agree-row {
  margin-top: 18px;
  display: flex;
  align-items: flex-start;
  justify-content: center;
  gap: 8px;
}

.sub-agree-box {
  width: 16px;
  height: 16px;
  margin-top: 1px;
  border-radius: 50%;
  background: #4e5969;
  border: 1px solid #4e5969;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.sub-agree-box.unchecked {
  background: #ffffff;
  border-color: var(--text-3);
}

.sub-agree-check {
  width: 10px;
  height: 10px;
}

.sub-agree-text {
  font-size: 12px;
  color: var(--text-3);
  line-height: 18px;
}

.sub-agree-link {
  color: var(--primary);
}

.sub-section-card {
  margin-top: 12px;
  padding: 16px;
  border-radius: 14px;
  background: #ffffff;
}

.sub-status-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.sub-status-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-1);
}

.sub-status-desc {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-3);
}

.sub-points-pill {
  padding: 8px 12px;
  border-radius: 10px;
  background: var(--primary-light);
  display: flex;
  align-items: baseline;
  gap: 6px;
  flex-shrink: 0;
}

.sub-points-val {
  font-size: 20px;
  font-weight: 700;
  color: var(--primary);
}

.sub-points-link {
  font-size: 12px;
  color: var(--primary);
}

.sub-action-bar {
  margin-top: 14px;
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.sub-action-btn {
  padding: 8px 14px;
  border-radius: 999px;
  background: #f2f3f5;
  color: var(--text-2);
  font-size: 13px;
  font-weight: 500;
}

.sub-action-btn.danger {
  background: #fff1f0;
  color: #f53f3f;
}

.sub-notice-box {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #f7f8fa;
  font-size: 12px;
  color: var(--text-3);
  line-height: 19px;
}

.sub-block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.sub-block-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-1);
}

.sub-block-count {
  font-size: 12px;
  color: var(--text-3);
}

.sub-empty-orders {
  padding: 18px 0 8px;
  text-align: center;
  font-size: 13px;
  color: var(--text-3);
}

.sub-order-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.sub-order-item {
  padding: 12px;
  border-radius: 10px;
  background: #f7f8fa;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.sub-order-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.sub-order-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-1);
}

.sub-order-status {
  padding: 2px 8px;
  border-radius: 999px;
  background: #e5e6eb;
  color: var(--text-2);
  font-size: 11px;
}

.sub-order-status.active {
  background: #e8ffea;
  color: #00b42a;
}

.sub-order-status.cancelled {
  background: #fff7e8;
  color: #ff7d00;
}

.sub-order-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: var(--text-3);
}

.sub-order-amount {
  font-weight: 600;
  color: var(--text-1);
}

/* 原型 21：确认支付底部弹层 */
.sheet-mask {
  position: fixed;
  top: 0;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: 900;
  background: rgba(0, 0, 0, 0.45);
  display: flex;
  align-items: flex-end;
  justify-content: center;
}

/* #ifdef H5 */
@media (min-width: 451px) {
  .sheet-mask {
    max-width: 375px;
    left: 50%;
    transform: translateX(-50%);
  }
}
/* #endif */

.pay-sheet {
  width: 100%;
  background: var(--bg-page);
  border-radius: 16px 16px 0 0;
  padding: 16px 16px calc(22px + env(safe-area-inset-bottom));
}

.pay-sheet-header {
  position: relative;
  height: 28px;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 10px;
}

.pay-sheet-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-1);
}

.pay-close-btn {
  position: absolute;
  right: 0;
  top: 50%;
  transform: translateY(-50%);
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: #eceef2;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.pay-close-icon {
  width: 14px;
  height: 14px;
}

.pay-amount-box {
  text-align: center;
  padding: 4px 0 14px;
}

.pay-amount-main {
  font-size: 32px;
  font-weight: 700;
  color: var(--text-1);
  line-height: 38px;
}

.pay-currency {
  font-size: 19px;
  font-weight: 600;
  margin-right: 2px;
}

.pay-amount-tags {
  margin-top: 6px;
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.pay-discount-tag {
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--primary-light);
  color: var(--primary);
  font-size: 11px;
  font-weight: 500;
}

.pay-origin-price {
  font-size: 12px;
  color: var(--text-3);
  text-decoration: line-through;
}

.pay-card {
  background: #ffffff;
  border-radius: 12px;
  overflow: hidden;
}

.pay-card + .pay-card {
  margin-top: 10px;
}

.pay-card-row {
  padding: 12px 14px;
}

.pay-card-row + .pay-card-row {
  border-top: 1px solid var(--divider-color);
}

.pay-product-row {
  display: flex;
  align-items: center;
  gap: 12px;
}

.pay-product-icon {
  width: 42px;
  height: 42px;
  border-radius: 10px;
  background: var(--primary-light);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.pay-product-badge {
  width: 24px;
  height: 24px;
}

.pay-product-info {
  flex: 1;
  min-width: 0;
}

.pay-product-title {
  font-size: 15px;
  font-weight: 500;
  color: var(--text-1);
}

.pay-product-sub {
  margin-top: 2px;
  font-size: 12px;
  color: var(--text-3);
}

.pay-meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
}

.pay-meta-label {
  font-size: 13px;
  color: var(--text-3);
}

.pay-meta-value {
  font-size: 13px;
  color: var(--text-1);
  text-align: right;
}

.pay-method-card {
  padding: 12px 14px 4px;
}

.pay-section-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--text-3);
  margin-bottom: 6px;
}

.pay-method-list {
  display: flex;
  flex-direction: column;
}

.pay-method-item {
  width: 100%;
  height: 46px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.pay-method-item + .pay-method-item {
  border-top: 1px solid var(--divider-color);
}

.pay-method-left {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.pay-method-icon {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.pay-icon-wechat {
  background: #07c160;
}

.pay-icon-alipay {
  background: #1677ff;
}

.pay-icon-bank {
  background: var(--primary-light);
}

.pay-method-svg {
  width: 16px;
  height: 16px;
}

.pay-method-name {
  font-size: 14px;
  color: var(--text-1);
}

.pay-method-badge {
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--primary-light);
  color: var(--primary);
  font-size: 11px;
}

.pay-radio {
  width: 18px;
  height: 18px;
  border-radius: 50%;
  border: 1.5px solid var(--text-4);
  background: #ffffff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.pay-method-item.selected .pay-radio {
  background: var(--primary);
  border-color: var(--primary);
}

.pay-radio-check {
  width: 10px;
  height: 8px;
}

.pay-footer {
  margin-top: 16px;
}

.pay-confirm-btn {
  font-size: 15px;
  font-weight: 500;
}

.pay-footer-note {
  margin-top: 10px;
  text-align: center;
  font-size: 11px;
  color: var(--text-3);
}

.agreement-content {
  margin-top: 8px;
  font-size: 13px;
  color: var(--text-2);
  line-height: 20px;
  text-align: left;
}
</style>
