<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, onMounted, ref } from 'vue'
import { getExpertFilterOptions, getExpertList, getMyExpertOrders } from '@/api/expert'
import PageState from '@/components/PageState.vue'
import type {
  ExpertFilterOptionsVO,
  ExpertOrderVO,
  ExpertSortCode,
  ExpertSummaryVO,
} from '@/types/expert'
import {
  ICON_CHECK_BLUE,
  ICON_CLOSE_DARK,
  ICON_FILTER_TRIANGLE,
  ICON_FILTER_TRIANGLE_ACTIVE,
  ICON_NAV_BACK,
  ICON_SEARCH_GRAY,
  ICON_STAR_GOLD,
} from '@/utils/icons'
import { getNavBarMetrics } from '@/utils/navBar'

definePage({
  style: {
    navigationBarTitleText: '在线专家',
  },
})

type ActiveDropdown = '' | 'city' | 'department' | 'sort'

const navMetrics = getNavBarMetrics()
const heroStyle = computed(() => ({
  paddingTop: `${navMetrics.statusBarHeight + 6}px`,
}))

const filterOptions = ref<ExpertFilterOptionsVO>({
  cities: ['全国', '北京', '上海', '广州', '深圳', '杭州'],
  departments: ['全部科室', '内科', '外科', '妇产科', '儿科', '皮肤科', '眼科', '口腔科', '中医科'],
  sorts: [
    { code: 'COMPREHENSIVE', label: '综合排序' },
    { code: 'CONSULT_COUNT', label: '问诊量' },
    { code: 'RATING', label: '评分从高到低' },
  ],
})

const selectedCity = ref<string>('全国')
const selectedDepartment = ref<string>('全部科室')
const selectedSort = ref<ExpertSortCode>('COMPREHENSIVE')
const keyword = ref<string>('')
const activeDropdown = ref<ActiveDropdown>('')

const loading = ref<boolean>(true)
const loadingMore = ref<boolean>(false)
const loadError = ref<boolean>(false)
const experts = ref<ExpertSummaryVO[]>([])
const total = ref<number>(0)
const pageNum = ref<number>(1)
const pageSize = 6

const showOrderDrawer = ref<boolean>(false)
const loadingOrders = ref<boolean>(false)
const myOrders = ref<ExpertOrderVO[]>([])

let searchTimer: ReturnType<typeof setTimeout> | null = null

const sortLabel = computed(() => {
  const found = filterOptions.value.sorts.find((item) => item.code === selectedSort.value)
  return found ? found.label : '综合排序'
})

const deptLabel = computed(() =>
  selectedDepartment.value === '全部科室' ? '科室' : selectedDepartment.value,
)

const hasMore = computed(() => experts.value.length < total.value)

function formatDeptGridLabel(dept: string): string {
  return dept === '全部科室' ? '科室' : dept
}

async function fetchFilters(): Promise<void> {
  try {
    filterOptions.value = await getExpertFilterOptions()
  } catch {
    // 筛选项拉取失败时保留本地默认选项以保障可用性
  }
}

async function fetchExperts(reset = true): Promise<void> {
  if (reset) {
    loading.value = true
    pageNum.value = 1
  } else {
    if (loadingMore.value || !hasMore.value) return
    loadingMore.value = true
    pageNum.value += 1
  }
  loadError.value = false

  try {
    const res = await getExpertList({
      city: selectedCity.value === '全国' ? '' : selectedCity.value,
      department: selectedDepartment.value === '全部科室' ? '' : selectedDepartment.value,
      sort: selectedSort.value,
      keyword: keyword.value.trim(),
      page: pageNum.value,
      pageSize,
    })
    total.value = res.total
    experts.value = reset ? res.list : [...experts.value, ...res.list]
  } catch {
    if (reset) {
      loadError.value = true
    } else {
      pageNum.value = Math.max(1, pageNum.value - 1)
      uni.showToast({ title: '加载更多失败，请稍后重试', icon: 'none' })
    }
  } finally {
    loading.value = false
    loadingMore.value = false
  }
}

async function fetchMyOrders(): Promise<void> {
  loadingOrders.value = true
  try {
    const res = await getMyExpertOrders(1, 20)
    myOrders.value = res.list
  } catch {
    myOrders.value = []
  } finally {
    loadingOrders.value = false
  }
}

