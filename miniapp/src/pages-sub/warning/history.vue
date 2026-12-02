<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { deleteConsultSession, getConsultSessions } from '@/api/consult'
import AppNavBar from '@/components/AppNavBar.vue'
import DisclaimerBar from '@/components/DisclaimerBar.vue'
import PageState from '@/components/PageState.vue'
import { useAppStore } from '@/store/app'
import type { ConsultSessionType, ConsultSessionVO } from '@/types/consult'
import { getSessionTypeLabel } from '@/types/consult'
import { ICON_CLOCK_GRAY, ICON_TRASH_GRAY } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '历史记录',
  },
})

interface SessionGroup {
  label: string
  items: ConsultSessionVO[]
}

const appStore = useAppStore()
const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const sessions = ref<ConsultSessionVO[]>([])
const filterType = ref<'ALL' | ConsultSessionType>('ALL')

const TYPE_FILTERS: Array<{ label: string; value: 'ALL' | ConsultSessionType }> = [
  { label: '全部记录', value: 'ALL' },
  { label: '症状分析', value: 'SYMPTOM_ANALYSIS' },
  { label: '病历解读', value: 'RECORD_ANALYSIS' },
  { label: '常规问答', value: 'GENERAL_QA' },
]

const filteredSessions = computed(() => {
  if (filterType.value === 'ALL') return sessions.value
  return sessions.value.filter((item) => item.sessionType === filterType.value)
})

function resolveDateGroup(dateStr: string): string {
  const target = dateStr.slice(0, 10)
  const now = new Date()
  const todayStr = now.toISOString().slice(0, 10)
  if (target === todayStr) return '今天'

  const parsed = new Date(target)
  if (!Number.isNaN(parsed.getTime())) {
    const diffDays = (now.getTime() - parsed.getTime()) / (1000 * 60 * 60 * 24)
    if (diffDays <= 30) return '近30天'
  }
  return '更早'
}

const groupedSessions = computed<SessionGroup[]>(() => {
  const order = ['今天', '近30天', '更早']
  const map = new Map<string, ConsultSessionVO[]>()
  for (const item of filteredSessions.value) {
    const group = resolveDateGroup(item.lastActiveAt || '')
    const bucket = map.get(group) ?? []
    bucket.push(item)
    map.set(group, bucket)
  }
  return order
    .filter((label) => (map.get(label)?.length ?? 0) > 0)
    .map((label) => ({ label, items: map.get(label) ?? [] }))
})

async function fetchSessions(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    const page = await getConsultSessions(1, 50)
    sessions.value = page.list
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void fetchSessions()
})

function handleOpenSession(sessionId: number): void {
  appStore.setPendingConsultSessionId(sessionId)
  uni.switchTab({ url: '/pages/ai-chat/index' })
}

function handleDeleteSession(session: ConsultSessionVO): void {
  uni.showModal({
    title: '删除问诊记录',
    content: `确定要删除“${session.title}”吗？删除后仅您本人列表不再展示，不可恢复。`,
    confirmColor: '#F53F3F',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await deleteConsultSession(session.id)
        sessions.value = sessions.value.filter((item) => item.id !== session.id)
        uni.showToast({ title: '已删除记录', icon: 'success' })
      } catch {
        // 统一拦截器已提示
      }
    },
  })
}
</script>

<template>
  <view class="page-shell history-page">
    <AppNavBar title="历史记录" :show-back="true" />

    <view class="filter-bar">
      <button
        v-for="tab in TYPE_FILTERS"
        :key="tab.value"
        class="btn-reset filter-pill"
        :class="{ active: filterType === tab.value }"
        @click="filterType = tab.value"
      >
        {{ tab.label }}
      </button>
    </view>

    <scroll-view scroll-y class="history-scroll">
      <view class="history-inner">
        <PageState v-if="loading" status="loading" message="正在加载本人历史问诊记录..." />
        <PageState
          v-else-if="loadError"
          status="error"
          message="历史记录加载失败，请重试"
          @retry="fetchSessions"
        />
        <PageState
          v-else-if="filteredSessions.length === 0"
          status="empty"
          message="暂无符合条件的历史问答或症状分析记录"
        />

        <template v-else>
          <view v-for="group in groupedSessions" :key="group.label" class="history-group">
            <view class="history-group-label">{{ group.label }}</view>

            <view
              v-for="item in group.items"
              :key="item.id"
              class="history-card"
              @click="handleOpenSession(item.id)"
            >
              <view class="history-card-top">
                <view class="history-type-row">
                  <text class="history-badge">{{ getSessionTypeLabel(item.sessionType) }}</text>
                  <view class="history-time">
                    <image class="clock-img" :src="ICON_CLOCK_GRAY" mode="aspectFit" />
                    <text>{{ item.lastActiveAt.slice(0, 16) }}</text>
                  </view>
                </view>
                <button
                  class="btn-reset delete-btn"
                  aria-label="删除记录"
                  @click.stop="handleDeleteSession(item)"
                >
                  <image class="delete-img" :src="ICON_TRASH_GRAY" mode="aspectFit" />
                </button>
              </view>

              <view class="history-title">{{ item.title }}</view>
              <view class="history-preview">
                {{ item.lastMessagePreview || '点击进入问一问查看完整参考回复与引用来源' }}
              </view>
            </view>
          </view>

          <DisclaimerBar text="仅展示您本人账户下的历史问诊与症状分析记录，历史回复仅供健康参考，不替代面诊。" />
        </template>
      </view>
    </scroll-view>
  </view>
</template>

<style lang="scss" scoped>
.history-page {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: var(--bg-page);
}

.filter-bar {
  flex: none;
  background-color: #FFFFFF;
  padding: 10px 16px;
  display: flex;
  gap: 8px;
  border-bottom: 1px solid #F2F3F5;
  overflow-x: auto;
}

.filter-pill {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1.2;
  padding: 6px 14px;
  border-radius: 999px;
  font-size: 13px;
  background-color: #F2F3F5;
  color: var(--text-2);

  &.active {
    background-color: var(--primary-lighter);
    color: var(--primary);
    font-weight: 500;
  }
}

.history-scroll {
  flex: 1;
  min-height: 0;
}

.history-inner {
  padding: 14px 16px 28px;
}

.history-group {
  margin-bottom: 14px;
}

.history-group-label {
  font-size: 13px;
  color: var(--text-3);
  margin-bottom: 8px;
}

.history-card {
  background-color: #FFFFFF;
  border-radius: 12px;
  padding: 14px;
  margin-bottom: 10px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.025);
}

.history-card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.history-type-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.history-badge {
  padding: 2px 8px;
  border-radius: 6px;
  background-color: var(--primary-lighter);
  color: var(--primary);
  font-size: 11.5px;
  font-weight: 500;
}

.history-time {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--text-3);
}

.clock-img {
  width: 14px;
  height: 14px;
}

.delete-btn {
  width: 28px;
  height: 28px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.delete-img {
  width: 16px;
  height: 16px;
}

.history-title {
  font-size: 15px;
  font-weight: 500;
  color: var(--text-1);
  margin-bottom: 6px;
}

.history-preview {
  font-size: 13px;
  line-height: 1.5;
  color: var(--text-3);
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  overflow: hidden;
}
</style>
