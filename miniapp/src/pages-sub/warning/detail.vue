<script setup lang="ts">
import { onLoad } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { getHealthTrend, getHealthWarningDetail, getHealthWarnings } from '@/api/health'
import AppNavBar from '@/components/AppNavBar.vue'
import BpTrendChart from '@/components/BpTrendChart.vue'
import DisclaimerBar from '@/components/DisclaimerBar.vue'
import PageState from '@/components/PageState.vue'
import { useAppStore } from '@/store/app'
import type { HealthTrendVO, HealthWarningDetailVO } from '@/types/health'
import { ICON_INSIGHT_ADVICE_WHITE, ICON_INSIGHT_ALERT_WHITE, ICON_TREND_GREEN } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '预警详情',
  },
})

const appStore = useAppStore()
const warningId = ref<number>(0)
const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const detail = ref<HealthWarningDetailVO | null>(null)
const trendDays = ref<7 | 30>(30)
const customTrend = ref<HealthTrendVO | null>(null)
const switchingDays = ref<boolean>(false)

const activeTrend = computed(() => customTrend.value ?? detail.value?.trend ?? null)

async function fetchDetail(): Promise<void> {
  if (!warningId.value) {
    loadError.value = true
    loading.value = false
    return
  }
  loading.value = true
  loadError.value = false
  try {
    const res = await getHealthWarningDetail(warningId.value)
    detail.value = res
    customTrend.value = null
    trendDays.value = 30
    // 同步全局未读小红点状态
    const unreadPage = await getHealthWarnings(1, 1, 'UNREAD')
    appStore.setHasUnreadWarning(unreadPage.total > 0)
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onLoad((query) => {
  const idNum = Number(query?.id ?? 0)
  warningId.value = Number.isFinite(idNum) && idNum > 0 ? idNum : 0
  void fetchDetail()
})

async function handleSwitchDays(days: 7 | 30): Promise<void> {
  if (!detail.value || trendDays.value === days || switchingDays.value) return
  trendDays.value = days
  if (days === 30) {
    customTrend.value = null
    return
  }
  switchingDays.value = true
  try {
    customTrend.value = await getHealthTrend(detail.value.warning.metricType, days)
  } catch {
    trendDays.value = 30
  } finally {
    switchingDays.value = false
  }
}

function goRealtime(): void {
  uni.navigateTo({ url: '/pages-sub/warning/realtime' })
}

function goAiChat(): void {
  uni.switchTab({ url: '/pages/ai-chat/index' })
}
</script>

<template>
  <view class="page-shell detail-page">
    <AppNavBar title="预警详情" :show-back="true" />

    <scroll-view scroll-y class="detail-scroll">
      <view class="detail-inner">
        <PageState v-if="loading" status="loading" message="正在生成健康数据报告..." />
        <PageState
          v-else-if="loadError || !detail"
          status="error"
          message="预警详情加载失败，请重试"
          @retry="fetchDetail"
        />

        <template v-else>
          <!-- 1. 预警概要卡片 -->
          <view class="warning-card">
            <view class="warning-card-head">
              <text class="warning-card-title">{{ detail.warning.title }}</text>
              <text class="warning-risk-level">{{ detail.warning.riskLevelLabel }}</text>
            </view>
            <view class="warning-meta-line">
              <text>触发指标：{{ detail.warning.metricLabel }} {{ detail.warning.triggerValue }}</text>
              <text>规则版本：{{ detail.ruleVersion }}</text>
            </view>
            <view class="warning-time-line">触发时间：{{ detail.warning.triggeredAt }}</view>
            <view class="warning-card-desc">{{ detail.warning.detailText }}</view>
          </view>

          <!-- 2. 指标趋势图卡片 -->
          <view class="warning-card">
            <view class="trend-card-head">
              <view class="trend-card-title">
                <image class="trend-icon-img" :src="ICON_TREND_GREEN" mode="aspectFit" />
                <text>{{ activeTrend?.metricLabel ?? detail.warning.metricLabel }}趋势图</text>
              </view>
              <view class="days-switch">
                <button
                  class="btn-reset days-btn"
                  :class="{ active: trendDays === 7 }"
                  @click="handleSwitchDays(7)"
                >
                  近7天
                </button>
                <button
                  class="btn-reset days-btn"
                  :class="{ active: trendDays === 30 }"
                  @click="handleSwitchDays(30)"
                >
                  近30天
                </button>
              </view>
            </view>

            <!-- 最新指标 & 平均指标块 -->
            <view v-if="activeTrend" class="bp-summary-grid">
              <view class="bp-summary-box">
                <view class="bp-value">{{ activeTrend.latestValue }}</view>
                <view class="bp-label">最新{{ activeTrend.metricLabel }} ({{ activeTrend.unit }})</view>
                <text class="bp-pill">{{ activeTrend.latestTrendLabel }}</text>
              </view>
              <view class="bp-summary-box">
                <view class="bp-value">{{ activeTrend.averageValue }}</view>
                <view class="bp-label">平均{{ activeTrend.metricLabel }} ({{ activeTrend.unit }})</view>
                <text class="bp-pill">{{ activeTrend.averageTrendLabel }}</text>
              </view>
            </view>

            <!-- 图例 -->
            <view v-if="activeTrend?.series?.length" class="bp-legend-row">
              <view v-for="s in activeTrend.series" :key="s.name" class="bp-legend-item">
                <view class="legend-line" :style="{ backgroundColor: s.color }" />
                <text>{{ s.name }}</text>
              </view>
            </view>

            <!-- uCharts 折线趋势图 -->
            <BpTrendChart :trend="activeTrend" :height-px="196" />
          </view>

          <!-- 3. 关键关注与健康建议卡片（横向滑动） -->
          <view class="warning-card">
            <view class="analysis-lead">{{ detail.analysisLead }}</view>
            <scroll-view scroll-x class="analysis-h-scroll">
              <view class="analysis-h-row">
                <view
                  v-for="(insight, idx) in detail.insights"
                  :key="idx"
                  class="insight-card"
                  :class="insight.theme"
                >
                  <view>
                    <view class="insight-title">{{ insight.title }}</view>
                    <view class="insight-desc">{{ insight.description }}</view>
                  </view>
                  <view class="insight-icon-bottom">
                    <view class="insight-circle" :class="insight.theme">
                      <image
                        class="insight-icon-img"
                        :src="insight.theme === 'blue' ? ICON_INSIGHT_ALERT_WHITE : ICON_INSIGHT_ADVICE_WHITE"
                        mode="aspectFit"
                      />
                    </view>
                  </view>
                </view>
              </view>
            </scroll-view>
          </view>

          <!-- 免责声明与后续引导 -->
          <DisclaimerBar :text="detail.disclaimer" />

          <view class="detail-actions">
            <button class="btn-reset action-btn is-secondary" @click="goRealtime">
              记录或查看实时数据
            </button>
            <button class="btn-reset action-btn is-primary" @click="goAiChat">
              咨询 AI 健康助手
            </button>
          </view>
        </template>
      </view>
    </scroll-view>
  </view>
</template>

<style lang="scss" scoped>
.detail-page {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: var(--bg-page);
}

.detail-scroll {
  flex: 1;
  min-height: 0;
}

.detail-inner {
  padding: 12px 16px 28px;
}

.warning-card {
  background-color: #FFFFFF;
  border-radius: 12px;
  padding: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.025);
  margin-bottom: 14px;
}

.warning-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 8px;
}

