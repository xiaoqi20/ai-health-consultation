<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { deleteMedicationPlan, getMedicationList } from '@/api/medication'
import AppNavBar from '@/components/AppNavBar.vue'
import DisclaimerBar from '@/components/DisclaimerBar.vue'
import PageState from '@/components/PageState.vue'
import type { MedicationPlanVO } from '@/types/medication'
import {
  ICON_BELL_GRAY,
  ICON_EDIT_GRAY,
  ICON_MORE_VERTICAL,
  ICON_PLUS_WHITE,
} from '@/utils/icons'
import { getNavBarMetrics } from '@/utils/navBar'

definePage({
  style: {
    navigationBarTitleText: '我的用药',
  },
})

const navMetrics = getNavBarMetrics()
const popMenuStyle = computed(() =>
  navMetrics.hasCapsule
    ? {
        top: `${navMetrics.totalHeight + 2}px`,
        left: '44px',
      }
    : {
        top: `${navMetrics.totalHeight + 2}px`,
        right: '12px',
      },
)

const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const activeTab = ref<'ACTIVE' | 'EXPIRED'>('ACTIVE')
const isEditMode = ref<boolean>(false)
const menuVisible = ref<boolean>(false)

const activeCount = ref<number>(0)
const expiredCount = ref<number>(0)
const allPlans = ref<MedicationPlanVO[]>([])

const displayedPlans = computed<MedicationPlanVO[]>(() => {
  if (activeTab.value === 'ACTIVE') {
    return allPlans.value.filter((item) => item.status === 'ACTIVE')
  }
  return allPlans.value.filter((item) => item.status !== 'ACTIVE')
})

async function fetchPlans(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    const res = await getMedicationList('ALL')
    activeCount.value = res.activeCount
    expiredCount.value = res.expiredCount
    allPlans.value = res.list
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onShow(() => {
  menuVisible.value = false
  void fetchPlans()
})

function toggleMenu(): void {
  menuVisible.value = !menuVisible.value
}

function closeMenu(): void {
  menuVisible.value = false
}

function toggleEditMode(): void {
  menuVisible.value = false
  isEditMode.value = !isEditMode.value
}

function goReminderSetting(): void {
  menuVisible.value = false
  uni.navigateTo({ url: '/pages-sub/medication/reminder' })
}

function goCreate(): void {
  menuVisible.value = false
  uni.navigateTo({ url: '/pages-sub/medication/edit' })
}

function goEdit(planId: number): void {
  menuVisible.value = false
  uni.navigateTo({ url: `/pages-sub/medication/edit?id=${planId}` })
}

function handleCardClick(plan: MedicationPlanVO): void {
  if (menuVisible.value) {
    menuVisible.value = false
    return
  }
  goEdit(plan.id)
}

function handleDelete(plan: MedicationPlanVO): void {
  uni.showModal({
    title: '删除用药记录',
    content: `确定删除“${plan.drugName}”的用药记录吗？删除后将不再发送提醒。`,
    confirmColor: '#F53F3F',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await deleteMedicationPlan(plan.id)
        uni.showToast({ title: '已删除用药记录', icon: 'success' })
        await fetchPlans()
      } catch {
        // 统一请求层已提示错误
      }
    },
  })
}

function formatPlanSummary(plan: MedicationPlanVO): string {
  const timesText = plan.remindTimes.length > 0 ? plan.remindTimes.join(' / ') : '未设时间'
  const parts = [`${plan.freqLabel} · 每次 ${plan.dosage}`, timesText]
  if (plan.remark) {
    parts.push(plan.remark)
  }
  return parts.join(' · ')
}

function formatPlanDateRange(plan: MedicationPlanVO): string {
  if (plan.endDate) {
    return `周期：${plan.startDate} 至 ${plan.endDate}`
  }
  return `开始日期：${plan.startDate} · 长期管理`
}
</script>

