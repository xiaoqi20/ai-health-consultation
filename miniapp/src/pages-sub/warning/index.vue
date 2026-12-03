<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { getHealthWarnings, markAllWarningsRead } from '@/api/health'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import { useAppStore } from '@/store/app'
import type { HealthWarningVO } from '@/types/health'
import { ICON_ARROW_RIGHT_BLUE } from '@/utils/icons'
import { getNavBarMetrics } from '@/utils/navBar'

definePage({
  style: {
    navigationBarTitleText: '健康预警',
  },
})

const hasCapsule = getNavBarMetrics().hasCapsule

interface WarningGroup {
  label: string
  items: HealthWarningVO[]
}

const appStore = useAppStore()
const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const warnings = ref<HealthWarningVO[]>([])
const markingAll = ref<boolean>(false)

const unreadCount = computed(() => warnings.value.filter((item) => item.readStatus === 'UNREAD').length)

const groupedWarnings = computed<WarningGroup[]>(() => {
  const groupMap = new Map<string, HealthWarningVO[]>()
  for (const item of warnings.value) {
    const label = item.dateGroup || '最近'
    const bucket = groupMap.get(label) ?? []
    bucket.push(item)
    groupMap.set(label, bucket)
  }
  return Array.from(groupMap.entries()).map(([label, items]) => ({ label, items }))
})

async function fetchWarnings(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    const page = await getHealthWarnings(1, 50)
    warnings.value = page.list
    appStore.setHasUnreadWarning(page.list.some((item) => item.readStatus === 'UNREAD'))
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void fetchWarnings()
})

async function handleMarkAllRead(): Promise<void> {
  if (markingAll.value || unreadCount.value === 0) return
  markingAll.value = true
  try {
    await markAllWarningsRead()
    warnings.value = warnings.value.map((item) => ({ ...item, readStatus: 'READ' }))
    appStore.setWarningRead()
    uni.showToast({ title: '已全部标为已读', icon: 'success' })
  } catch {
    // 统一拦截器已提示
  } finally {
    markingAll.value = false
  }
}

function goDetail(id: number): void {
  uni.navigateTo({ url: `/pages-sub/warning/detail?id=${id}` })
}

function goRealtime(): void {
  uni.navigateTo({ url: '/pages-sub/warning/realtime' })
}

function getRiskClass(level: HealthWarningVO['riskLevel']): string {
  if (level === 'HIGH') return 'is-high'
  if (level === 'MEDIUM') return 'is-medium'
  return 'is-low'
}
</script>

<template>
  <view class="page-shell warning-page">
    <AppNavBar title="健康预警" :show-back="true">
      <template #right>
        <button
          v-if="!hasCapsule && unreadCount > 0"
          class="btn-reset nav-read-btn"
          :disabled="markingAll"
          @click="handleMarkAllRead"
        >
          全部已读
        </button>
      </template>
    </AppNavBar>

    <scroll-view scroll-y class="warning-scroll">
      <view class="warning-inner">
        <PageState v-if="loading" status="loading" message="正在获取健康预警信息..." />
        <PageState
          v-else-if="loadError"
          status="error"
          message="加载健康预警失败，请稍后重试"
          @retry="fetchWarnings"
        />
        <view v-else-if="warnings.length === 0" class="warning-empty-wrap">
          <PageState
            status="empty"
            message="当前暂无健康预警记录，系统仅依据您的真实测量数据与已审核规则生成提醒"
          />
          <button class="btn-reset empty-realtime-btn" @click="goRealtime">
            去查看或记录实时健康数据
          </button>
        </view>

        <template v-else>
          <view v-if="hasCapsule && unreadCount > 0" class="warning-unread-bar">
            <text class="warning-unread-text">当前有 {{ unreadCount }} 条未读预警</text>
            <button
              class="btn-reset nav-read-btn"
              :disabled="markingAll"
              @click="handleMarkAllRead"
            >
              全部已读
            </button>
          </view>

          <view v-for="group in groupedWarnings" :key="group.label" class="warning-group">
            <view class="warning-date-title">{{ group.label }}</view>

            <view
              v-for="item in group.items"
              :key="item.id"
              class="warning-card"
              @click="goDetail(item.id)"
            >
              <view class="warning-card-head">
                <view class="warning-title-row">
                  <view v-if="item.readStatus === 'UNREAD'" class="unread-dot" />
                  <text class="warning-card-title">{{ item.title }}</text>
                </view>
                <text class="warning-risk-level" :class="getRiskClass(item.riskLevel)">
                  {{ item.riskLevelLabel }}
                </text>
              </view>

              <view class="warning-meta-row">
                <text class="warning-metric-chip">{{ item.metricLabel }} {{ item.triggerValue }}</text>
                <text class="warning-time-text">{{ item.triggeredAt.slice(0, 16) }}</text>
              </view>

              <view class="warning-card-desc">{{ item.detailText }}</view>
              <view class="warning-card-divider" />

              <view class="warning-report-link">
                <text>查看数据报告</text>
                <image class="report-arrow-img" :src="ICON_ARROW_RIGHT_BLUE" mode="aspectFit" />
              </view>
            </view>
          </view>
        </template>
      </view>
    </scroll-view>
  </view>
</template>

<style lang="scss" scoped>
.warning-page {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: var(--bg-page);
}

.nav-read-btn {
  font-size: 13px;
  color: var(--primary);
  padding: 4px 6px;
  white-space: nowrap;
  flex-shrink: 0;
}

.warning-scroll {
  flex: 1;
  min-height: 0;
}

.warning-inner {
  padding: 16px;
}

.warning-unread-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  margin-bottom: 14px;
  border-radius: 10px;
  background-color: #FFFFFF;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.025);
}

.warning-unread-text {
  font-size: 13px;
  color: var(--text-2);
}

.warning-empty-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.empty-realtime-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1.2;
  padding: 10px 20px;
  border-radius: 999px;
  background-color: var(--primary);
  color: #FFFFFF;
  font-size: 14px;
  font-weight: 500;
}

.warning-group {
  margin-bottom: 10px;
}

.warning-date-title {
  font-size: 16px;
  font-weight: 500;
  color: var(--text-1);
  margin-bottom: 12px;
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

.warning-title-row {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  flex: 1;
}

.unread-dot {
  flex: none;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background-color: #F53F3F;
}

.warning-card-title {
  font-size: 16px;
  font-weight: 500;
  color: var(--text-1);
}

.warning-risk-level {
  flex: none;
  font-size: 14px;
  font-weight: 500;

  &.is-high {
    color: #D93025;
  }

  &.is-medium {
    color: #D93025;
  }

  &.is-low {
    color: #FF7D00;
  }
}

.warning-meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}

.warning-metric-chip {
  font-size: 12px;
  color: var(--primary);
  background-color: var(--primary-lighter);
  padding: 2px 8px;
  border-radius: 6px;
}

.warning-time-text {
  font-size: 12px;
  color: var(--text-3);
}

.warning-card-desc {
  font-size: 14px;
  line-height: 1.55;
  color: var(--text-3);
}

.warning-card-divider {
  height: 1px;
  background-color: #F2F3F5;
  margin: 14px 0 12px;
}

.warning-report-link {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 15px;
  color: #165DFF;
}

.report-arrow-img {
  width: 16px;
  height: 16px;
}
</style>
