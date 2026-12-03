<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { getPointsLedger, getPointsSummary } from '@/api/subscription'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import { useUserStore } from '@/store/user'
import type { PointsLedgerDirection, PointsLedgerItemVO, PointsSummaryVO } from '@/types/subscription'
import { ICON_BOLT_WHITE_LG } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '我的积分',
  },
})

interface DirectionTab {
  key: PointsLedgerDirection
  label: string
}

const DIRECTION_TABS: DirectionTab[] = [
  { key: 'ALL', label: '全部明细' },
  { key: 'GRANT', label: '积分获取' },
  { key: 'CONSUME', label: '积分消耗' },
]

const PAGE_SIZE = 20

const userStore = useUserStore()

const loading = ref<boolean>(true)
const loadingMore = ref<boolean>(false)
const errorMsg = ref<string>('')

const summary = ref<PointsSummaryVO | null>(null)
const ledgers = ref<PointsLedgerItemVO[]>([])
const total = ref<number>(0)
const pageNum = ref<number>(1)
const direction = ref<PointsLedgerDirection>('ALL')

const hasMore = computed<boolean>(() => ledgers.value.length < total.value)

/** 格式化日期时间展示 */
function formatTime(raw: string | null | undefined): string {
  if (!raw) return '--'
  return raw.replace('T', ' ').slice(0, 16)
}