.warning-card-title {
  font-size: 16px;
  font-weight: 500;
  color: var(--text-1);
}

.warning-risk-level {
  font-size: 15px;
  font-weight: 500;
  color: #D93025;
}

.warning-meta-line {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  font-size: 12.5px;
  color: var(--primary);
  margin-bottom: 4px;
}

.warning-time-line {
  font-size: 12px;
  color: var(--text-3);
  margin-bottom: 10px;
}

.warning-card-desc {
  font-size: 14px;
  line-height: 1.55;
  color: var(--text-2);
}

.trend-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 14px;
}

.trend-card-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  font-weight: 500;
  color: var(--text-1);
}

.trend-icon-img {
  width: 18px;
  height: 18px;
}

.days-switch {
  display: inline-flex;
  background-color: #F2F3F5;
  border-radius: 8px;
  padding: 2px;
}

.days-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1.2;
  padding: 4px 10px;
  font-size: 12px;
  color: var(--text-2);
  border-radius: 6px;

  &.active {
    background-color: #FFFFFF;
    color: var(--primary);
    font-weight: 500;
  }
}

.bp-summary-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  margin-bottom: 16px;
}

.bp-summary-box {
  background-color: #F7F8FA;
  border-radius: 10px;
  padding: 14px 8px;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
}

.bp-value {
  font-size: 22px;
  font-weight: 500;
  color: var(--text-1);
  line-height: 1.2;
  margin-bottom: 4px;
}

.bp-label {
  font-size: 12px;
  color: #86909C;
  margin-bottom: 10px;
}

.bp-pill {
  display: inline-flex;
  align-items: center;
  padding: 3px 10px;
  border-radius: 999px;
  background-color: #EFEFEF;
  color: #D93025;
  font-size: 12px;
}

.bp-legend-row {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 24px;
  margin-bottom: 8px;
}

.bp-legend-item {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: #4E5969;
}

.legend-line {
  width: 14px;
  height: 3px;
  border-radius: 2px;
}

.analysis-lead {
  font-size: 15px;
  line-height: 1.5;
  color: var(--text-1);
  margin-bottom: 14px;
}

.analysis-h-scroll {
  width: 100%;
  white-space: nowrap;
}

.analysis-h-row {
  display: inline-flex;
  gap: 12px;
  padding-bottom: 4px;
}

.insight-card {
  width: 224px;
  border-radius: 12px;
  padding: 18px 16px 16px;
  display: inline-flex;
  flex-direction: column;
  justify-content: space-between;
  min-height: 204px;
  white-space: normal;
  vertical-align: top;

  &.blue {
    background-color: #EEF3FA;
  }

  &.green {
    background-color: #EDF9EF;
  }
}

.insight-title {
  font-size: 18px;
  font-weight: 500;
  color: var(--text-1);
  margin-bottom: 10px;
}

.insight-desc {
  font-size: 13.5px;
  line-height: 1.55;
  color: #4E5969;
  margin-bottom: 16px;
}

.insight-icon-bottom {
  display: flex;
  justify-content: center;
}

.insight-circle {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;

  &.blue {
    background-color: #4A80FF;
  }

  &.green {
    background-color: #28C76F;
  }
}

.insight-icon-img {
  width: 20px;
  height: 20px;
}

.detail-actions {
  margin-top: 14px;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}

.action-btn {
  height: 42px;
  border-radius: 999px;
  font-size: 14px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;

  &.is-secondary {
    background-color: #FFFFFF;
    color: var(--primary);
    border: 1px solid var(--primary);
  }

  &.is-primary {
    background-color: var(--primary);
    color: #FFFFFF;
  }
}
</style>
