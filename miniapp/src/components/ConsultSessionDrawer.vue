<script setup lang="ts">
/**
 * 问诊侧边抽屉组件：
 * 左侧首 Tab 展示实时健康数据（马卡龙柔和配色指标卡 + 专家咨询/在线医院入口 + 今日用药与预警入口），
 * 右侧 Tab 展示历史问诊对话记录
 */
import { onBeforeUnmount, ref, watch } from 'vue'
import { deleteConsultSession, getConsultSessions } from '@/api/consult'
import { getRealtimeHealth } from '@/api/health'
import { getMedicationList } from '@/api/medication'
import PageState from '@/components/PageState.vue'
import type { ConsultSessionVO } from '@/types/consult'
import { getSessionTypeLabel } from '@/types/consult'
import type { HealthMetricType, RealtimeHealthVO, RealtimeMetricVO } from '@/types/health'
import type { TodayMedicationVO } from '@/types/medication'
import {
  ICON_ARROW_RIGHT_BLUE,
  ICON_EXPERT_WHITE,
  ICON_HOSPITAL_WHITE,
  ICON_NEW_CHAT,
  ICON_PILL_BLUE,
  ICON_REFRESH_GRAY,
  ICON_TRASH_GRAY,
} from '@/utils/icons'

interface Props {
  visible: boolean
  activeSessionId: number | null
}

const props = defineProps<Props>()

const emit = defineEmits<{
  (e: 'close'): void
  (e: 'selectSession', sessionId: number): void
  (e: 'newChat'): void
  (e: 'deletedSession', sessionId: number): void
}>()

const activeTab = ref<'realtime' | 'history'>('realtime')
const loading = ref<boolean>(false)
const loadError = ref<boolean>(false)
const sessions = ref<ConsultSessionVO[]>([])

const realtimeLoading = ref<boolean>(false)
const realtimeError = ref<boolean>(false)
const realtimeData = ref<RealtimeHealthVO | null>(null)
const todayMedications = ref<TodayMedicationVO[]>([])

/** 抽屉两段式动画状态：drawerMounted 控制节点挂载，drawerAnimated 控制滑入/滑出过渡 */
const drawerMounted = ref<boolean>(false)
const drawerAnimated = ref<boolean>(false)
let enterTimer: ReturnType<typeof setTimeout> | null = null
let leaveTimer: ReturnType<typeof setTimeout> | null = null

function clearAnimTimers(): void {
  if (enterTimer !== null) {
    clearTimeout(enterTimer)
    enterTimer = null
  }
  if (leaveTimer !== null) {
    clearTimeout(leaveTimer)
    leaveTimer = null
  }
}

watch(
  () => props.visible,
  (val) => {
    clearAnimTimers()
    if (val) {
      drawerMounted.value = true
      enterTimer = setTimeout(() => {
        drawerAnimated.value = true
        enterTimer = null
      }, 24)
      if (activeTab.value === 'realtime') {
        void fetchRealtime()
      } else {
        void fetchSessions()
      }
      return
    }
    if (!drawerMounted.value) {
      return
    }
    drawerAnimated.value = false
    leaveTimer = setTimeout(() => {
      drawerMounted.value = false
      leaveTimer = null
    }, 280)
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  clearAnimTimers()
})

/**
 * 映射四项健康指标对应的清淡马卡龙纯色样式类
 */
function getMetricThemeClass(metricType: HealthMetricType): string {
  if (metricType === 'BLOOD_PRESSURE') return 'is-macaron-blue'
  if (metricType === 'HEART_RATE') return 'is-macaron-pink'
  if (metricType === 'BLOOD_GLUCOSE') return 'is-macaron-amber'
  return 'is-macaron-mint'
}

/**
 * 映射指标趋势变化的柔和低焦虑语义样式类
 */
function getTrendBadgeClass(direction: RealtimeMetricVO['trendDirection']): string {
  if (direction === 'UP') return 'is-up'
  if (direction === 'DOWN') return 'is-down'
  if (direction === 'STABLE') return 'is-stable'
  return 'is-none'
}

/**
 * 拆分趋势文案为弱化前缀与高可读增减量（如将“↑ 较上次 +2”拆为“较上次”与“↑ +2”）
 */
function splitTrendLabel(trendLabel: string): { prefix: string; value: string } {
  const trimmed = trendLabel.trim()
  const arrowFirst = trimmed.match(/^([↑↓→])\s*较上次\s*(.+)$/)
  if (arrowFirst) {
    return { prefix: '较上次', value: `${arrowFirst[1]} ${arrowFirst[2].trim()}` }
  }
  const prefixFirst = trimmed.match(/^较上次\s*([↑↓→].+)$/)
  if (prefixFirst) {
    return { prefix: '较上次', value: prefixFirst[1].trim() }
  }
  return { prefix: '', value: trimmed }
}

