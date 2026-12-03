<script setup lang="ts">
import { onLoad, onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { createExpertConsultOrder, getExpertDetail } from '@/api/expert'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import SubscriptionModal from '@/components/SubscriptionModal.vue'
import { useUserStore } from '@/store/user'
import type { ExpertDetailVO } from '@/types/expert'
import type { SubscriptionOrderResultVO } from '@/types/subscription'
import { ICON_BOLT_WHITE_LG, ICON_CLOSE_DARK } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '专家详情',
  },
})

const userStore = useUserStore()
const expertId = ref<number>(0)
const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const detail = ref<ExpertDetailVO | null>(null)

const showCostSheet = ref<boolean>(false)
const showPointsSheet = ref<boolean>(false)
const showSubModal = ref<boolean>(false)
const submitting = ref<boolean>(false)
const pendingRequestId = ref<string>('')

const hasEnoughPoints = computed(() => {
  if (!detail.value) return false
  return detail.value.userPointsBalance >= detail.value.textConsultPoints
})

/** 首格指标优先从专家履历中提取从医年限，无年限记录时回退显示文字咨询积分 */
const firstStatCell = computed(() => {
  if (!detail.value) {
    return { num: '--', label: '从医经验' }
  }
  const match = detail.value.bio.match(/(\d+\s*年)/)
  if (match) {
    return { num: match[1].replace(/\s+/g, ''), label: '从医经验' }
  }
  return { num: `${detail.value.textConsultPoints}积分`, label: '文字咨询' }
})

function buildRequestId(): string {
  return `exp_${Date.now()}_${Math.random().toString(36).slice(2, 10)}`
}

