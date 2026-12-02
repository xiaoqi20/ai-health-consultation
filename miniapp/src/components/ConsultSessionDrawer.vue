<script setup lang="ts">
import { ref, watch } from 'vue'
import { deleteConsultSession, getConsultSessions } from '@/api/consult'
import { getRealtimeHealth } from '@/api/health'
import { getMedicationList } from '@/api/medication'
import PageState from '@/components/PageState.vue'
import type { ConsultSessionVO } from '@/types/consult'
import { getSessionTypeLabel } from '@/types/consult'
import type { RealtimeHealthVO } from '@/types/health'
import type { TodayMedicationVO } from '@/types/medication'
import {
  ICON_ARROW_RIGHT_BLUE,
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

const activeTab = ref<'history' | 'realtime'>('history')
const loading = ref<boolean>(false)
const loadError = ref<boolean>(false)
const sessions = ref<ConsultSessionVO[]>([])

const realtimeLoading = ref<boolean>(false)
const realtimeError = ref<boolean>(false)
const realtimeData = ref<RealtimeHealthVO | null>(null)
const todayMedications = ref<TodayMedicationVO[]>([])

watch(
  () => props.visible,
  (val) => {
    if (!val) return
    if (activeTab.value === 'history') {
      void fetchSessions()
    } else {
      void fetchRealtime()
    }
  },
)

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

function handleSwitchTab(tab: 'history' | 'realtime'): void {
  activeTab.value = tab
  if (tab === 'history') {
    void fetchSessions()
  } else {
    void fetchRealtime()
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
  <view v-if="visible" class="drawer-overlay" @click="emit('close')">
    <view class="side-drawer" @click.stop>
      <view class="drawer-status-bar" />

      <!-- 顶部 Tab 切换（对应原型 17/18） -->
      <view class="drawer-tabs">
        <button
          class="btn-reset drawer-tab"
          :class="{ active: activeTab === 'history' }"
          @click="handleSwitchTab('history')"
        >
          历史记录
        </button>
        <button
          class="btn-reset drawer-tab"
          :class="{ active: activeTab === 'realtime' }"
          @click="handleSwitchTab('realtime')"
        >
          实时数据
        </button>
      </view>

      <!-- 历史记录面板 -->
      <scroll-view v-if="activeTab === 'history'" scroll-y class="drawer-scroll">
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

      <!-- 实时数据面板（接入真实 /api/app/health/realtime） -->
      <scroll-view v-else scroll-y class="drawer-scroll">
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
            <view class="drawer-metrics-grid">
              <view
                v-for="metric in realtimeData.metrics"
                :key="metric.metricType"
                class="drawer-metric-card"
              >
                <view class="drawer-metric-label">{{ metric.metricLabel }}</view>
                <view class="drawer-metric-val">{{ metric.displayValue }}</view>
                <view class="drawer-metric-unit">{{ metric.unit }}</view>
                <view class="drawer-metric-meta">
                  {{ metric.hasData ? `${metric.sourceLabel} · ${metric.trendLabel}` : '暂无实测数据' }}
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
}

.side-drawer {
  width: 78%;
  max-width: 310px;
  height: 100%;
  background-color: #F7F8FA;
  display: flex;
  flex-direction: column;
  box-shadow: 4px 0 24px rgba(0, 0, 0, 0.14);
}

.drawer-status-bar {
  flex: none;
  height: var(--status-bar-height, 20px);
  background-color: #FFFFFF;
}

.drawer-tabs {
  flex: none;
  background-color: #FFFFFF;
  height: 46px;
  padding: 0 20px;
  display: flex;
  align-items: center;
  justify-content: space-around;
  border-bottom: 1px solid #F2F3F5;
}

.drawer-tab {
  position: relative;
  height: 46px;
  font-size: 16px;
  color: var(--text-1);
  padding: 0 8px;
  display: inline-flex;
  align-items: center;
}

.drawer-tab.active {
  color: #165DFF;
  font-weight: 500;
}

.drawer-tab.active::after {
  content: '';
  position: absolute;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  width: 24px;
  height: 2.5px;
  border-radius: 2px;
  background-color: #165DFF;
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
  background-color: #E8F1FF;
  color: #165DFF;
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
  color: #4E5969;
}

.manage-history-btn {
  font-size: 12.5px;
  color: #165DFF;
}

.session-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.session-card {
  background-color: #FFFFFF;
  border-radius: 10px;
  padding: 12px;
  border: 1px solid transparent;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.02);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.session-card.active {
  border-color: #165DFF;
  background-color: #F2F7FF;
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
  background-color: #E8F1FF;
  color: #165DFF;
}

.session-time {
  font-size: 11px;
  color: #86909C;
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
  color: #86909C;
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
  font-weight: 500;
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
  color: #86909C;
  margin-bottom: 12px;
}

.drawer-metrics-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
  margin-bottom: 14px;
}

.drawer-metric-card {
  background-color: #FFFFFF;
  border-radius: 10px;
  padding: 12px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.02);
}

.drawer-metric-label {
  font-size: 13px;
  color: #4E5969;
  margin-bottom: 6px;
}

.drawer-metric-val {
  font-size: 20px;
  font-weight: 600;
  color: var(--text-1);
  line-height: 1.2;
}

.drawer-metric-unit {
  font-size: 11px;
  color: #86909C;
  margin-bottom: 6px;
}

.drawer-metric-meta {
  font-size: 11px;
  color: #4E5969;
}

.drawer-med-card {
  background-color: #FFFFFF;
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
  color: #1D2129;
}

.drawer-med-manage {
  font-size: 12px;
  color: #165DFF;
}

.drawer-med-empty {
  font-size: 12px;
  color: #86909C;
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
  color: #1D2129;
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.drawer-med-time {
  color: #165DFF;
  font-weight: 500;
  flex: none;
}

.drawer-entry-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.drawer-entry-card {
  background-color: #FFFFFF;
  border-radius: 10px;
  padding: 12px 14px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.drawer-entry-text {
  font-size: 13.5px;
  color: #165DFF;
  font-weight: 500;
}

.drawer-entry-arrow {
  width: 15px;
  height: 15px;
}
</style>