/** 初次加载或刷新积分汇总与首页流水 */
async function loadData(): Promise<void> {
  loading.value = true
  errorMsg.value = ''
  pageNum.value = 1
  try {
    const [summaryRes, ledgerPage] = await Promise.all([
      getPointsSummary(),
      getPointsLedger({ direction: direction.value, page: 1, pageSize: PAGE_SIZE }),
    ])
    summary.value = summaryRes
    ledgers.value = ledgerPage.list
    total.value = ledgerPage.total
    userStore.updateProfile({
      memberStatus: summaryRes.memberStatus,
      pointsBalance: summaryRes.pointsBalance,
    })
  } catch (err) {
    errorMsg.value = err instanceof Error ? err.message : '加载积分账本失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

/** 切换流水筛选方向 */
async function switchDirection(nextDir: PointsLedgerDirection): Promise<void> {
  if (direction.value === nextDir || loading.value) return
  direction.value = nextDir
  pageNum.value = 1
  try {
    const ledgerPage = await getPointsLedger({
      direction: nextDir,
      page: 1,
      pageSize: PAGE_SIZE,
    })
    ledgers.value = ledgerPage.list
    total.value = ledgerPage.total
  } catch (err) {
    const msg = err instanceof Error ? err.message : '筛选积分明细失败'
    uni.showToast({ title: msg, icon: 'none' })
  }
}

/** 加载下一页流水 */
async function loadMore(): Promise<void> {
  if (!hasMore.value || loadingMore.value) return
  loadingMore.value = true
  const nextPage = pageNum.value + 1
  try {
    const ledgerPage = await getPointsLedger({
      direction: direction.value,
      page: nextPage,
      pageSize: PAGE_SIZE,
    })
    ledgers.value = [...ledgers.value, ...ledgerPage.list]
    total.value = ledgerPage.total
    pageNum.value = nextPage
  } catch (err) {
    const msg = err instanceof Error ? err.message : '加载更多明细失败'
    uni.showToast({ title: msg, icon: 'none' })
  } finally {
    loadingMore.value = false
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

function goSubscription(): void {
  uni.navigateTo({ url: '/pages-sub/subscription/index' })
}
</script>

<template>
  <view class="page-shell points-page">
    <AppNavBar title="我的积分" :show-back="true" @back="goBack" />

    <PageState
      v-if="loading || errorMsg"
      :status="loading ? 'loading' : 'error'"
      :message="loading ? '正在同步权威积分账本...' : errorMsg"
      @retry="loadData"
    />

    <scroll-view v-else-if="summary" scroll-y class="points-scroll">
      <!-- 顶部可用积分概览卡片（对齐原型 55 + 300 积分口径） -->
      <view class="points-hero-card">
        <view class="points-hero-top">
          <view class="points-balance-left">
            <view class="points-diamond-badge">
              <image class="points-diamond-bolt" :src="ICON_BOLT_WHITE_LG" mode="aspectFit" />
            </view>
            <view>
              <view class="points-label-row">
                <text class="points-label">当前可用积分</text>
                <text class="points-member-tag">
                  {{ summary.memberStatus === 'VIP' ? '连续包月 VIP' : '普通用户' }}
                </text>
              </view>
              <view class="points-balance-val">{{ summary.pointsBalance }}</view>
            </view>
          </view>
          <button class="btn-reset points-sub-btn" @click="goSubscription">
            {{ summary.memberStatus === 'VIP' ? '续订/管理' : '升级领 300 积分' }}
          </button>
        </view>

        <view class="points-stat-row">
          <view class="points-stat-cell">
            <text class="points-stat-num">+{{ summary.totalGranted }}</text>
            <text class="points-stat-label">累计获取</text>
          </view>
          <view class="points-stat-divider" />
          <view class="points-stat-cell">
            <text class="points-stat-num">-{{ summary.totalConsumed }}</text>
            <text class="points-stat-label">累计消耗</text>
          </view>
          <view class="points-stat-divider" />
          <view class="points-stat-cell">
            <text class="points-stat-num">{{ summary.monthlyGrantPoints }}</text>
            <text class="points-stat-label">月度订阅赠送</text>
          </view>
        </view>
      </view>

      <!-- 规则提示条 -->
      <view class="points-rule-tip">
        {{ summary.rulesNotice }}
      </view>

      <!-- 流水明细列表卡片 -->
      <view class="ledger-card">
        <view class="ledger-tabs">
          <button
            v-for="tab in DIRECTION_TABS"
            :key="tab.key"
            class="btn-reset ledger-tab"
            :class="{ active: direction === tab.key }"
            @click="switchDirection(tab.key)"
          >
            {{ tab.label }}
          </button>
        </view>

        <view v-if="ledgers.length === 0" class="ledger-empty">
          <view class="ledger-empty-title">暂无积分变动流水</view>
          <view class="ledger-empty-desc">
            开通连续包月订阅每月可获赠 300 积分，用于在线专家一对一咨询。
          </view>
          <button class="btn-reset ledger-empty-cta" @click="goSubscription">
            前往开通订阅（每月赠 300 积分）
          </button>
        </view>

        <view v-else class="ledger-list">
          <view v-for="item in ledgers" :key="item.id" class="ledger-item">
            <view class="ledger-item-main">
              <view class="ledger-item-title-row">
                <text class="ledger-item-type">{{ item.changeTypeLabel }}</text>
                <text class="ledger-item-time">{{ formatTime(item.createdAt) }}</text>
              </view>
              <view v-if="item.remark" class="ledger-item-remark">{{ item.remark }}</view>
            </view>
            <view class="ledger-item-right">
              <text
                class="ledger-item-delta"
                :class="item.pointsDelta >= 0 ? 'plus' : 'minus'"
              >
                {{ item.pointsDelta >= 0 ? `+${item.pointsDelta}` : item.pointsDelta }}
              </text>
              <text class="ledger-item-balance">结余 {{ item.balanceAfter }}</text>
            </view>
          </view>

          <view class="ledger-footer">
            <button
              v-if="hasMore"
              class="btn-reset ledger-more-btn"
              :disabled="loadingMore"
              @click="loadMore"
            >
              {{ loadingMore ? '正在加载...' : '加载更多明细' }}
            </button>
            <text v-else class="ledger-end-text">已显示全部 {{ total }} 条账本流水</text>
          </view>
        </view>
      </view>

      <view class="safe-bottom-spacer" />
    </scroll-view>
  </view>
</template>

<style lang="scss" scoped>
.points-page {
  height: 100vh;
  background: var(--bg-page);
}

.points-scroll {
  flex: 1;
  min-height: 0;
  padding: 12px 14px 20px;
}

.points-hero-card {
  padding: 18px 16px 14px;
  border-radius: 16px;
  background: linear-gradient(125deg, #165dff 0%, #572cff 65%, #722ed1 100%);
  color: #ffffff;
  box-shadow: 0 4px 16px rgba(22, 93, 255, 0.16);
}

.points-hero-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.points-balance-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.points-diamond-badge {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.22);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.points-diamond-bolt {
  width: 24px;
  height: 24px;
}

.points-label-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.points-label {
  font-size: 13px;
  color: rgba(255, 255, 255, 0.9);
}

.points-member-tag {
  padding: 1px 7px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.24);
  font-size: 11px;
  color: #ffffff;
}

.points-balance-val {
  margin-top: 2px;
  font-size: 30px;
  font-weight: 700;
  line-height: 36px;
}

.points-sub-btn {
  padding: 7px 12px;
  border-radius: 999px;
  background: #ffffff;
  color: #462ce0;
  font-size: 12px;
  font-weight: 600;
  flex-shrink: 0;
}

.points-stat-row {
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px solid rgba(255, 255, 255, 0.2);
  display: flex;
  align-items: center;
}

.points-stat-cell {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.points-stat-num {
  font-size: 16px;
  font-weight: 600;
}

.points-stat-label {
  font-size: 11px;
  color: rgba(255, 255, 255, 0.86);
}

.points-stat-divider {
  width: 1px;
  height: 24px;
  background: rgba(255, 255, 255, 0.24);
}

.points-rule-tip {
  margin-top: 10px;
  padding: 10px 12px;
  border-radius: 10px;
  background: #e8f3ff;
  color: #1d4ed8;
  font-size: 12px;
  line-height: 18px;
}

.ledger-card {
  margin-top: 12px;
  padding: 14px;
  border-radius: 14px;
  background: #ffffff;
}

.ledger-tabs {
  display: flex;
  gap: 8px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--divider-color);
}

.ledger-tab {
  flex: 1;
  height: 32px;
  border-radius: 999px;
  background: #f2f3f5;
  color: var(--text-2);
  font-size: 13px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.ledger-tab.active {
  background: var(--primary-light);
  color: var(--primary);
  font-weight: 600;
}

.ledger-empty {
  padding: 28px 12px 18px;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
}

.ledger-empty-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-1);
}

.ledger-empty-desc {
  margin-top: 6px;
  font-size: 13px;
  color: var(--text-3);
  line-height: 19px;
}

.ledger-empty-cta {
  margin-top: 14px;
  padding: 8px 18px;
  border-radius: 999px;
  background: var(--primary);
  color: #ffffff;
  font-size: 13px;
  font-weight: 500;
}

.ledger-list {
  display: flex;
  flex-direction: column;
}

.ledger-item {
  padding: 12px 0;
  border-bottom: 1px solid var(--divider-color);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.ledger-item-main {
  flex: 1;
  min-width: 0;
}

.ledger-item-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.ledger-item-type {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-1);
}

.ledger-item-time {
  font-size: 11px;
  color: var(--text-3);
}

.ledger-item-remark {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-2);
  line-height: 17px;
}

.ledger-item-right {
  text-align: right;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
}

.ledger-item-delta {
  font-size: 16px;
  font-weight: 700;
}

.ledger-item-delta.plus {
  color: #00b42a;
}

.ledger-item-delta.minus {
  color: #f53f3f;
}

.ledger-item-balance {
  font-size: 11px;
  color: var(--text-3);
}

.ledger-footer {
  padding-top: 14px;
  text-align: center;
}

.ledger-more-btn {
  display: inline-flex;
  padding: 6px 16px;
  border-radius: 999px;
  background: var(--primary-light);
  color: var(--primary);
  font-size: 13px;
}

.ledger-end-text {
  font-size: 12px;
  color: var(--text-3);
}
</style>