async function fetchSessions(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    const page = await getConsultSessions(1, 30)
    sessions.value = page.list
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

async function fetchRealtime(): Promise<void> {
  realtimeLoading.value = true
  realtimeError.value = false
  try {
    const [healthRes, medRes] = await Promise.all([
      getRealtimeHealth(),
      getMedicationList('ACTIVE').catch(() => null),
    ])
    realtimeData.value = healthRes
    todayMedications.value = medRes ? medRes.todayPlans : []
  } catch {
    realtimeError.value = true
  } finally {
    realtimeLoading.value = false
  }
}

function handleSwitchTab(tab: 'realtime' | 'history'): void {
  activeTab.value = tab
  if (tab === 'realtime') {
    void fetchRealtime()
  } else {
    void fetchSessions()
  }
}

function handleNewChat(): void {
  emit('newChat')
  emit('close')
}

function handleSelect(sessionId: number): void {
  emit('selectSession', sessionId)
  emit('close')
}

function handleDelete(session: ConsultSessionVO): void {
  uni.showModal({
    title: '删除问诊记录',
    content: `确定要删除“${session.title}”吗？删除后将无法在该列表恢复查看。`,
    confirmColor: '#F53F3F',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await deleteConsultSession(session.id)
        sessions.value = sessions.value.filter((item) => item.id !== session.id)
        emit('deletedSession', session.id)
        uni.showToast({ title: '已删除对话', icon: 'success' })
      } catch {
        // 错误已由统一拦截提示
      }
    },
  })
}

function goSubPage(url: string): void {
  emit('close')
  uni.navigateTo({ url })
}
</script>

