<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { createSubscriptionOrder, getSubscriptionOverview } from '@/api/subscription'
import { useUserStore } from '@/store/user'
import type {
  SubscriptionOrderResultVO,
  SubscriptionOverviewVO,
  SubscriptionPayChannel,
  SubscriptionPlanVO,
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

interface Props {
  /** 是否显示开通订阅底部弹出层 */
  modelValue: boolean
}

const props = defineProps<Props>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  paid: [result: SubscriptionOrderResultVO]
}>()

interface PayMethodOption {
  channel: SubscriptionPayChannel
  name: string
  badge?: string
  iconKind: 'wechat' | 'alipay' | 'bank'
}

const PAY_METHODS: PayMethodOption[] = [
  { channel: 'MOCK_WECHAT', name: '微信支付', badge: '推荐', iconKind: 'wechat' },
  { channel: 'MOCK_ALIPAY', name: '支付宝', iconKind: 'alipay' },
  { channel: 'MOCK_BANK', name: '银行卡支付', iconKind: 'bank' },
]

/** 与 static/pages/mine.html state=20 完全一致的权益文案兜底 */
const STATIC_BENEFITS: string[] = [
  'AI智能问诊，不限次数咨询',
  '个性化健康建议和预警',
  '每月300积分，专业医生一对一咨询',
  '智能病历健康数据分析和管理',
]

const userStore = useUserStore()

const step = ref<'benefits' | 'checkout'>('benefits')
const agreedTerms = ref<boolean>(true)
const selectedChannel = ref<SubscriptionPayChannel>('MOCK_WECHAT')
const pendingRequestId = ref<string>('')
const submitting = ref<boolean>(false)
const overview = ref<SubscriptionOverviewVO | null>(null)

/** 当前推荐方案（默认取 MONTHLY_VIP_300） */
const activePlan = computed<SubscriptionPlanVO | null>(() => {
  const plans = overview.value?.plans ?? []
  if (plans.length === 0) return null
  return plans.find((item) => item.planCode === 'MONTHLY_VIP_300') ?? plans[0]
})

const planCode = computed<string>(() => activePlan.value?.planCode ?? 'MONTHLY_VIP_300')
const planName = computed<string>(() => activePlan.value?.planName ?? '连续包月会员')
const priceShort = computed<string>(() => {
  const num = activePlan.value?.priceAmount ?? 19.9
  return Number.isInteger(num) ? String(num) : String(Number(num.toFixed(2)))
})
const priceFormatted = computed<string>(() => (activePlan.value?.priceAmount ?? 19.9).toFixed(2))
const originPriceFormatted = computed<string>(() =>
  (activePlan.value?.originPriceAmount ?? 39.9).toFixed(2),
)
const promoTag = computed<string>(() => activePlan.value?.promoTag || '首月特惠')
const monthlyPointsGrant = computed<number>(() => activePlan.value?.monthlyPointsGrant ?? 300)

/** 4 条权益文案（保证与原型一致且体现每月 300 积分） */
const benefitItems = computed<string[]>(() => {
  const remote = activePlan.value?.benefits ?? []
  if (remote.length >= 4) return remote
  return STATIC_BENEFITS
})

/** 开通账号展示文案 */
const accountDisplay = computed<string>(() => {
  if (overview.value?.accountDisplay) return overview.value.accountDisplay
  const profile = userStore.userInfo
  if (!profile) return '当前登录账号'
  const nick = profile.nickname || '健康用户'
  return profile.phoneMasked ? `${nick} (${profile.phoneMasked})` : nick
})

/** 每次打开弹窗重置为 state=20 并静默拉取最新方案 */
watch(
  () => props.modelValue,
  (visible) => {
    if (!visible) return
    step.value = 'benefits'
    agreedTerms.value = true
    selectedChannel.value = 'MOCK_WECHAT'
    pendingRequestId.value = ''
    void getSubscriptionOverview()
      .then((res) => {
        overview.value = res
      })
      .catch(() => {
        // 保持内置原型兜底展示，避免闪烁报错
      })
  },
)

function buildRequestId(): string {
  return `sub_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`
}

function closeModal(): void {
  if (submitting.value) return
  emit('update:modelValue', false)
}

function handleMaskClick(): void {
  if (step.value === 'checkout') {
    if (!submitting.value) {
      step.value = 'benefits'
    }
    return
  }
  closeModal()
}