onMounted(() => {
  void fetchFilters()
  void fetchExperts(true)
})

onShow(() => {
  if (showOrderDrawer.value) {
    void fetchMyOrders()
  }
})

function handleBack(): void {
  const pages = getCurrentPages()
  if (pages.length > 1) {
    uni.navigateBack()
  } else {
    uni.reLaunch({ url: '/pages/ai-chat/index' })
  }
}

function toggleDropdown(type: ActiveDropdown): void {
  activeDropdown.value = activeDropdown.value === type ? '' : type
}

function selectCity(city: string): void {
  selectedCity.value = city
  activeDropdown.value = ''
  void fetchExperts(true)
}

function selectDepartment(dept: string): void {
  selectedDepartment.value = dept
  activeDropdown.value = ''
  void fetchExperts(true)
}

function selectSort(sortCode: ExpertSortCode): void {
  selectedSort.value = sortCode
  activeDropdown.value = ''
  void fetchExperts(true)
}

function handleKeywordInput(): void {
  if (searchTimer) {
    clearTimeout(searchTimer)
  }
  searchTimer = setTimeout(() => {
    void fetchExperts(true)
  }, 260)
}

function clearKeyword(): void {
  keyword.value = ''
  void fetchExperts(true)
}

function resetAllFilters(): void {
  selectedCity.value = '全国'
  selectedDepartment.value = '全部科室'
  selectedSort.value = 'COMPREHENSIVE'
  keyword.value = ''
  activeDropdown.value = ''
  void fetchExperts(true)
}

function goExpertDetail(expertId: number): void {
  activeDropdown.value = ''
  uni.navigateTo({ url: `/pages-sub/experts/detail?id=${expertId}` })
}

function openOrdersDrawer(): void {
  activeDropdown.value = ''
  showOrderDrawer.value = true
  void fetchMyOrders()
}

function goConsultOrder(orderId: number): void {
  showOrderDrawer.value = false
  uni.navigateTo({ url: `/pages-sub/experts/consult?orderId=${orderId}` })
}
</script>