async function fetchDetail(): Promise<void> {
  if (!expertId.value) {
    loadError.value = true
    loading.value = false
    return
  }
  loading.value = true
  loadError.value = false
  try {
    const res = await getExpertDetail(expertId.value)
    detail.value = res
    userStore.updateProfile({ pointsBalance: res.userPointsBalance })
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onLoad((query) => {
  const parsed = Number(query?.id ?? 0)
  expertId.value = Number.isFinite(parsed) && parsed > 0 ? parsed : 0
})

onShow(() => {
  if (expertId.value > 0) {
    void fetchDetail()
  } else {
    loading.value = false
    loadError.value = true
  }
})

function handlePrimaryConsult(): void {
  if (!detail.value) return
  if (detail.value.activeOrderId) {
    uni.navigateTo({ url: `/pages-sub/experts/consult?orderId=${detail.value.activeOrderId}` })
    return
  }
  pendingRequestId.value = buildRequestId()
  showCostSheet.value = true
}

function openPointsSheet(): void {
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

async function handleConfirmOrder(): Promise<void> {
  if (!detail.value || submitting.value) return
  if (!hasEnoughPoints.value) {
    openPointsSheet()
    return
  }
  submitting.value = true
  try {
    const order = await createExpertConsultOrder(detail.value.id, {
      consultType: 'TEXT',
      clientRequestId: pendingRequestId.value || buildRequestId(),
      confirmConsume: true,
    })
    showCostSheet.value = false
    userStore.updateProfile({ pointsBalance: order.userPointsBalance })
    uni.showToast({
      title: `已开启咨询，扣除 ${order.pointsCost} 积分`,
      icon: 'success',
    })
    uni.navigateTo({ url: `/pages-sub/experts/consult?orderId=${order.id}` })
  } catch {
    // 错误提示由请求拦截器统一展示，保持弹窗以便用户查看余额或重试
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <view class="page-shell detail-page">
    <AppNavBar title="详情" :show-back="true" variant="transparent" />

    <scroll-view scroll-y class="eh-detail-body">
      <PageState v-if="loading" status="loading" message="正在加载专家详情..." />
      <PageState
        v-else-if="loadError || !detail"
        status="error"
        message="专家详情加载失败，请重试"
        @retry="fetchDetail"
      />

      <template v-else>
        <!-- 1. 头部基础信息（1:1 复刻原型 56） -->
        <view class="eh-detail-header">
          <image
            v-if="detail.avatarUrl"
            class="eh-avatar-lg-img"
            :src="detail.avatarUrl"
            mode="aspectFill"
          />
          <view v-else class="eh-avatar-lg">{{ detail.initial }}</view>
          <view class="eh-detail-meta">
            <view class="eh-detail-name">{{ detail.name }}</view>
            <view class="eh-detail-role">
              {{ detail.department }} · {{ detail.title }}
            </view>
          </view>
        </view>

        <!-- 2. 三栏统计卡片 -->
        <view class="eh-stat-grid">
          <view class="eh-stat-card">
            <view class="eh-stat-num">{{ firstStatCell.num }}</view>
            <view class="eh-stat-label">{{ firstStatCell.label }}</view>
          </view>
          <view class="eh-stat-card">
            <view class="eh-stat-num">{{ detail.rating.toFixed(1) }}分</view>
            <view class="eh-stat-label">用户评分</view>
          </view>
          <view class="eh-stat-card">
            <view class="eh-stat-num">{{ detail.consultCountText }}</view>
            <view class="eh-stat-label">问诊人数</view>
          </view>
        </view>

        <!-- 3. 纯白简介卡片 -->
        <view class="eh-bio-card">
          {{ detail.bio || '该专家暂未补充个人履历说明，以上资质信息经平台运营审核收录。' }}
        </view>

        <!-- 4. 擅长领域标签（直接铺在页面灰底上） -->
        <view v-if="detail.specialtyTags.length > 0" class="eh-skill-tags">
          <text
            v-for="tag in detail.specialtyTags"
            :key="tag"
            class="eh-skill-tag"
          >
            {{ tag }}
          </text>
        </view>

        <!-- 极简合规备注行 -->
        <view class="eh-detail-footnote">
          <view>执业医院：{{ detail.hospitalName }}（{{ detail.city }}） · 文字咨询 {{ detail.textConsultPoints }} 积分/次</view>
          <view>{{ detail.voiceVideoNotice }}</view>
          <view>提示：咨询回复仅供健康参考，不能替代面诊与处方。</view>
        </view>
      </template>
    </scroll-view>

    <!-- 底部主行动按钮（融入页面底色，复刻原型 56） -->
    <view v-if="detail && !loading && !loadError" class="eh-detail-footer">
      <button class="btn-reset eh-primary-btn" @click="handlePrimaryConsult">
        {{ detail.activeOrderId ? '继续当前咨询（无需重复扣分）' : '立即咨询' }}
      </button>
    </view>

    <!-- 原型 54：积分消费二次确认弹窗 -->
    <view v-if="showCostSheet && detail" class="dialog-mask" @click="showCostSheet = false">
      <view class="eh-sheet-box" @click.stop>
        <view class="eh-sheet-header">
          <text class="eh-sheet-title">线上文字咨询</text>
          <button class="btn-reset eh-sheet-close" @click="showCostSheet = false">
            <image class="eh-close-icon" :src="ICON_CLOSE_DARK" mode="aspectFit" />
          </button>
        </view>
        <view class="eh-sheet-center">
          <view class="eh-diamond-icon">
            <image class="eh-diamond-bolt" :src="ICON_BOLT_WHITE_LG" mode="aspectFit" />
          </view>
          <view class="eh-cost-desc">文字咨询 将消耗</view>
          <view class="eh-cost-num">{{ detail.textConsultPoints }}积分/次</view>

          <view class="eh-rule-note">
            当前仅开放线上文字咨询，建议仅供健康参考，可随时结束会话。
          </view>

          <button
            v-if="hasEnoughPoints"
            class="btn-reset eh-sheet-cta"
            :disabled="submitting"
            @click="handleConfirmOrder"
          >
            {{ submitting ? '正在创建会话...' : '立即咨询' }}
          </button>
          <button
            v-else
            class="btn-reset eh-sheet-cta warn"
            @click="openPointsSheet"
          >
            积分不足，查看订阅获取 300 积分
          </button>

          <view class="eh-sheet-foot-note">
            当前可用积分：{{ detail.userPointsBalance }}
          </view>
        </view>
      </view>
    </view>

    <!-- 原型 55：可用积分查看弹窗（统一 300 积分口径） -->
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
.detail-page {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background: #f7f8fa;
}

.eh-detail-body {
  flex: 1;
  min-height: 0;
  padding: 10px 14px 20px;
  box-sizing: border-box;
}

.eh-detail-header {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 8px 10px 20px;
}

.eh-avatar-lg,
.eh-avatar-lg-img {
  width: 58px;
  height: 58px;
  border-radius: 50%;
  flex: none;
}

.eh-avatar-lg {
  background: #c9cdd4;
  color: #ffffff;
  font-size: 21px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;
}

.eh-detail-meta {
  flex: 1;
  min-width: 0;
}

.eh-detail-name {
  font-size: 18px;
  font-weight: 500;
  color: #1d2129;
}

.eh-detail-role {
  font-size: 14px;
  color: #86909c;
  margin-top: 4px;
}

.eh-stat-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
}

.eh-stat-card {
  background: #ffffff;
  border-radius: 10px;
  height: 86px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.03);
}

.eh-stat-num {
  font-size: 19px;
  font-weight: 500;
  color: #1d2129;
}

.eh-stat-label {
  font-size: 12px;
  color: #86909c;
}

.eh-bio-card {
  margin-top: 14px;
  background: #ffffff;
  border-radius: 12px;
  padding: 20px 18px;
  font-size: 14px;
  line-height: 1.75;
  color: #4e5969;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.03);
}

.eh-skill-tags {
  margin-top: 16px;
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.eh-skill-tag {
  background: #e8f3ff;
  color: #165dff;
  border-radius: 999px;
  padding: 8px 16px;
  font-size: 14px;
  line-height: 1.2;
}

.eh-detail-footnote {
  margin-top: 18px;
  padding: 0 4px;
  font-size: 12px;
  line-height: 1.65;
  color: #86909c;
}

.eh-detail-footer {
  flex: none;
  padding: 10px 14px calc(env(safe-area-inset-bottom) + 16px);
  background: #f7f8fa;
}

.eh-primary-btn {
  width: 100%;
  height: 46px;
  line-height: 46px;
  border-radius: 999px;
  background: #165dff;
  color: #ffffff;
  font-size: 16px;
  font-weight: 500;
  text-align: center;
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

.eh-rule-note {
  margin-top: 10px;
  font-size: 12px;
  line-height: 1.55;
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

.eh-sheet-cta.warn {
  background: #ff7d00;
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