<template>
  <view
    v-if="drawerMounted"
    class="drawer-overlay"
    :class="{ 'is-open': drawerAnimated }"
    @click="emit('close')"
  >
    <view class="side-drawer" @click.stop>
      <view class="drawer-status-bar" />

      <!-- 顶部 Tab 切换（左：实时数据 / 右：历史记录） -->
      <view class="drawer-tabs">
        <view
          class="drawer-tab"
          :class="{ active: activeTab === 'realtime' }"
          @click="handleSwitchTab('realtime')"
        >
          <text class="drawer-tab-text">实时数据</text>
          <view v-if="activeTab === 'realtime'" class="drawer-tab-bar" />
        </view>
        <view
          class="drawer-tab"
          :class="{ active: activeTab === 'history' }"
          @click="handleSwitchTab('history')"
        >
          <text class="drawer-tab-text">历史记录</text>
          <view v-if="activeTab === 'history'" class="drawer-tab-bar" />
        </view>
      </view>

      <!-- 实时数据面板（接入真实 /api/app/health/realtime） -->
      <scroll-view v-if="activeTab === 'realtime'" scroll-y class="drawer-scroll">
        <view class="realtime-inner">
          <view class="realtime-head-row">
            <text class="realtime-sec-title">健康数据</text>
            <button class="btn-reset refresh-icon-btn" aria-label="刷新" @click="fetchRealtime">
              <image class="refresh-icon-img" :src="ICON_REFRESH_GRAY" mode="aspectFit" />
            </button>
          </view>
          <view class="realtime-sync-time">
            {{ realtimeData?.lastSyncAt ? `最近同步：${realtimeData.lastSyncAt}` : '暂无实测同步数据' }}
          </view>

          <PageState v-if="realtimeLoading" status="loading" message="正在获取健康数据..." />
          <PageState
            v-else-if="realtimeError"
            status="error"
            message="读取健康数据失败"
            @retry="fetchRealtime"
          />

          <template v-else-if="realtimeData">
            <!-- 四宫格清淡马卡龙实时健康数据卡 -->
            <view class="drawer-metrics-grid">
              <view
                v-for="metric in realtimeData.metrics"
                :key="metric.metricType"
                class="drawer-metric-card"
                :class="getMetricThemeClass(metric.metricType)"
              >
                <view class="drawer-metric-head">
                  <view class="drawer-metric-label-row">
                    <view class="drawer-metric-dot" />
                    <text class="drawer-metric-label">{{ metric.metricLabel }}</text>
                  </view>
                  <text v-if="metric.hasData && metric.sourceLabel" class="drawer-metric-source">
                    {{ metric.sourceLabel }}
                  </text>
                </view>

                <view class="drawer-metric-value-row">
                  <text class="drawer-metric-val">{{ metric.displayValue }}</text>
                  <text class="drawer-metric-unit">{{ metric.unit }}</text>
                </view>

                <view class="drawer-metric-trend-row">
                  <template v-if="metric.hasData && metric.trendLabel">
                    <text
                      v-if="splitTrendLabel(metric.trendLabel).prefix"
                      class="drawer-trend-prefix"
                    >
                      {{ splitTrendLabel(metric.trendLabel).prefix }}
                    </text>
                    <text
                      class="drawer-trend-value"
                      :class="getTrendBadgeClass(metric.trendDirection)"
                    >
                      {{ splitTrendLabel(metric.trendLabel).value }}
                    </text>
                  </template>
                  <text v-else class="drawer-metric-empty">暂无实测数据</text>
                </view>
              </view>
            </view>

            <view class="drawer-med-card" @click="goSubPage('/pages-sub/medication/index')">
              <view class="drawer-med-head">
                <view class="drawer-med-title-row">
                  <image class="drawer-med-icon" :src="ICON_PILL_BLUE" mode="aspectFit" />
                  <text class="drawer-med-title">今日用药</text>
                </view>
                <text class="drawer-med-manage">管理</text>
              </view>
              <view v-if="todayMedications.length === 0" class="drawer-med-empty">
                今日暂无待服药物，点击添加或查看计划
              </view>
              <view v-else class="drawer-med-list">
                <view
                  v-for="med in todayMedications.slice(0, 3)"
                  :key="med.planId"
                  class="drawer-med-item"
                >
                  <text class="drawer-med-name">{{ med.drugName }} · {{ med.dosage }}</text>
                  <text class="drawer-med-time">{{ med.remindTimes.join('/') }}</text>
                </view>
              </view>
            </view>

            <view class="drawer-entry-list">
              <view class="drawer-entry-card" @click="goSubPage('/pages-sub/warning/realtime')">
                <text class="drawer-entry-text">查看趋势图表与记录测量值</text>
                <image class="drawer-entry-arrow" :src="ICON_ARROW_RIGHT_BLUE" mode="aspectFit" />
              </view>
              <view class="drawer-entry-card" @click="goSubPage('/pages-sub/warning/index')">
                <text class="drawer-entry-text">
                  健康预警记录{{ realtimeData.unreadWarningCount > 0 ? `（${realtimeData.unreadWarningCount} 条未读）` : '' }}
                </text>
                <image class="drawer-entry-arrow" :src="ICON_ARROW_RIGHT_BLUE" mode="aspectFit" />
              </view>
            </view>
          </template>
        </view>
      </scroll-view>

      <!-- 历史记录面板 -->
      <scroll-view v-else scroll-y class="drawer-scroll">
        <view class="history-inner">
          <button class="btn-reset new-chat-btn" @click="handleNewChat">
            <image class="new-chat-icon" :src="ICON_NEW_CHAT" mode="aspectFit" />
            <text>开启新对话</text>
          </button>

          <view class="history-head-row">
            <text class="history-heading">所有对话</text>
            <button
              class="btn-reset manage-history-btn"
              @click="goSubPage('/pages-sub/warning/history')"
            >
              管理全部
            </button>
          </view>

          <PageState v-if="loading" status="loading" message="正在加载历史对话..." />
          <PageState
            v-else-if="loadError"
            status="error"
            message="加载历史对话失败"
            @retry="fetchSessions"
          />
          <PageState
            v-else-if="sessions.length === 0"
            status="empty"
            message="暂无历史问诊对话，快去提问试试吧"
          />
          <view v-else class="session-list">
            <view
              v-for="item in sessions"
              :key="item.id"
              class="session-card"
              :class="{ active: item.id === activeSessionId }"
              @click="handleSelect(item.id)"
            >
              <view class="session-top">
                <text class="session-type-pill">{{ getSessionTypeLabel(item.sessionType) }}</text>
                <text class="session-time">{{ item.lastActiveAt.slice(0, 16) }}</text>
              </view>
              <view class="session-title">{{ item.title }}</view>
              <view class="session-bottom">
                <text class="session-preview">{{ item.lastMessagePreview || '点击查看对话详情' }}</text>
                <button
                  class="btn-reset session-del-btn"
                  aria-label="删除会话"
                  @click.stop="handleDelete(item)"
                >
                  <image class="session-del-img" :src="ICON_TRASH_GRAY" mode="aspectFit" />
                </button>
              </view>
            </view>
          </view>
        </view>
      </scroll-view>

      <!-- 实时数据面板固定底部服务入口（附近医院 / 专家咨询） -->
      <view v-if="activeTab === 'realtime'" class="drawer-bottom-services">
        <view class="service-entry-grid">
          <button
            class="btn-reset service-entry-card"
            @click="goSubPage('/pages-sub/hospitals/index')"
          >
            <view class="service-entry-icon">
              <image class="service-entry-img" :src="ICON_HOSPITAL_WHITE" mode="aspectFit" />
            </view>
            <text class="service-entry-label">附近医院</text>
          </button>
          <button
            class="btn-reset service-entry-card"
            @click="goSubPage('/pages-sub/experts/index')"
          >
            <view class="service-entry-icon">
              <image class="service-entry-img" :src="ICON_EXPERT_WHITE" mode="aspectFit" />
            </view>
            <text class="service-entry-label">专家咨询</text>
          </button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.drawer-overlay {
  position: fixed;
  inset: 0;
  background-color: rgba(0, 0, 0, 0.36);
  display: flex;
  z-index: 55;
  opacity: 0;
  pointer-events: none;
  transition: opacity 0.26s cubic-bezier(0.22, 1, 0.36, 1);

  &.is-open {
    opacity: 1;
    pointer-events: auto;

    .side-drawer {
      transform: translate3d(0, 0, 0);
    }
  }
}

