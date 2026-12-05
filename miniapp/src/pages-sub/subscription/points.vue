<script setup lang="ts">
/**
 * 我的积分账本页：采用纯色极简医疗健康资产设计（零渐变、微边框、清晰数字层级），
 * 展示当前可用积分、累计收支与流水明细
 */
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { getPointsLedger, getPointsSummary } from '@/api/subscription'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import { useUserStore } from '@/store/user'
import type { PointsLedgerDirection, PointsLedgerItemVO, PointsSummaryVO } from '@/types/subscription'
import {
  ICON_BOLT_BLUE_SM,
  ICON_INFO_GRAY_SM,
  ICON_LEDGER_IN_GREEN,
  ICON_LEDGER_OUT_SLATE,
} from '@/utils/icons'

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

/**
 * 格式化日期时间展示
 */
function formatTime(raw: string | null | undefined): string {
  if (!raw) return '--'
  return raw.replace('T', ' ').slice(0, 16)
}

/**
 * 格式化积分数字为千分位文本（兼容 H5 与微信小程序双端）
 */
function formatPoints(val: number): string {
  if (!Number.isFinite(val)) return '0'
  return Math.trunc(val)
    .toString()
    .replace(/\B(?=(\d{3})+(?!\d))/g, ',')
}

/**
 * 初次加载或刷新积分汇总与首页流水
 */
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

/**
 * 切换流水筛选方向
 */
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

/**
 * 加载下一页流水
 */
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
      <!-- 顶部纯白极简可用积分资产卡 -->
      <view class="points-hero-card">
        <view class="points-hero-top">
          <view class="points-hero-main">
            <view class="points-label-row">
              <view class="points-icon-badge">
                <image class="points-icon-bolt" :src="ICON_BOLT_BLUE_SM" mode="aspectFit" />
              </view>
              <text class="points-label">当前可用积分</text>
              <text
                class="points-member-tag"
                :class="{ 'is-vip': summary.memberStatus === 'VIP' }"
              >
                {{ summary.memberStatus === 'VIP' ? '连续包月 VIP' : '普通用户' }}
              </text>
            </view>
            <view class="points-balance-val">{{ formatPoints(summary.pointsBalance) }}</view>
          </view>

          <button
            class="btn-reset points-sub-btn"
            :class="summary.memberStatus === 'VIP' ? 'is-soft' : 'is-solid'"
            @click="goSubscription"
          >
            {{ summary.memberStatus === 'VIP' ? '续订/管理' : '升级领 300 积分' }}
          </button>
        </view>

        <!-- 三列数据统计浅雾灰舱 -->
        <view class="points-stat-row">
          <view class="points-stat-cell">
            <text class="points-stat-num is-gain">+{{ formatPoints(summary.totalGranted) }}</text>
            <text class="points-stat-label">累计获取</text>
          </view>
          <view class="points-stat-divider" />
          <view class="points-stat-cell">
            <text class="points-stat-num is-spend">-{{ formatPoints(summary.totalConsumed) }}</text>
            <text class="points-stat-label">累计消耗</text>
          </view>
          <view class="points-stat-divider" />
          <view class="points-stat-cell">
            <text class="points-stat-num is-grant">{{ formatPoints(summary.monthlyGrantPoints) }}</text>
            <text class="points-stat-label">月度订阅赠送</text>
          </view>
        </view>
      </view>

      <!-- 克制白灰细框规则提示条 -->
      <view class="points-rule-tip">
        <image class="points-rule-icon" :src="ICON_INFO_GRAY_SM" mode="aspectFit" />
        <text class="points-rule-text">{{ summary.rulesNotice }}</text>
      </view>

      <!-- 流水明细列表卡片 -->
      <view class="ledger-card">
        <!-- iOS 风格分段筛选条 -->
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
            <view
              class="ledger-item-badge"
              :class="item.pointsDelta >= 0 ? 'is-plus' : 'is-minus'"
            >
              <image
                class="ledger-item-badge-icon"
                :src="item.pointsDelta >= 0 ? ICON_LEDGER_IN_GREEN : ICON_LEDGER_OUT_SLATE"
                mode="aspectFit"
              />
            </view>

            <view class="ledger-item-main">
              <view class="ledger-item-type">{{ item.changeTypeLabel }}</view>
              <view v-if="item.remark" class="ledger-item-remark">{{ item.remark }}</view>
              <view class="ledger-item-time">{{ formatTime(item.createdAt) }}</view>
            </view>

            <view class="ledger-item-right">
              <text
                class="ledger-item-delta"
                :class="item.pointsDelta >= 0 ? 'plus' : 'minus'"
              >
                {{
                  item.pointsDelta >= 0
                    ? `+${formatPoints(item.pointsDelta)}`
                    : `-${formatPoints(Math.abs(item.pointsDelta))}`
                }}
              </text>
              <text class="ledger-item-balance">结余 {{ formatPoints(item.balanceAfter) }}</text>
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
  background-color: #f6f7f9;
}

.points-scroll {
  flex: 1;
  min-height: 0;
  padding: 14px 16px 24px;
}

/* 顶部纯白极简资产卡（零渐变，1px 微边框定界） */
.points-hero-card {
  padding: 20px 18px 16px;
  border-radius: 16px;
  background-color: #ffffff;
  border: 1px solid #eaedf2;
}

.points-hero-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.points-hero-main {
  flex: 1;
  min-width: 0;
}

.points-label-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.points-icon-badge {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background-color: #eef4ff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.points-icon-bolt {
  width: 13px;
  height: 13px;
}

