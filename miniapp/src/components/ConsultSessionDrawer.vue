<script setup lang="ts">
import { ref, watch } from 'vue'
import { deleteConsultSession, getConsultSessions } from '@/api/consult'
import PageState from '@/components/PageState.vue'
import type { ConsultSessionVO } from '@/types/consult'
import { getSessionTypeLabel } from '@/types/consult'
import { ICON_NEW_CHAT, ICON_TRASH_GRAY } from '@/utils/icons'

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

watch(
  () => props.visible,
  (val) => {
    if (val && activeTab.value === 'history') {
      void fetchSessions()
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

function handleSwitchTab(tab: 'history' | 'realtime'): void {
  activeTab.value = tab
  if (tab === 'history') {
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

function handlePlaceholderFeature(): void {
  uni.showToast({ title: '该服务入口将在 Phase 2 接入后开放', icon: 'none' })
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

          <view class="history-heading">所有对话</view>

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

      <!-- 实时数据占位面板（Phase 2.1 正式接入） -->
      <view v-else class="realtime-placeholder">
        <view class="realtime-tip-card">
          <view class="realtime-tip-title">实时健康数据 & 今日用药</view>
          <view class="realtime-tip-desc">
            监测设备实时指标、血压趋势图及每日用药提醒将在 Phase 2.1 与 2.2 接入后在此同步展示。
          </view>
          <button class="btn-reset realtime-action-btn" @click="handlePlaceholderFeature">
            了解后续能力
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

.history-inner {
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

.history-heading {
  font-size: 14px;
  font-weight: 500;
  color: #4E5969;
  margin-bottom: 10px;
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

.realtime-placeholder {
  padding: 20px 14px;
}

.realtime-tip-card {
  background-color: #FFFFFF;
  border-radius: 12px;
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.realtime-tip-title {
  font-size: 15px;
  font-weight: 500;
  color: var(--text-1);
}

.realtime-tip-desc {
  font-size: 13px;
  line-height: 1.55;
  color: #4E5969;
}

.realtime-action-btn {
  align-self: flex-start;
  padding: 6px 14px;
  border-radius: 999px;
  background-color: #E8F1FF;
  color: #165DFF;
  font-size: 13px;
}
</style>