.side-drawer {
  width: 78%;
  max-width: 310px;
  height: 100%;
  background-color: #f7f8fa;
  display: flex;
  flex-direction: column;
  box-shadow: 4px 0 24px rgba(0, 0, 0, 0.14);
  transform: translate3d(-100%, 0, 0);
  transition: transform 0.28s cubic-bezier(0.22, 1, 0.36, 1);
  will-change: transform;
}

.drawer-status-bar {
  flex: none;
  height: var(--status-bar-height, 20px);
  background-color: #ffffff;
}

.drawer-tabs {
  flex: none;
  background-color: #ffffff;
  height: 46px;
  padding: 0 20px;
  display: flex;
  align-items: center;
  justify-content: space-around;
  border-bottom: 1px solid #f2f3f5;
}

.drawer-tab {
  position: relative;
  height: 46px;
  padding: 0 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.drawer-tab-text {
  font-size: 16px;
  color: var(--text-1);
}

.drawer-tab.active .drawer-tab-text {
  color: #165dff;
  font-weight: 600;
}

.drawer-tab-bar {
  position: absolute;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  width: 26px;
  height: 2.5px;
  border-radius: 2px;
  background-color: #165dff;
}

.drawer-scroll {
  flex: 1;
  min-height: 0;
}

.history-inner,
.realtime-inner {
  padding: 16px 14px 28px;
}

.new-chat-btn {
  width: 100%;
  height: 42px;
  border-radius: 10px;
  background-color: #e8f1ff;
  color: #165dff;
  font-size: 14px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-bottom: 16px;
}

.new-chat-icon {
  width: 18px;
  height: 18px;
}

.history-head-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.history-heading {
  font-size: 14px;
  font-weight: 500;
  color: #4e5969;
}

.manage-history-btn {
  font-size: 12.5px;
  color: #165dff;
}

.session-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.session-card {
  background-color: #ffffff;
  border-radius: 10px;
  padding: 12px;
  border: 1px solid transparent;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.02);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.session-card.active {
  border-color: #165dff;
  background-color: #f2f7ff;
}

.session-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.session-type-pill {
  font-size: 11px;
  padding: 2px 6px;
  border-radius: 4px;
  background-color: #e8f1ff;
  color: #165dff;
}

.session-time {
  font-size: 11px;
  color: #86909c;
}

.session-title {
  font-size: 14px;
  font-weight: 500;
  color: var(--text-1);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.session-bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.session-preview {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  color: #86909c;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.session-del-btn {
  flex: none;
  padding: 4px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.session-del-img {
  width: 15px;
  height: 15px;
}

.realtime-head-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 4px;
}

.realtime-sec-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-1);
}

.refresh-icon-btn {
  padding: 4px;
  display: inline-flex;
  align-items: center;
}

.refresh-icon-img {
  width: 16px;
  height: 16px;
}

.realtime-sync-time {
  font-size: 12px;
  color: #86909c;
  margin-bottom: 12px;
}

/* 四宫格轻雾莫兰迪适老化低焦虑指标卡（严格等宽等高） */
.drawer-metrics-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  grid-auto-rows: 1fr;
  gap: 10px;
  margin-bottom: 12px;
}

