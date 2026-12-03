<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { createHealthMetricRecord, getHealthTrend, getRealtimeHealth } from '@/api/health'
import AppNavBar from '@/components/AppNavBar.vue'
import BpTrendChart from '@/components/BpTrendChart.vue'
import DisclaimerBar from '@/components/DisclaimerBar.vue'
import PageState from '@/components/PageState.vue'
import { useAppStore } from '@/store/app'
import type {
  HealthMetricType,
  HealthTrendVO,
  RealtimeHealthVO,
  RealtimeMetricVO,
} from '@/types/health'
import { HEALTH_METRIC_OPTIONS } from '@/types/health'
import { ICON_HEART_PULSE, ICON_PLUS_PRIMARY, ICON_REFRESH_GRAY, ICON_TREND_GREEN } from '@/utils/icons'
import { getNavBarMetrics } from '@/utils/navBar'

definePage({
  style: {
    navigationBarTitleText: '实时健康数据',
  },
})

const hasCapsule = getNavBarMetrics().hasCapsule

const appStore = useAppStore()
const loading = ref<boolean>(true)
const refreshing = ref<boolean>(false)
const loadError = ref<boolean>(false)
const realtimeData = ref<RealtimeHealthVO | null>(null)

const selectedTrendType = ref<HealthMetricType>('BLOOD_PRESSURE')
const trendDays = ref<7 | 30>(7)
const trendLoading = ref<boolean>(false)
const trendData = ref<HealthTrendVO | null>(null)

const showRecordModal = ref<boolean>(false)
const formType = ref<HealthMetricType>('BLOOD_PRESSURE')
const formPrimary = ref<string>('')
const formSecondary = ref<string>('')
const submitting = ref<boolean>(false)

const activeFormOption = computed(
  () => HEALTH_METRIC_OPTIONS.find((item) => item.type === formType.value) ?? HEALTH_METRIC_OPTIONS[0],
)

async function fetchAllData(isManualRefresh = false): Promise<void> {
  if (isManualRefresh) {
    refreshing.value = true
  } else {
    loading.value = true
  }
  loadError.value = false
  try {
    const [realtime, trend] = await Promise.all([
      getRealtimeHealth(),
      getHealthTrend(selectedTrendType.value, trendDays.value),
    ])
    realtimeData.value = realtime
    trendData.value = trend
    appStore.setHasUnreadWarning(realtime.unreadWarningCount > 0)
    if (isManualRefresh) {
      uni.showToast({ title: '已同步最新指标', icon: 'success' })
    }
  } catch {
    if (!isManualRefresh) {
      loadError.value = true
    } else {
      uni.showToast({ title: '刷新同步失败，请稍后重试', icon: 'none' })
    }
  } finally {
    loading.value = false
    refreshing.value = false
  }
}

onShow(() => {
  void fetchAllData(false)
})

async function fetchTrendOnly(): Promise<void> {
  trendLoading.value = true
  try {
    trendData.value = await getHealthTrend(selectedTrendType.value, trendDays.value)
  } catch {
    // 统一拦截器已提示
  } finally {
    trendLoading.value = false
  }
}

function handleSelectTrendType(type: HealthMetricType): void {
  if (selectedTrendType.value === type) return
  selectedTrendType.value = type
  void fetchTrendOnly()
}

function handleSwitchDays(days: 7 | 30): void {
  if (trendDays.value === days) return
  trendDays.value = days
  void fetchTrendOnly()
}

function openRecordModal(defaultType?: HealthMetricType): void {
  formType.value = defaultType ?? selectedTrendType.value
  formPrimary.value = ''
  formSecondary.value = ''
  showRecordModal.value = true
}

function closeRecordModal(): void {
  if (submitting.value) return
  showRecordModal.value = false
}