<template>
  <view class="page-shell med-list-page" @click="closeMenu">
    <AppNavBar title="我的用药" :show-back="true">
      <template #left-extra>
        <button
          v-if="navMetrics.hasCapsule"
          class="btn-reset nav-more-btn"
          aria-label="更多操作"
          @click.stop="toggleMenu"
        >
          <image class="nav-more-icon" :src="ICON_MORE_VERTICAL" mode="aspectFit" />
        </button>
      </template>
      <template #right>
        <button
          v-if="!navMetrics.hasCapsule"
          class="btn-reset nav-more-btn"
          aria-label="更多操作"
          @click.stop="toggleMenu"
        >
          <image class="nav-more-icon" :src="ICON_MORE_VERTICAL" mode="aspectFit" />
        </button>
      </template>
    </AppNavBar>

    <!-- 右上角弹出菜单（对应原型 40） -->
    <view v-if="menuVisible" class="med-pop-menu" :style="popMenuStyle" @click.stop>
      <button class="btn-reset med-pop-item" @click="toggleEditMode">
        <image class="med-pop-icon" :src="ICON_EDIT_GRAY" mode="aspectFit" />
        <text>{{ isEditMode ? '完成编辑' : '编辑' }}</text>
      </button>
      <view class="med-pop-divider" />
      <button class="btn-reset med-pop-item" @click="goReminderSetting">
        <image class="med-pop-icon" :src="ICON_BELL_GRAY" mode="aspectFit" />
        <text>提醒设置</text>
      </button>
    </view>

    <!-- 当前用药 / 已过期与已停用分段切换（PRD MED-04） -->
    <view class="med-tabs-wrap">
      <button
        class="btn-reset med-tab-btn"
        :class="{ active: activeTab === 'ACTIVE' }"
        @click="activeTab = 'ACTIVE'"
      >
        当前用药（{{ activeCount }}）
      </button>
      <button
        class="btn-reset med-tab-btn"
        :class="{ active: activeTab === 'EXPIRED' }"
        @click="activeTab = 'EXPIRED'"
      >
        已过期/停用（{{ expiredCount }}）
      </button>
    </view>

    <scroll-view scroll-y class="med-scroll">
      <view class="med-body">
        <PageState v-if="loading" status="loading" message="正在加载用药记录..." />
        <PageState
          v-else-if="loadError"
          status="error"
          message="加载用药记录失败"
          @retry="fetchPlans"
        />
        <PageState
          v-else-if="displayedPlans.length === 0"
          status="empty"
          :message="
            activeTab === 'ACTIVE'
              ? '暂无当前用药记录，点击右下角 + 添加日常服药计划'
              : '暂无已过期或已停用的用药记录'
          "
          :action-text="activeTab === 'ACTIVE' ? '添加用药' : ''"
          @action="goCreate"
        />

        <view v-else class="med-card-list">
          <view
            v-for="item in displayedPlans"
            :key="item.id"
            class="med-card"
            :class="{ 'is-inactive': item.status !== 'ACTIVE' }"
            @click.stop="handleCardClick(item)"
          >
            <view class="med-card-main">
              <view class="med-card-top">
                <text class="med-card-name" :class="{ muted: item.status !== 'ACTIVE' }">
                  {{ item.drugName }}
                </text>
                <view class="med-card-tags">
                  <text
                    v-if="item.status === 'ACTIVE'"
                    class="med-status-tag"
                    :class="item.remindEnabled ? 'is-on' : 'is-off'"
                  >
                    {{ item.remindEnabled ? '提醒开启' : '提醒已关' }}
                  </text>
                  <text v-else class="med-status-tag is-expired">
                    {{ item.statusLabel }}
                  </text>
                </view>
              </view>

              <view class="med-card-desc">{{ formatPlanSummary(item) }}</view>
              <view class="med-card-date">{{ formatPlanDateRange(item) }}</view>
            </view>

            <view v-if="isEditMode" class="med-card-actions" @click.stop>
              <button class="btn-reset med-action-btn primary" @click="goEdit(item.id)">
                编辑
              </button>
              <button class="btn-reset med-action-btn danger" @click="handleDelete(item)">
                删除
              </button>
            </view>
          </view>
        </view>

        <view class="med-safe-tip">
          <DisclaimerBar text="用药记录由您自行录入，仅供个人服药管理参考，不构成医疗处方，调整剂量请遵医嘱。" />
        </view>
      </view>
    </scroll-view>

    <!-- 右下角蓝色悬浮新增按钮（对应原型 40） -->
    <button class="btn-reset med-fab-add" aria-label="添加用药" @click.stop="goCreate">
      <image class="med-fab-icon" :src="ICON_PLUS_WHITE" mode="aspectFit" />
    </button>
  </view>