.drawer-metric-card {
  min-width: 0;
  width: 100%;
  height: 100%;
  background-color: #ffffff;
  border: 1px solid #eaeef4;
  border-radius: 12px;
  padding: 13px 10px 11px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  overflow: hidden;

  &.is-macaron-blue {
    background-color: #f7faff;
    border-color: #e8effa;

    .drawer-metric-dot {
      background-color: #6b9bf2;
    }
  }

  &.is-macaron-pink {
    background-color: #fff9fa;
    border-color: #f5eaef;

    .drawer-metric-dot {
      background-color: #e0869b;
    }
  }

  &.is-macaron-amber {
    background-color: #fdfbf6;
    border-color: #f3ede0;

    .drawer-metric-dot {
      background-color: #d99b4e;
    }
  }

  &.is-macaron-mint {
    background-color: #f6fbf8;
    border-color: #e4f0e9;

    .drawer-metric-dot {
      background-color: #5cb58a;
    }
  }
}

.drawer-metric-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
  margin-bottom: 10px;
}

.drawer-metric-label-row {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.drawer-metric-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background-color: #94a3b8;
  flex-shrink: 0;
}

.drawer-metric-label {
  font-size: 13.5px;
  font-weight: 600;
  color: #334155;
  white-space: nowrap;
}

.drawer-metric-source {
  font-size: 10.5px;
  color: #94a3b8;
  white-space: nowrap;
  flex-shrink: 0;
}

.drawer-metric-value-row {
  display: flex;
  align-items: baseline;
  flex-wrap: nowrap;
  min-width: 0;
  gap: 3px;
  margin-bottom: 10px;
}

.drawer-metric-val {
  font-size: 20px;
  font-weight: 700;
  color: #1e293b;
  line-height: 1.15;
  letter-spacing: -0.4px;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.drawer-metric-unit {
  font-size: 11px;
  color: #8c98a9;
  white-space: nowrap;
  flex-shrink: 0;
}

.drawer-metric-trend-row {
  display: flex;
  align-items: baseline;
  gap: 5px;
  padding-top: 8px;
  border-top: 1px solid rgba(148, 163, 184, 0.14);
}

.drawer-trend-prefix {
  font-size: 12px;
  color: #8c98a9;
  white-space: nowrap;
}

.drawer-trend-value {
  font-size: 13.5px;
  font-weight: 600;
  line-height: 1.3;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;

  &.is-up {
    color: #c26a1b;
  }

  &.is-down {
    color: #2a8263;
  }

  &.is-stable,
  &.is-none {
    color: #64748b;
  }
}

.drawer-metric-empty {
  font-size: 12px;
  color: #94a3b8;
}

/* 抽屉底部固定医疗服务入口栏 */
.drawer-bottom-services {
  flex: none;
  background-color: #ffffff;
  border-top: 1px solid #f2f3f5;
  padding: 12px 14px calc(14px + env(safe-area-inset-bottom));
}

.service-entry-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.service-entry-card {
  background-color: #f7f8fa;
  border-radius: 10px;
  padding: 14px 10px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.03);

  &:active {
    opacity: 0.85;
  }
}

.service-entry-icon {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background-color: #165dff;
  display: flex;
  align-items: center;
  justify-content: center;
}

.service-entry-img {
  width: 18px;
  height: 18px;
}

.service-entry-label {
  font-size: 14px;
  color: var(--text-1);
}

.drawer-med-card {
  background-color: #ffffff;
  border-radius: 10px;
  padding: 12px 14px;
  margin-bottom: 10px;
}

.drawer-med-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.drawer-med-title-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.drawer-med-icon {
  width: 15px;
  height: 15px;
}

.drawer-med-title {
  font-size: 13.5px;
  font-weight: 600;
  color: #1d2129;
}

.drawer-med-manage {
  font-size: 12px;
  color: #165dff;
}

.drawer-med-empty {
  font-size: 12px;
  color: #86909c;
}

.drawer-med-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.drawer-med-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 12.5px;
}

.drawer-med-name {
  color: #1d2129;
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.drawer-med-time {
  color: #165dff;
  font-weight: 500;
  flex: none;
}

.drawer-entry-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.drawer-entry-card {
  background-color: #ffffff;
  border-radius: 10px;
  padding: 12px 14px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.drawer-entry-text {
  font-size: 13.5px;
  color: #165dff;
  font-weight: 500;
}

.drawer-entry-arrow {
  width: 15px;
  height: 15px;
}
</style>