async function handleSubmitRecord(): Promise<void> {
  const pNum = Number(formPrimary.value)
  if (!formPrimary.value.trim() || Number.isNaN(pNum) || pNum <= 0) {
    uni.showToast({ title: `请输入有效的${activeFormOption.value.primaryLabel}`, icon: 'none' })
    return
  }

  let sNum: number | null = null
  if (activeFormOption.value.dualValue) {
    sNum = Number(formSecondary.value)
    if (!formSecondary.value.trim() || Number.isNaN(sNum) || sNum <= 0) {
      uni.showToast({ title: '请输入有效的舒张压数值', icon: 'none' })
      return
    }
    if (pNum <= sNum) {
      uni.showToast({ title: '收缩压必须大于舒张压', icon: 'none' })
      return
    }
  }

  submitting.value = true
  try {
    const result = await createHealthMetricRecord({
      metricType: formType.value,
      valuePrimary: pNum,
      ...(sNum !== null ? { valueSecondary: sNum } : {}),
    })
    showRecordModal.value = false
    selectedTrendType.value = formType.value
    await fetchAllData(false)

    if (result.triggeredWarning) {
      appStore.setHasUnreadWarning(true)
      uni.showModal({
        title: result.triggeredWarning.title,
        content: `${result.triggeredWarning.detailText}\n触发数值：${result.triggeredWarning.triggerValue}`,
        confirmText: '查看预警报告',
        cancelText: '知道了',
        success: (res) => {
          if (res.confirm && result.triggeredWarning) {
            uni.navigateTo({ url: `/pages-sub/warning/detail?id=${result.triggeredWarning.id}` })
          }
        },
      })
    } else {
      uni.showToast({ title: '测量数据已保存', icon: 'success' })
    }
  } catch {
    // 统一拦截器已提示
  } finally {
    submitting.value = false
  }
}

function getMetricCardClass(metric: RealtimeMetricVO): string {
  if (metric.metricType === 'HEART_RATE') return 'is-hr'
  if (metric.metricType === 'BLOOD_PRESSURE') return 'is-bp'
  if (metric.metricType === 'BLOOD_GLUCOSE') return 'is-bg'
  return 'is-spo2'
}

function goWarnings(): void {
  uni.navigateTo({ url: '/pages-sub/warning/index' })
}
</script>