</template>

<style lang="scss" scoped>
.med-list-page {
  height: 100vh;
  background-color: #FFFFFF;
  position: relative;
}

.nav-more-btn {
  width: 34px;
  height: 34px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.nav-more-icon {
  width: 20px;
  height: 20px;
}

.med-pop-menu {
  position: fixed;
  width: 126px;
  background-color: #FFFFFF;
  border-radius: 8px;
  border: 1px solid #EBECEE;
  box-shadow: 0 6px 18px rgba(0, 0, 0, 0.1);
  z-index: 60;
  overflow: hidden;
}

.med-pop-item {
  width: 100%;
  height: 46px;
  padding: 0 14px;
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 10px;
  line-height: 1;
  font-size: 14px;
  color: #1D2129;
  background-color: #FFFFFF;
}

.med-pop-item:active {
  background-color: #F7F8FA;
}

.med-pop-divider {
  height: 1px;
  margin: 0 12px;
  background-color: #F2F3F5;
}

.med-pop-icon {
  width: 16px;
  height: 16px;
  flex: none;
}

.med-tabs-wrap {
  flex: none;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 16px;
  background-color: #FFFFFF;
  border-bottom: 1px solid #F2F3F5;
}

.med-tab-btn {
  flex: 1;
  height: 34px;
  border-radius: 999px;
  background-color: #F2F3F5;
  color: #4E5969;
  font-size: 13px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.med-tab-btn.active {
  background-color: #E8F3FF;
  color: #165DFF;
  font-weight: 600;
}

.med-scroll {
  flex: 1;
  min-height: 0;
  background-color: #F7F8FA;
}

.med-body {
  padding: 12px 0 96px;
}

.med-card-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.med-card {
  background-color: #FFFFFF;
  padding: 16px 18px 16px 22px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.med-card.is-inactive {
  opacity: 0.85;
}

.med-card-main {
  flex: 1;
  min-width: 0;
}

.med-card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.med-card-name {
  font-size: 17px;
  font-weight: 500;
  line-height: 24px;
  color: #165DFF;
  word-break: break-all;
}

.med-card-name.muted {
  color: #4E5969;
}

.med-card-tags {
  flex: none;
  display: flex;
  align-items: center;
  gap: 6px;
}

.med-status-tag {
  padding: 3px 8px;
  border-radius: 999px;
  font-size: 11px;
  line-height: 1.2;
}

.med-status-tag.is-on {
  background-color: #E8F3FF;
  color: #165DFF;
}

.med-status-tag.is-off {
  background-color: #F2F3F5;
  color: #86909C;
}

.med-status-tag.is-expired {
  background-color: #F2F3F5;
  color: #86909C;
}

.med-card-desc {
  margin-top: 6px;
  font-size: 14px;
  line-height: 20px;
  color: #4E5969;
  word-break: break-all;
}

.med-card-date {
  margin-top: 4px;
  font-size: 12px;
  line-height: 18px;
  color: #86909C;
}

.med-card-actions {
  flex: none;
  display: flex;
  align-items: center;
  gap: 8px;
}

.med-action-btn {
  height: 30px;
  padding: 0 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.med-action-btn.primary {
  border: 1px solid #165DFF;
  color: #165DFF;
  background-color: #F2F7FF;
}

.med-action-btn.danger {
  border: 1px solid #FFCCC7;
  color: #F53F3F;
  background-color: #FFF2F0;
}

.med-safe-tip {
  padding: 16px 14px 0;
}

.med-fab-add {
  position: fixed;
  right: 22px;
  bottom: calc(24px + env(safe-area-inset-bottom));
  width: 56px;
  height: 56px;
  border-radius: 50%;
  background-color: #165DFF;
  box-shadow: 0 6px 16px rgba(22, 93, 255, 0.28);
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
  z-index: 40;
}

.med-fab-add:active {
  opacity: 0.9;
  transform: scale(0.96);
}

.med-fab-icon {
  width: 24px;
  height: 24px;
}
</style>