.points-label {
  font-size: 13px;
  font-weight: 500;
  color: #64748b;
}

.points-member-tag {
  padding: 2px 8px;
  border-radius: 999px;
  background-color: #f2f4f7;
  font-size: 11px;
  font-weight: 500;
  color: #64748b;
  line-height: 16px;

  &.is-vip {
    background-color: #eef4ff;
    color: #165dff;
  }
}

.points-balance-val {
  margin-top: 8px;
  font-size: 36px;
  font-weight: 700;
  line-height: 42px;
  letter-spacing: -0.8px;
  color: #0f172a;
  font-variant-numeric: tabular-nums;
}

.points-sub-btn {
  margin-top: 2px;
  padding: 7px 14px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  line-height: 16px;
  flex-shrink: 0;

  &.is-soft {
    background-color: #eef4ff;
    color: #165dff;
  }

  &.is-solid {
    background-color: #165dff;
    color: #ffffff;
  }
}

/* 下部三列指标浅雾灰舱 */
.points-stat-row {
  margin-top: 18px;
  padding: 12px 4px;
  border-radius: 12px;
  background-color: #f7f9fc;
  display: flex;
  align-items: center;
}

.points-stat-cell {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
}

.points-stat-num {
  font-size: 16px;
  font-weight: 600;
  line-height: 22px;
  font-variant-numeric: tabular-nums;

  &.is-gain {
    color: #0d9458;
  }

  &.is-spend {
    color: #334155;
  }

  &.is-grant {
    color: #165dff;
  }
}

.points-stat-label {
  font-size: 11.5px;
  color: #64748b;
}

.points-stat-divider {
  width: 1px;
  height: 24px;
  background-color: #e5e9f0;
}

/* 规则说明细框条 */
.points-rule-tip {
  margin-top: 12px;
  padding: 11px 14px;
  border-radius: 12px;
  background-color: #ffffff;
  border: 1px solid #eaedf2;
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.points-rule-icon {
  width: 14px;
  height: 14px;
  margin-top: 2px;
  flex-shrink: 0;
}

.points-rule-text {
  flex: 1;
  font-size: 12px;
  line-height: 18px;
  color: #64748b;
}

/* 流水明细白色容器 */
.ledger-card {
  margin-top: 12px;
  padding: 16px;
  border-radius: 16px;
  background-color: #ffffff;
  border: 1px solid #eaedf2;
}

/* iOS 风格 Segmented Control 分段切换轨道 */
.ledger-tabs {
  display: flex;
  gap: 4px;
  padding: 3px;
  border-radius: 10px;
  background-color: #f2f4f7;
}

.ledger-tab {
  flex: 1;
  height: 32px;
  border-radius: 8px;
  background-color: transparent;
  color: #64748b;
  font-size: 13px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: background-color 0.15s ease, color 0.15s ease;
}

.ledger-tab.active {
  background-color: #ffffff;
  color: #0f172a;
  font-weight: 600;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.08);
}

.ledger-empty {
  padding: 32px 12px 20px;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
}

.ledger-empty-title {
  font-size: 15px;
  font-weight: 600;
  color: #0f172a;
}

.ledger-empty-desc {
  margin-top: 6px;
  font-size: 13px;
  color: #64748b;
  line-height: 19px;
}

.ledger-empty-cta {
  margin-top: 16px;
  padding: 9px 18px;
  border-radius: 999px;
  background-color: #165dff;
  color: #ffffff;
  font-size: 13px;
  font-weight: 500;
}

.ledger-list {
  margin-top: 6px;
  display: flex;
  flex-direction: column;
}

.ledger-item {
  padding: 14px 0;
  border-bottom: 1px solid #f1f3f6;
  display: flex;
  align-items: flex-start;
  gap: 12px;

  &:last-of-type {
    border-bottom: none;
  }
}

.ledger-item-badge {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  margin-top: 1px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;

  &.is-plus {
    background-color: #ecfdf3;
  }

  &.is-minus {
    background-color: #f2f4f7;
  }
}

.ledger-item-badge-icon {
  width: 14px;
  height: 14px;
}

.ledger-item-main {
  flex: 1;
  min-width: 0;
}

.ledger-item-type {
  font-size: 14.5px;
  font-weight: 600;
  color: #0f172a;
  line-height: 20px;
}

.ledger-item-remark {
  margin-top: 3px;
  font-size: 12.5px;
  color: #64748b;
  line-height: 18px;
}

.ledger-item-time {
  margin-top: 4px;
  font-size: 11.5px;
  color: #94a3b8;
  font-variant-numeric: tabular-nums;
}

.ledger-item-right {
  text-align: right;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 3px;
}

.ledger-item-delta {
  font-size: 16.5px;
  font-weight: 700;
  line-height: 22px;
  font-variant-numeric: tabular-nums;
}

.ledger-item-delta.plus {
  color: #0d9458;
}

.ledger-item-delta.minus {
  color: #1e293b;
}

.ledger-item-balance {
  font-size: 11.5px;
  color: #94a3b8;
  font-variant-numeric: tabular-nums;
}

.ledger-footer {
  padding-top: 12px;
  border-top: 1px solid #f1f3f6;
  text-align: center;
}

.ledger-more-btn {
  display: inline-flex;
  padding: 6px 16px;
  border-radius: 999px;
  background-color: #eef4ff;
  color: #165dff;
  font-size: 13px;
  font-weight: 500;
}

.ledger-end-text {
  font-size: 12px;
  color: #94a3b8;
}
</style>