<template>
  <view class="page-shell realtime-page">
    <AppNavBar title="实时健康数据" :show-back="true">
      <template #left-extra>
        <button
          v-if="hasCapsule"
          class="btn-reset nav-add-btn"
          aria-label="记录测量数据"
          @click="openRecordModal()"
        >
          <image class="nav-add-img" :src="ICON_PLUS_PRIMARY" mode="aspectFit" />
        </button>
      </template>
      <template #right>
        <button
          v-if="!hasCapsule"
          class="btn-reset nav-add-btn"
          aria-label="记录测量数据"
          @click="openRecordModal()"
        >
          <image class="nav-add-img" :src="ICON_PLUS_PRIMARY" mode="aspectFit" />
        </button>
      </template>
    </AppNavBar>

    <scroll-view scroll-y class="realtime-scroll">
      <view class="realtime-inner">
        <PageState v-if="loading" status="loading" message="正在读取个人测量记录..." />
        <PageState
          v-else-if="loadError || !realtimeData"
          status="error"
          message="同步实时健康数据失败，请重试"
          @retry="fetchAllData(false)"
        />

        <template v-else>
          <!-- 顶部同步状态与刷新栏 -->
          <view class="sync-header-card">
            <view class="sync-meta">
              <view class="sync-title-row">
                <text class="sync-title">个人体征概览</text>
                <text
                  v-if="realtimeData.unreadWarningCount > 0"
                  class="warning-badge"
                  @click="goWarnings"
                >
                  {{ realtimeData.unreadWarningCount }} 条未读预警
                </text>
              </view>
              <text class="sync-time">
                {{ realtimeData.lastSyncAt ? `最近同步：${realtimeData.lastSyncAt}` : '暂无实测同步记录，点击右上角“+”可手动录入' }}
              </text>
            </view>
            <button
              class="btn-reset refresh-btn"
              :disabled="refreshing"
              aria-label="刷新健康数据"
              @click="fetchAllData(true)"
            >
              <image class="refresh-img" :class="{ spinning: refreshing }" :src="ICON_REFRESH_GRAY" mode="aspectFit" />
              <text>{{ refreshing ? '同步中' : '刷新' }}</text>
            </button>
          </view>

          <!-- 四项核心指标卡片 -->
          <view class="metrics-grid">
            <view
              v-for="item in realtimeData.metrics"
              :key="item.metricType"
              class="metric-card"
              :class="getMetricCardClass(item)"
              @click="openRecordModal(item.metricType)"
            >
              <view class="metric-top">
                <text class="metric-label">{{ item.metricLabel }}</text>
                <view v-if="item.metricType === 'HEART_RATE'" class="metric-heart-badge">
                  <image class="metric-heart-img" :src="ICON_HEART_PULSE" mode="aspectFit" />
                </view>
                <text v-else class="metric-source-tag">{{ item.hasData ? item.sourceLabel : '未测量' }}</text>
              </view>

              <view class="metric-val">{{ item.displayValue }}</view>
              <view class="metric-unit">{{ item.unit }}</view>

              <view v-if="item.hasData" class="metric-foot">
                <text class="metric-trend" :class="{ up: item.trendDirection === 'UP' }">{{ item.trendLabel }}</text>
                <text class="metric-time">{{ item.measuredAt.slice(5, 16) }}</text>
              </view>
              <view v-else class="metric-foot">
                <text class="metric-empty-tip">暂无实测数据 · 点击录入</text>
              </view>
            </view>
          </view>

          <!-- 趋势图表卡片 -->
          <view class="section-card">
            <view class="trend-head">
              <view class="trend-title">
                <image class="trend-icon" :src="ICON_TREND_GREEN" mode="aspectFit" />
                <text>变化趋势</text>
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

            <view class="metric-tabs">
              <button
                v-for="opt in HEALTH_METRIC_OPTIONS"
                :key="opt.type"
                class="btn-reset metric-tab"
                :class="{ active: selectedTrendType === opt.type }"
                @click="handleSelectTrendType(opt.type)"
              >
                {{ opt.label }}
              </button>
            </view>

            <view v-if="trendData?.series?.length" class="trend-legend-row">
              <view v-for="s in trendData.series" :key="s.name" class="legend-item">
                <view class="legend-dot" :style="{ backgroundColor: s.color }" />
                <text>{{ s.name }}</text>
              </view>
            </view>

            <PageState v-if="trendLoading" status="loading" message="正在更新趋势..." />
            <BpTrendChart v-else :trend="trendData" :height-px="196" />
          </view>

          <!-- 近期测量明细（可追溯来源与测量时间） -->
          <view class="section-card">
            <view class="section-head-row">
              <text class="section-title">最近测量流水</text>
              <button class="btn-reset record-link-btn" @click="openRecordModal()">+ 记一笔</button>
            </view>

            <PageState
              v-if="realtimeData.recentRecords.length === 0"
              status="empty"
              message="尚无测量记录，仅展示本人实测或设备同步的真实数据"
            />
            <view v-else class="record-list">
              <view v-for="rec in realtimeData.recentRecords" :key="rec.id" class="record-item">
                <view class="record-left">
                  <view class="record-name-row">
                    <text class="record-name">{{ rec.metricLabel }}</text>
                    <text class="record-source">{{ rec.sourceLabel }}</text>
                  </view>
                  <text class="record-time">测量时间：{{ rec.measuredAt }}</text>
                </view>
                <view class="record-val">{{ rec.displayValue }} {{ rec.unit }}</view>
              </view>
            </view>
          </view>

          <DisclaimerBar text="健康数据趋势与预警规则仅供日常健康参考，不构成医疗诊断。数值持续异常请及时线下就医。" />
        </template>
      </view>
    </scroll-view>

    <!-- 手动录入健康指标弹窗 -->
    <view v-if="showRecordModal" class="modal-overlay" @click="closeRecordModal">
      <view class="modal-sheet" @click.stop>
        <view class="modal-title">记录测量数据</view>

        <view class="modal-type-row">
          <button
            v-for="opt in HEALTH_METRIC_OPTIONS"
            :key="opt.type"
            class="btn-reset modal-type-pill"
            :class="{ active: formType === opt.type }"
            @click="formType = opt.type"
          >
            {{ opt.label }}
          </button>
        </view>

        <view class="form-group">
          <view class="form-label">{{ activeFormOption.primaryLabel }} · {{ activeFormOption.unit }}</view>
          <input
            v-model="formPrimary"
            class="form-input"
            type="digit"
            :placeholder="activeFormOption.primaryPlaceholder"
          />
        </view>

        <view v-if="activeFormOption.dualValue" class="form-group">
          <view class="form-label">{{ activeFormOption.secondaryLabel }} · {{ activeFormOption.unit }}</view>
          <input
            v-model="formSecondary"
            class="form-input"
            type="digit"
            :placeholder="activeFormOption.secondaryPlaceholder"
          />
        </view>

        <view class="modal-tip">提交后将按已审核规则实时评估风险，并记录为“手动录入”来源。</view>

        <view class="modal-actions">
          <button class="btn-reset modal-btn is-cancel" :disabled="submitting" @click="closeRecordModal">
            取消
          </button>
          <button class="btn-reset modal-btn is-confirm" :disabled="submitting" @click="handleSubmitRecord">
            {{ submitting ? '保存中...' : '保存记录' }}
          </button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.realtime-page {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: var(--bg-page);
}