<template>
  <view class="page-shell experts-page">
    <!-- 顶部浅蓝引导与搜索区（1:1 复刻原型 49） -->
    <view class="eh-hero-sky" :style="heroStyle">
      <view
        class="eh-hero-top"
        :style="navMetrics.hasCapsule ? { paddingLeft: `${navMetrics.paddingRight - 16}px`, paddingRight: `${navMetrics.paddingRight - 16}px` } : undefined"
      >
        <button class="btn-reset eh-hero-back" aria-label="返回" @click="handleBack">
          <image class="eh-back-icon" :src="ICON_NAV_BACK" mode="aspectFit" />
        </button>
        <view class="eh-hero-title">
          <view>专业医生在线解答</view>
          <view>您的健康问题</view>
        </view>
      </view>

      <view class="eh-search-box">
        <image class="eh-search-icon" :src="ICON_SEARCH_GRAY" mode="aspectFit" />
        <input
          v-model="keyword"
          class="eh-search-input"
          placeholder="请输入要查询的内容"
          confirm-type="search"
          @input="handleKeywordInput"
          @confirm="fetchExperts(true)"
        >
        <button
          v-if="keyword.trim().length > 0"
          class="btn-reset eh-clear-btn"
          aria-label="清空搜索"
          @click="clearKeyword"
        >
          <image class="eh-clear-icon" :src="ICON_CLOSE_DARK" mode="aspectFit" />
        </button>
      </view>
    </view>

    <!-- 3 栏筛选条（1:1 复刻原型 49~52） -->
    <view class="eh-filter-bar">
      <button
        class="btn-reset eh-filter-tab"
        :class="{ active: activeDropdown === 'city' }"
        @click="toggleDropdown('city')"
      >
        <text class="eh-filter-label">{{ selectedCity }}</text>
        <image
          class="eh-caret"
          :src="activeDropdown === 'city' ? ICON_FILTER_TRIANGLE_ACTIVE : ICON_FILTER_TRIANGLE"
          mode="aspectFit"
        />
      </button>
      <button
        class="btn-reset eh-filter-tab"
        :class="{ active: activeDropdown === 'department' }"
        @click="toggleDropdown('department')"
      >
        <text class="eh-filter-label">{{ deptLabel }}</text>
        <image
          class="eh-caret"
          :src="activeDropdown === 'department' ? ICON_FILTER_TRIANGLE_ACTIVE : ICON_FILTER_TRIANGLE"
          mode="aspectFit"
        />
      </button>
      <button
        class="btn-reset eh-filter-tab"
        :class="{ active: activeDropdown === 'sort' }"
        @click="toggleDropdown('sort')"
      >
        <text class="eh-filter-label">{{ sortLabel }}</text>
        <image
          class="eh-caret"
          :src="activeDropdown === 'sort' ? ICON_FILTER_TRIANGLE_ACTIVE : ICON_FILTER_TRIANGLE"
          mode="aspectFit"
        />
      </button>
    </view>

    <!-- 列表主体与下拉筛选面板 -->
    <view class="eh-list-wrap">
      <scroll-view scroll-y class="eh-list-scroll">
        <PageState v-if="loading" status="loading" message="正在加载在线专家..." />
        <PageState
          v-else-if="loadError"
          status="error"
          message="在线专家加载失败，请重试"
          @retry="fetchExperts(true)"
        />
        <PageState
          v-else-if="experts.length === 0"
          status="empty"
          message="暂无符合条件的专家，请调整筛选条件"
          action-text="清空筛选条件"
          @action="resetAllFilters"
        />

        <view v-else class="eh-expert-list">
          <view
            v-for="item in experts"
            :key="item.id"
            class="eh-expert-card"
            @click="goExpertDetail(item.id)"
          >
            <image
              v-if="item.avatarUrl"
              class="eh-avatar-img"
              :src="item.avatarUrl"
              mode="aspectFill"
            />
            <view v-else class="eh-avatar">{{ item.initial }}</view>

            <view class="eh-expert-info">
              <view class="eh-expert-top">
                <view class="eh-expert-head-left">
                  <view class="eh-expert-name">{{ item.name }}</view>
                  <view class="eh-expert-title">{{ item.department }} · {{ item.title }}</view>
                </view>
                <button
                  class="btn-reset eh-btn-consult-sm"
                  @click.stop="goExpertDetail(item.id)"
                >
                  立即咨询
                </button>
              </view>
              <view class="eh-expert-meta">
                <view class="eh-expert-rating">
                  <image class="eh-star-icon" :src="ICON_STAR_GOLD" mode="aspectFit" />
                  <text>{{ item.rating.toFixed(1) }}</text>
                </view>
                <text>问诊量: {{ item.consultCountText }}</text>
              </view>
            </view>
          </view>

          <view class="eh-load-more-wrap">
            <text
              v-if="hasMore"
              class="eh-load-more-text"
              @click="fetchExperts(false)"
            >
              {{ loadingMore ? '正在加载...' : '点击加载更多' }}
            </text>
            <text v-else class="eh-load-more-text">已显示全部专家</text>
          </view>

          <view class="eh-history-entry-wrap">
            <text class="eh-history-entry-link" @click="openOrdersDrawer">
              查看我的历史咨询记录
            </text>
          </view>
        </view>
      </scroll-view>

      <!-- 下拉筛选遮罩与面板（50~52） -->
      <view
        v-if="activeDropdown !== ''"
        class="eh-dropdown-mask"
        @click="activeDropdown = ''"
      />
      <view v-if="activeDropdown === 'city'" class="eh-dropdown-panel">
        <view class="eh-option-list">
          <button
            v-for="cityItem in filterOptions.cities"
            :key="cityItem"
            class="btn-reset eh-option-row"
            :class="{ selected: selectedCity === cityItem }"
            @click="selectCity(cityItem)"
          >
            <text>{{ cityItem }}</text>
            <image
              v-if="selectedCity === cityItem"
              class="eh-check-icon"
              :src="ICON_CHECK_BLUE"
              mode="aspectFit"
            />
          </button>
        </view>
      </view>

      <view v-if="activeDropdown === 'department'" class="eh-dropdown-panel">
        <view class="eh-dept-grid">
          <button
            v-for="dept in filterOptions.departments"
            :key="dept"
            class="btn-reset eh-dept-btn"
            :class="{ selected: selectedDepartment === dept }"
            @click="selectDepartment(dept)"
          >
            {{ formatDeptGridLabel(dept) }}
          </button>
        </view>
      </view>

      <view v-if="activeDropdown === 'sort'" class="eh-dropdown-panel">
        <view class="eh-option-list">
          <button
            v-for="sortOpt in filterOptions.sorts"
            :key="sortOpt.code"
            class="btn-reset eh-option-row"
            :class="{ selected: selectedSort === sortOpt.code }"
            @click="selectSort(sortOpt.code)"
          >
            <text>{{ sortOpt.label }}</text>
            <image
              v-if="selectedSort === sortOpt.code"
              class="eh-check-icon"
              :src="ICON_CHECK_BLUE"
              mode="aspectFit"
            />
          </button>
        </view>
      </view>
    </view>

    <!-- 我的咨询会话列表抽屉 -->
    <view v-if="showOrderDrawer" class="dialog-mask" @click="showOrderDrawer = false">
      <view class="eh-sheet-box" @click.stop>
        <view class="eh-sheet-header">
          <text class="eh-sheet-title">我的专家咨询记录</text>
          <button class="btn-reset eh-sheet-close" @click="showOrderDrawer = false">
            <image class="eh-close-icon" :src="ICON_CLOSE_DARK" mode="aspectFit" />
          </button>
        </view>

        <scroll-view scroll-y class="eh-order-scroll">
          <PageState v-if="loadingOrders" status="loading" message="正在查询咨询记录..." />
          <PageState
            v-else-if="myOrders.length === 0"
            status="empty"
            message="您还没有发起过专家咨询"
          />
          <view v-else class="eh-order-list">
            <view
              v-for="ord in myOrders"
              :key="ord.id"
              class="eh-order-card"
              @click="goConsultOrder(ord.id)"
            >
              <view class="eh-order-top">
                <text class="eh-order-expert">{{ ord.expertName }} · {{ ord.expertDepartment }}</text>
                <text
                  class="eh-order-status"
                  :class="ord.status === 'ACTIVE' ? 'is-active' : 'is-ended'"
                >
                  {{ ord.statusLabel }}
                </text>
              </view>
              <view class="eh-order-meta">单号：{{ ord.orderNo }} · 消耗 {{ ord.pointsCost }} 积分</view>
              <view class="eh-order-time">开始时间：{{ ord.startedAt }}</view>
            </view>
          </view>
        </scroll-view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.experts-page {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background: #f7f8fa;
}