function handleOpenCheckout(): void {
  if (!agreedTerms.value) {
    uni.showToast({ title: '请先阅读并同意相关协议', icon: 'none' })
    return
  }
  pendingRequestId.value = buildRequestId()
  step.value = 'checkout'
}

function handleBackToBenefits(): void {
  if (submitting.value) return
  step.value = 'benefits'
}

async function handleConfirmPay(): Promise<void> {
  if (submitting.value) return
  submitting.value = true
  try {
    const res = await createSubscriptionOrder({
      planCode: planCode.value,
      payChannel: selectedChannel.value,
      agreedTerms: true,
      clientRequestId: pendingRequestId.value || buildRequestId(),
    })
    userStore.updateProfile({
      memberStatus: res.memberStatus,
      pointsBalance: res.pointsBalance,
    })
    emit('update:modelValue', false)
    emit('paid', res)
    const payLabel =
      PAY_METHODS.find((item) => item.channel === selectedChannel.value)?.name ?? '模拟支付'
    uni.showToast({
      title: `已通过${payLabel}支付成功，到账 ${res.grantedPoints} 积分`,
      icon: 'none',
    })
  } catch (err) {
    const msg = err instanceof Error ? err.message : '支付确认失败，请稍后重试'
    uni.showToast({ title: msg, icon: 'none' })
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <view v-if="modelValue" class="sub-modal-mask" @click="handleMaskClick">
    <!-- 状态 20：1:1 复刻 static/pages/mine.html 开通订阅底部弹出 Sheet -->
    <view v-if="step === 'benefits'" class="sub-sheet" @click.stop>
      <view class="sub-sheet-hero">
        <view class="sub-sheet-head">
          <image class="sub-sheet-head-icon" :src="ICON_BOLT_WHITE_LG" mode="aspectFit" />
          <view class="sub-sheet-head-text">
            <view class="sub-sheet-head-title">开通订阅</view>
            <view class="sub-sheet-head-sub">解锁全部高级功能</view>
          </view>
        </view>
        <image class="sub-sheet-watermark" :src="ICON_BOLT_WATERMARK" mode="aspectFit" />
        <view class="sub-sheet-hero-fade" />
      </view>

      <view class="sub-sheet-body">
        <view class="sub-benefit-list">
          <view v-for="(item, idx) in benefitItems" :key="idx" class="sub-benefit-item">
            <image class="sub-benefit-check" :src="ICON_CHECK_DARK" mode="aspectFit" />
            <text class="sub-benefit-label">{{ item }}</text>
          </view>
        </view>

        <view class="sub-cta-wrap">
          <button class="btn-reset sub-cta-btn" @click="handleOpenCheckout">
            立即开通 ¥{{ priceShort }}/月
          </button>
        </view>

        <view class="sub-agree-row" @click="agreedTerms = !agreedTerms">
          <view class="sub-agree-box" :class="{ unchecked: !agreedTerms }">
            <image v-if="agreedTerms" class="sub-agree-tick" :src="ICON_CHECK_WHITE" mode="aspectFit" />
          </view>
          <text class="sub-agree-text">
            我已阅读并同意本平台《会员服务协议》《自动扣费协议》，虚拟商品一经支付不支持退款
          </text>
        </view>
      </view>
    </view>

    <!-- 状态 21：1:1 复刻 static/pages/mine.html 跨端通用确认支付弹窗 -->
    <view v-else class="pay-sheet" @click.stop>
      <view class="pay-sheet-header">
        <text class="pay-sheet-title">确认支付</text>
        <button class="btn-reset pay-close-btn" aria-label="关闭" @click="handleBackToBenefits">
          <image class="pay-close-icon" :src="ICON_CLOSE_DARK" mode="aspectFit" />
        </button>
      </view>

      <view class="pay-amount-box">
        <view class="pay-amount-main">
          <text class="pay-currency">¥</text>{{ priceFormatted }}
        </view>
        <view class="pay-amount-tags">
          <text class="pay-discount-tag">{{ promoTag }}</text>
          <text class="pay-origin-price">¥{{ originPriceFormatted }}/月</text>
        </view>
      </view>

      <view class="pay-card">
        <view class="pay-card-row pay-product-row">
          <view class="pay-product-icon">
            <image class="pay-product-svg" :src="ICON_MEDICAL_BADGE_BLUE" mode="aspectFit" />
          </view>
          <view class="pay-product-info">
            <view class="pay-product-title">{{ planName }}</view>
            <view class="pay-product-sub">AI健康问诊 · 每月赠送{{ monthlyPointsGrant }}积分</view>
          </view>
        </view>
        <view class="pay-card-row pay-meta-row">
          <text class="pay-meta-label">开通账号</text>
          <text class="pay-meta-value">{{ accountDisplay }}</text>
        </view>
        <view class="pay-card-row pay-meta-row">
          <text class="pay-meta-label">续费说明</text>
          <text class="pay-meta-value">到期自动续费，可随时取消</text>
        </view>
      </view>

      <view class="pay-card pay-method-card">
        <view class="pay-section-label">支付方式</view>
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
                class="pay-radio-tick"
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
          {{ submitting ? '支付确认中...' : `确认支付 ¥${priceFormatted}` }}
        </button>
        <view class="pay-footer-note">支付即代表同意《会员服务协议》与《自动续费协议》</view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.sub-modal-mask {
  position: fixed;
  top: 0;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: 950;
  background: rgba(0, 0, 0, 0.45);
  display: flex;
  align-items: flex-end;
  justify-content: center;
}

/* #ifdef H5 */
@media (min-width: 451px) {
  .sub-modal-mask {
    max-width: 375px;
    left: 50%;
    transform: translateX(-50%);
  }
}
/* #endif */

/* ==================== 开通订阅底部弹出 Sheet (1:1 对齐 static/css/mine.css state=20) ==================== */
.sub-sheet {
  position: relative;
  width: 100%;
  border-radius: 16px 16px 0 0;
  overflow: hidden;
  background: #ffffff;
}

.sub-sheet-hero {
  position: relative;
  height: 150px;
  padding: 26px 20px 0;
  background: linear-gradient(125deg, #165dff 0%, #2c6fff 55%, #5a7eff 100%);
  overflow: hidden;
}

.sub-sheet-hero-fade {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 54px;
  background: linear-gradient(180deg, rgba(255, 255, 255, 0) 0%, #ffffff 100%);
  pointer-events: none;
  z-index: 2;
}

.sub-sheet-head {
  position: relative;
  z-index: 3;
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.sub-sheet-head-icon {
  margin-top: 2px;
  width: 24px;
  height: 26px;
  flex-shrink: 0;
}

.sub-sheet-head-text {
  flex: 1;
  min-width: 0;
}

.sub-sheet-head-title {
  font-size: 20px;
  font-weight: 600;
  color: #ffffff;
  line-height: 26px;
}

.sub-sheet-head-sub {
  margin-top: 4px;
  font-size: 13px;
  color: rgba(255, 255, 255, 0.92);
  line-height: 18px;
}

.sub-sheet-watermark {
  position: absolute;
  right: -4px;
  top: 6px;
  width: 136px;
  height: 148px;
  z-index: 1;
  opacity: 0.82;
  pointer-events: none;
}

.sub-sheet-body {
  position: relative;
  z-index: 4;
  margin: -58px 14px 0;
  padding: 24px 22px calc(26px + env(safe-area-inset-bottom));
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

.sub-benefit-label {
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

.sub-cta-btn:active {
  background: var(--primary-hover);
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

.sub-agree-tick {
  width: 10px;
  height: 10px;
}

.sub-agree-text {
  font-size: 12px;
  color: var(--text-3);
  line-height: 18px;
}

/* ==================== 通用确认支付弹窗 (1:1 对齐 static/css/mine.css state=21) ==================== */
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
  line-height: 22px;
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
  letter-spacing: -0.5px;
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
  border-radius: var(--radius-pill);
  background: var(--primary-light);
  color: var(--primary);
  font-size: 11px;
  font-weight: 500;
  line-height: 16px;
}

.pay-origin-price {
  font-size: 12px;
  color: var(--text-3);
  text-decoration: line-through;
}

.pay-card {
  background: var(--bg-card);
  border-radius: var(--radius-md);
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

.pay-product-svg {
  width: 22px;
  height: 22px;
}

.pay-product-info {
  flex: 1;
  min-width: 0;
}

.pay-product-title {
  font-size: 15px;
  font-weight: 500;
  color: var(--text-1);
  line-height: 21px;
}

.pay-product-sub {
  margin-top: 2px;
  font-size: 12px;
  color: var(--text-3);
  line-height: 17px;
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
  border-radius: var(--radius-xs);
  background: var(--primary-light);
  color: var(--primary);
  font-size: 11px;
  line-height: 16px;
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

.pay-radio-tick {
  width: 10px;
  height: 10px;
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
  line-height: 16px;
}
</style>