.nav-add-btn {
  width: 34px;
  height: 34px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.nav-add-img {
  width: 22px;
  height: 22px;
}

.realtime-scroll {
  flex: 1;
  min-height: 0;
}

.realtime-inner {
  padding: 14px 16px 28px;
}

.sync-header-card {
  background-color: #FFFFFF;
  border-radius: 12px;
  padding: 14px 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.025);
}

.sync-meta {
  flex: 1;
  min-width: 0;
}

.sync-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
}

.sync-title {
  font-size: 16px;
  font-weight: 500;
  color: var(--text-1);
}

.warning-badge {
  font-size: 11px;
  color: #D93025;
  background-color: #FFECE8;
  padding: 2px 8px;
  border-radius: 999px;
}

.sync-time {
  font-size: 12px;
  color: var(--text-3);
}

.refresh-btn {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 6px 12px;
  border-radius: 999px;
  background-color: #F2F3F5;
  font-size: 12.5px;
  color: var(--text-2);
}

.refresh-img {
  width: 15px;
  height: 15px;

  &.spinning {
    opacity: 0.55;
  }
}

.metrics-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  margin-bottom: 14px;
}

.metric-card {
  border-radius: 12px;
  padding: 14px;
  display: flex;
  flex-direction: column;

  &.is-hr {
    background: linear-gradient(150deg, #FFF1F0 0%, #FFE6E4 100%);
  }

  &.is-bp {
    background: linear-gradient(150deg, #EEF4FF 0%, #E3EDFF 100%);
  }

  &.is-bg {
    background: linear-gradient(150deg, #EDFAF1 0%, #E1F7E8 100%);
  }

  &.is-spo2 {
    background: linear-gradient(150deg, #F2F3FF 0%, #E8ECFF 100%);
  }
}

.metric-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.metric-label {
  font-size: 14px;
  font-weight: 500;
  color: var(--text-1);
}

.metric-heart-badge {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background-color: #F53F3F;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.metric-heart-img {
  width: 15px;
  height: 15px;
}

.metric-source-tag {
  font-size: 11px;
  color: var(--text-3);
  background-color: rgba(255, 255, 255, 0.72);
  padding: 2px 6px;
  border-radius: 4px;
}

.metric-val {
  font-size: 24px;
  font-weight: 600;
  color: var(--text-1);
  line-height: 1.2;
}

.metric-unit {
  font-size: 12px;
  color: var(--text-2);
  margin-bottom: 8px;
}

.metric-foot {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.metric-trend {
  font-size: 12px;
  color: #00A83C;

  &.up {
    color: #D93025;
  }
}

.metric-time,
.metric-empty-tip {
  font-size: 11px;
  color: var(--text-3);
}

.section-card {
  background-color: #FFFFFF;
  border-radius: 12px;
  padding: 16px;
  margin-bottom: 14px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.025);
}

.trend-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.trend-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 500;
  color: var(--text-1);
}

.trend-icon {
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

.metric-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.metric-tab {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1.2;
  padding: 5px 12px;
  border-radius: 999px;
  font-size: 12.5px;
  background-color: #F2F3F5;
  color: var(--text-2);

  &.active {
    background-color: var(--primary-lighter);
    color: var(--primary);
    font-weight: 500;
  }
}

.trend-legend-row {
  display: flex;
  justify-content: center;
  gap: 20px;
  margin-bottom: 6px;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-2);
}

.legend-dot {
  width: 12px;
  height: 3px;
  border-radius: 2px;
}

.section-head-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.section-title {
  font-size: 15px;
  font-weight: 500;
  color: var(--text-1);
}

.record-link-btn {
  font-size: 13px;
  color: var(--primary);
}

.record-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.record-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  border-radius: 10px;
  background-color: #F7F8FA;
}

.record-left {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.record-name-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.record-name {
  font-size: 14px;
  font-weight: 500;
  color: var(--text-1);
}

.record-source {
  font-size: 11px;
  color: var(--primary);
  background-color: var(--primary-lighter);
  padding: 1px 6px;
  border-radius: 4px;
}

.record-time {
  font-size: 11.5px;
  color: var(--text-3);
}

.record-val {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-1);
}

.modal-overlay {
  position: fixed;
  inset: 0;
  background-color: rgba(0, 0, 0, 0.45);
  z-index: 60;
  display: flex;
  align-items: flex-end;
  justify-content: center;
}

.modal-sheet {
  width: 100%;
  background-color: #FFFFFF;
  border-radius: 18px 18px 0 0;
  padding: 20px 18px calc(20px + env(safe-area-inset-bottom));
}

.modal-title {
  font-size: 17px;
  font-weight: 600;
  color: var(--text-1);
  margin-bottom: 14px;
  text-align: center;
}

.modal-type-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
  margin-bottom: 16px;
}

.modal-type-pill {
  width: 100%;
  height: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
  border-radius: 8px;
  background-color: #F2F3F5;
  color: var(--text-2);
  font-size: 13px;

  &.active {
    background-color: var(--primary-lighter);
    color: var(--primary);
    font-weight: 500;
  }
}

.form-group {
  margin-bottom: 14px;
}

.form-label {
  font-size: 13px;
  color: var(--text-2);
  margin-bottom: 6px;
}

.form-input {
  height: 44px;
  border-radius: 10px;
  background-color: #F7F8FA;
  padding: 0 12px;
  font-size: 15px;
  color: var(--text-1);
}

.modal-tip {
  font-size: 12px;
  color: var(--text-3);
  margin-bottom: 16px;
}

.modal-actions {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}

.modal-btn {
  width: 100%;
  height: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
  border-radius: 999px;
  font-size: 15px;
  font-weight: 500;

  &.is-cancel {
    background-color: #F2F3F5;
    color: var(--text-2);
  }

  &.is-confirm {
    background-color: var(--primary);
    color: #FFFFFF;
  }
}
</style>