.eh-hero-sky {
  flex: none;
  background: #bedaff;
  padding: 6px 16px 18px;
}

.eh-hero-top {
  position: relative;
  display: flex;
  align-items: flex-start;
  justify-content: center;
  min-height: 54px;
  margin-bottom: 16px;
}

.eh-hero-back {
  position: absolute;
  left: -4px;
  top: 0;
  width: 32px;
  height: 32px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.eh-back-icon {
  width: 22px;
  height: 22px;
}

.eh-hero-title {
  text-align: center;
  font-size: 20px;
  font-weight: 500;
  line-height: 1.38;
  color: #1d2129;
  padding-top: 2px;
}

.eh-search-box {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 40px;
  padding: 0 14px;
  background: #ffffff;
  border-radius: 999px;
}

.eh-search-icon {
  width: 16px;
  height: 16px;
  flex: none;
}

.eh-search-input {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  color: #1d2129;
}

.eh-clear-btn {
  width: 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.eh-clear-icon {
  width: 14px;
  height: 14px;
}

.eh-filter-bar {
  flex: none;
  position: relative;
  z-index: 45;
  height: 46px;
  background: #ffffff;
  border-bottom: 1px solid #f2f3f5;
  display: flex;
  align-items: center;
}

.eh-filter-tab {
  flex: 1;
  height: 100%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  font-size: 15px;
  color: #1d2129;
  padding: 0 6px;
}

.eh-filter-tab.active {
  color: #165dff;
}

.eh-filter-label {
  max-width: 78px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.eh-caret {
  width: 10px;
  height: 6px;
  flex: none;
}

.eh-list-wrap {
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.eh-list-scroll {
  flex: 1;
  min-height: 0;
}

.eh-expert-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-top: 10px;
  padding-bottom: calc(env(safe-area-inset-bottom) + 24px);
}

.eh-expert-card {
  background: #ffffff;
  padding: 18px 20px;
  display: flex;
  align-items: center;
  gap: 14px;
}

.eh-avatar,
.eh-avatar-img {
  width: 56px;
  height: 56px;
  border-radius: 50%;
  flex: none;
}

.eh-avatar {
  background: #c9cdd4;
  color: #ffffff;
  font-size: 20px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;
}

.eh-expert-info {
  flex: 1;
  min-width: 0;
}

.eh-expert-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.eh-expert-head-left {
  flex: 1;
  min-width: 0;
}

.eh-expert-name {
  font-size: 17px;
  font-weight: 500;
  color: #1d2129;
  line-height: 1.3;
}

.eh-expert-title {
  font-size: 14px;
  color: #86909c;
  margin-top: 3px;
}

.eh-btn-consult-sm {
  flex: none;
  height: 36px;
  line-height: 36px;
  padding: 0 18px;
  border-radius: 999px;
  background: #165dff;
  color: #ffffff;
  font-size: 14px;
  font-weight: 500;
  align-self: flex-start;
  margin-top: 6px;
}

.eh-expert-meta {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-top: 8px;
  font-size: 14px;
  color: #4e5969;
}

.eh-expert-rating {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.eh-star-icon {
  width: 15px;
  height: 15px;
}

.eh-load-more-wrap {
  padding: 16px 16px 6px;
  text-align: center;
}

.eh-load-more-text {
  font-size: 13px;
  color: #86909c;
}

.eh-history-entry-wrap {
  text-align: center;
  padding-bottom: 12px;
}

.eh-history-entry-link {
  font-size: 12px;
  color: #165dff;
}

.eh-dropdown-mask {
  position: absolute;
  inset: 0;
  background: rgba(0, 0, 0, 0.48);
  z-index: 40;
}

.eh-dropdown-panel {
  position: absolute;
  left: 0;
  right: 0;
  top: 0;
  background: #ffffff;
  z-index: 42;
  box-shadow: 0 8px 20px rgba(0, 0, 0, 0.08);
}

.eh-option-list {
  padding: 4px 0;
}

.eh-option-row {
  width: 100%;
  height: 54px;
  padding: 0 18px;
  background: #ffffff;
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 16px;
  color: #1d2129;
  text-align: left;
}

.eh-check-icon {
  width: 18px;
  height: 18px;
}

.eh-dept-grid {
  padding: 14px 16px 20px;
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px 12px;
}

.eh-dept-btn {
  height: 38px;
  line-height: 38px;
  border-radius: 2px;
  background: #f7f8fa;
  color: #1d2129;
  font-size: 14px;
  text-align: center;
}

.eh-dept-btn.selected {
  background: #e8f3ff;
  color: #165dff;
}

.dialog-mask {
  position: fixed;
  inset: 0;
  z-index: 80;
  background: rgba(0, 0, 0, 0.48);
  display: flex;
  align-items: flex-end;
}

.eh-sheet-box {
  width: 100%;
  max-height: 75vh;
  background: #ffffff;
  border-radius: 16px 16px 0 0;
  padding: 18px 20px calc(env(safe-area-inset-bottom) + 24px);
  display: flex;
  flex-direction: column;
}

.eh-sheet-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 12px;
  border-bottom: 1px solid #f2f3f5;
}

.eh-sheet-title {
  font-size: 17px;
  font-weight: 500;
  color: #1d2129;
}

.eh-sheet-close {
  width: 28px;
  height: 28px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.eh-close-icon {
  width: 16px;
  height: 16px;
}

.eh-order-scroll {
  max-height: 56vh;
  margin-top: 10px;
}

.eh-order-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.eh-order-card {
  background: #f7f8fa;
  border-radius: 10px;
  padding: 12px 14px;
}

.eh-order-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.eh-order-expert {
  font-size: 15px;
  font-weight: 500;
  color: #1d2129;
}

.eh-order-status {
  font-size: 12px;
  padding: 2px 8px;
  border-radius: 999px;
}

.eh-order-status.is-active {
  background: #e8f3ff;
  color: #165dff;
}

.eh-order-status.is-ended {
  background: #e5e6eb;
  color: #4e5969;
}

.eh-order-meta,
.eh-order-time {
  margin-top: 4px;
  font-size: 12px;
  color: #86909c;
}
</style>
