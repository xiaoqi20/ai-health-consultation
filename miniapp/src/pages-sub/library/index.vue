<script setup lang="ts">
import { onLoad, onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { deleteHealthDoc, downloadLibraryFile, getHealthDocDetail, getHealthDocs, reparseHealthDoc } from '@/api/library'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import type { HealthDocDetailVO, HealthDocType, HealthDocVO, HealthFileVO, OcrStatus } from '@/types/library'
import { formatFileSize, getDocTypeLabel, getOcrStatusLabel, summarizeFiles } from '@/types/library'
import {
  ICON_ARROW_RIGHT_GRAY,
  ICON_DOC_FILE,
  ICON_FILTER_TRIANGLE,
  ICON_FILTER_TRIANGLE_ACTIVE,
  ICON_MORE_DOTS,
  ICON_PLUS_PRIMARY,
  ICON_SEARCH_GRAY,
} from '@/utils/icons'
import { getNavBarMetrics } from '@/utils/navBar'

definePage({
  style: {
    navigationBarTitleText: '健康资料库',
  },
})

const hasCapsule = getNavBarMetrics().hasCapsule

interface TabItem {
  label: string
  value: HealthDocType | ''
}

interface FilterOption {
  key: string
  label: string
  docType?: HealthDocType
  recentMonths?: number
}

const mainTabs: TabItem[] = [
  { label: '全部', value: '' },
  { label: '门诊病历', value: 'OUTPATIENT' },
  { label: '住院病历', value: 'INPATIENT' },
  { label: '检查报告', value: 'EXAM_REPORT' },
]

const filterOptions: FilterOption[] = [
  { key: 'ALL', label: '全部类型' },
  { key: 'LAB_REPORT', label: '检验报告', docType: 'LAB_REPORT' },
  { key: 'PRESCRIPTION', label: '处方单', docType: 'PRESCRIPTION' },
  { key: 'OTHER', label: '其他资料', docType: 'OTHER' },
  { key: 'RECENT_6M', label: '近半年记录', recentMonths: 6 },
]

const PAGE_SIZE = 10

const loading = ref<boolean>(true)
const loadingMore = ref<boolean>(false)
const loadError = ref<boolean>(false)
const list = ref<HealthDocVO[]>([])
const total = ref<number>(0)
const pageNum = ref<number>(1)

const keyword = ref<string>('')
const activeDocType = ref<HealthDocType | ''>('')
const recentMonths = ref<number>(0)
const showFilterDropdown = ref<boolean>(false)

// 卡片底部操作菜单与详情/删除弹窗状态
const actionTarget = ref<HealthDocVO | null>(null)
const pendingDeleteDoc = ref<HealthDocVO | null>(null)
const deleting = ref<boolean>(false)
const detailDoc = ref<HealthDocDetailVO | null>(null)
const reparsing = ref<boolean>(false)
const refreshingDetail = ref<boolean>(false)

const hasFilterActive = computed(() => {
  return Boolean(keyword.value.trim() || activeDocType.value || recentMonths.value > 0)
})

const isFilterBtnActive = computed(() => {
  return (
    recentMonths.value > 0 ||
    activeDocType.value === 'LAB_REPORT' ||
    activeDocType.value === 'PRESCRIPTION' ||
    activeDocType.value === 'OTHER'
  )
})

const currentFilterKey = computed(() => {
  if (recentMonths.value === 6) return 'RECENT_6M'
  if (activeDocType.value === 'LAB_REPORT') return 'LAB_REPORT'
  if (activeDocType.value === 'PRESCRIPTION') return 'PRESCRIPTION'
  if (activeDocType.value === 'OTHER') return 'OTHER'
  return 'ALL'
})

const hasMore = computed(() => list.value.length < total.value)

function isSupportedDocType(val: string): val is HealthDocType {
  return ['OUTPATIENT', 'INPATIENT', 'EXAM_REPORT', 'LAB_REPORT', 'PRESCRIPTION', 'OTHER'].includes(val)
}

onLoad((options) => {
  const rawType = typeof options?.docType === 'string' ? options.docType.trim() : ''
  if (rawType && isSupportedDocType(rawType)) {
    activeDocType.value = rawType
  }
})

onShow(() => {
  void fetchDocs(true)
})

async function fetchDocs(reset = true): Promise<void> {
  if (reset) {
    loading.value = true
    loadError.value = false
    pageNum.value = 1
  } else {
    if (loadingMore.value || !hasMore.value) return
    loadingMore.value = true
  }

  const targetPage = reset ? 1 : pageNum.value + 1
  try {
    const res = await getHealthDocs({
      keyword: keyword.value.trim() || undefined,
      docType: activeDocType.value || undefined,
      recentMonths: recentMonths.value > 0 ? recentMonths.value : undefined,
      pageNum: targetPage,
      pageSize: PAGE_SIZE,
    })
    total.value = res.total
    pageNum.value = res.pageNum
    if (reset) {
      list.value = res.list
    } else {
      list.value = [...list.value, ...res.list]
    }
  } catch {
    if (reset) {
      loadError.value = true
    } else {
      uni.showToast({ title: '加载更多失败，请重试', icon: 'none' })
    }
  } finally {
    loading.value = false
    loadingMore.value = false
  }
}

function selectMainTab(tabValue: HealthDocType | ''): void {
  showFilterDropdown.value = false
  if (activeDocType.value === tabValue) return
  activeDocType.value = tabValue
  void fetchDocs(true)
}

function toggleFilterDropdown(): void {
  showFilterDropdown.value = !showFilterDropdown.value
}

function selectFilterOption(opt: FilterOption): void {
  showFilterDropdown.value = false
  if (opt.key === 'ALL') {
    activeDocType.value = ''
    recentMonths.value = 0
  } else if (opt.docType) {
    activeDocType.value = opt.docType
  } else if (opt.recentMonths) {
    recentMonths.value = recentMonths.value === opt.recentMonths ? 0 : opt.recentMonths
  }
  void fetchDocs(true)
}

function handleSearchConfirm(): void {
  showFilterDropdown.value = false
  void fetchDocs(true)
}

function clearKeyword(): void {
  keyword.value = ''
  void fetchDocs(true)
}

function clearAllFilters(): void {
  keyword.value = ''
  activeDocType.value = ''
  recentMonths.value = 0
  showFilterDropdown.value = false
  void fetchDocs(true)
}

function goCreate(): void {
  showFilterDropdown.value = false
  uni.navigateTo({ url: '/pages-sub/library/create' })
}

function openActionMenu(item: HealthDocVO): void {
  showFilterDropdown.value = false
  actionTarget.value = item
}

function closeActionMenu(): void {
  actionTarget.value = null
}

async function openDetail(item: HealthDocVO): Promise<void> {
  showFilterDropdown.value = false
  actionTarget.value = null
  try {
    detailDoc.value = await getHealthDocDetail(item.id)
  } catch {
    // 错误提示已由 http.ts 处理
  }
}

function closeDetail(): void {
  detailDoc.value = null
}

function syncListItemOcrStatus(docId: number, status: OcrStatus): void {
  list.value = list.value.map((doc) => (doc.id === docId ? { ...doc, ocrStatus: status } : doc))
}

async function handleRefreshDetail(): Promise<void> {
  const current = detailDoc.value
  if (!current || refreshingDetail.value) return
  refreshingDetail.value = true
  try {
    const latest = await getHealthDocDetail(current.id)
    detailDoc.value = latest
    syncListItemOcrStatus(latest.id, latest.ocrStatus)
    if (latest.ocrStatus !== 'PENDING') {
      uni.showToast({ title: '已更新解析结果', icon: 'none' })
    }
  } catch {
    // 错误提示已由 http.ts 处理
  } finally {
    refreshingDetail.value = false
  }
}

async function handleReparseDetail(): Promise<void> {
  const current = detailDoc.value
  if (!current || reparsing.value) return
  reparsing.value = true
  try {
    const updated = await reparseHealthDoc(current.id)
    detailDoc.value = updated
    syncListItemOcrStatus(updated.id, updated.ocrStatus)
    uni.showToast({ title: '已提交解析，稍后可点击刷新查看', icon: 'none' })
  } catch {
    // 错误提示已由 http.ts 处理
  } finally {
    reparsing.value = false
  }
}

function requestDeleteFromMenu(): void {
  const target = actionTarget.value
  actionTarget.value = null
  if (!target) return
  pendingDeleteDoc.value = target
}

function cancelDelete(): void {
  if (deleting.value) return
  pendingDeleteDoc.value = null
}

async function confirmDelete(): Promise<void> {
  const target = pendingDeleteDoc.value
  if (!target || deleting.value) return
  deleting.value = true
  try {
    await deleteHealthDoc(target.id)
    list.value = list.value.filter((doc) => doc.id !== target.id)
    total.value = Math.max(0, total.value - 1)
    pendingDeleteDoc.value = null
    uni.showToast({ title: '已删除资料', icon: 'success' })
  } catch {
    // 错误提示已由 http.ts 处理
  } finally {
    deleting.value = false
  }
}

async function handlePreviewFile(file: HealthFileVO): Promise<void> {
  try {
    const localPath = await downloadLibraryFile(file.previewUrl)
    if (file.fileType === 'pdf') {
      // #ifdef H5
      uni.showModal({
        title: 'PDF 附件已通过鉴权下载',
        content: `已通过安全校验获取「${file.fileName}」，H5 浏览器环境暂不支持内置 PDF 阅读器，请在微信小程序端打开预览。`,
        showCancel: false,
        confirmColor: '#165DFF',
      })
      // #endif
      // #ifndef H5
      uni.openDocument({
        filePath: localPath,
        fileType: 'pdf',
        showMenu: true,
        fail() {
          uni.showToast({ title: '无法打开该 PDF 文档', icon: 'none' })
        },
      })
      // #endif
      return
    }

    uni.previewImage({
      urls: [localPath],
      current: localPath,
    })
  } catch {
    // 错误提示已由 http.ts 处理
  }
}
</script>

<template>
  <view class="page-shell library-page" @click="showFilterDropdown = false">
    <!-- 顶部导航栏：标题居中 + 新增按钮（小程序端放左侧避让胶囊） -->
    <AppNavBar title="健康资料库" :show-back="true">
      <template #left-extra>
        <button
          v-if="hasCapsule"
          class="btn-reset nav-plus-btn"
          aria-label="新增资料"
          @click.stop="goCreate"
        >
          <image class="nav-plus-img" :src="ICON_PLUS_PRIMARY" mode="aspectFit" />
        </button>
      </template>
      <template #right>
        <button
          v-if="!hasCapsule"
          class="btn-reset nav-plus-btn"
          aria-label="新增资料"
          @click.stop="goCreate"
        >
          <image class="nav-plus-img" :src="ICON_PLUS_PRIMARY" mode="aspectFit" />
        </button>
      </template>
    </AppNavBar>

    <!-- 搜索栏 -->
    <view class="ld-search-wrap" @click.stop>
      <view class="ld-search-bar">
        <image class="search-icon" :src="ICON_SEARCH_GRAY" mode="aspectFit" />
        <input
          v-model="keyword"
          class="search-input"
          type="text"
          confirm-type="search"
          placeholder="请输入要查询的内容"
          @confirm="handleSearchConfirm"
        />
        <button v-if="keyword" class="btn-reset search-clear" @click="clearKeyword">✕</button>
        <button class="btn-reset search-btn" @click="handleSearchConfirm">搜索</button>
      </view>
    </view>

    <!-- 分类 Tab 与筛选栏 -->
    <view class="lib-tabs-bar" @click.stop>
      <button
        v-for="tab in mainTabs"
        :key="tab.label"
        class="btn-reset lib-tab"
        :class="{ active: activeDocType === tab.value }"
        @click="selectMainTab(tab.value)"
      >
        <text>{{ tab.label }}</text>
        <view v-if="activeDocType === tab.value" class="lib-tab-line" />
      </button>

      <view class="lib-tab-divider" />

      <button
        class="btn-reset lib-filter-btn"
        :class="{ active: isFilterBtnActive }"
        @click="toggleFilterDropdown"
      >
        <text>筛选</text>
        <image
          class="filter-triangle"
          :src="isFilterBtnActive ? ICON_FILTER_TRIANGLE_ACTIVE : ICON_FILTER_TRIANGLE"
          mode="aspectFit"
        />
      </button>

      <!-- 筛选下拉浮层 -->
      <view v-if="showFilterDropdown" class="lib-filter-dropdown">
        <button
          v-for="opt in filterOptions"
          :key="opt.key"
          class="btn-reset lib-filter-opt"
          :class="{ active: currentFilterKey === opt.key }"
          @click="selectFilterOption(opt)"
        >
          <text>{{ opt.label }}</text>
          <text v-if="currentFilterKey === opt.key" class="filter-check">✓</text>
        </button>
      </view>
    </view>

    <!-- 结果数量与筛选清除栏 -->
    <view v-if="!loading && !loadError" class="lib-summary-bar">
      <text class="lib-total-text">共 {{ total }} 份资料</text>
      <view class="lib-summary-right">
        <text v-if="recentMonths > 0" class="lib-chip">近半年</text>
        <text v-if="activeDocType" class="lib-chip">{{ getDocTypeLabel(activeDocType) }}</text>
        <button v-if="hasFilterActive" class="btn-reset lib-clear-btn" @click="clearAllFilters">
          清除筛选
        </button>
      </view>
    </view>

    <!-- 列表滚动区 -->
    <scroll-view scroll-y class="lib-list-scroll" @scrolltolower="fetchDocs(false)">
      <PageState v-if="loading && list.length === 0" status="loading" message="正在加载健康资料..." />

      <PageState
        v-else-if="loadError && list.length === 0"
        status="error"
        message="健康资料加载失败，请重试"
        @retry="fetchDocs(true)"
      />

      <view v-else-if="list.length === 0" class="lib-empty-wrap">
        <PageState
          status="empty"
          :message="hasFilterActive ? '没有找到符合条件的健康资料' : '暂无健康资料，可点击上方 + 号上传'"
        />
        <button v-if="hasFilterActive" class="btn btn-soft lib-empty-btn" @click="clearAllFilters">
          清除筛选条件
        </button>
        <button v-else class="btn btn-primary lib-empty-btn" @click="goCreate">
          去上传资料
        </button>
      </view>

      <view v-else class="lib-card-list">
        <view
          v-for="item in list"
          :key="item.id"
          class="lib-card"
          @click="openDetail(item)"
        >
          <view class="lib-card-head">
            <text class="lib-card-title">{{ item.title }}</text>
            <button
              class="btn-reset lib-card-more"
              aria-label="更多操作"
              @click.stop="openActionMenu(item)"
            >
              <image class="more-dots-img" :src="ICON_MORE_DOTS" mode="aspectFit" />
            </button>
          </view>

          <view class="lib-card-meta">
            <text class="lib-card-type">{{ item.docTypeLabel || getDocTypeLabel(item.docType) }}</text>
            <text>{{ item.visitDate }}</text>
          </view>

          <view class="lib-card-info">
            <view class="lib-info-row">
              <text class="lib-info-label">日期</text>
              <text class="lib-info-val">{{ item.visitDate }}</text>
            </view>
            <view class="lib-info-row">
              <text class="lib-info-label">备注</text>
              <text class="lib-info-val">{{ item.remark || '暂无备注说明' }}</text>
            </view>
            <view class="lib-info-row">
              <text class="lib-info-label">文本</text>
              <text class="lib-info-val">{{ getOcrStatusLabel(item.ocrStatus) }}</text>
            </view>
          </view>

          <view class="lib-card-foot">
            <view class="lib-file-badge">
              <image class="doc-file-icon" :src="ICON_DOC_FILE" mode="aspectFit" />
              <text>{{ summarizeFiles(item.files) }}</text>
            </view>
            <view class="lib-view-btn">
              <text>查看详情</text>
              <image class="foot-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
            </view>
          </view>
        </view>

        <view class="lib-load-more">
          <button
            v-if="hasMore"
            class="btn-reset load-more-btn"
            :disabled="loadingMore"
            @click="fetchDocs(false)"
          >
            {{ loadingMore ? '正在加载...' : '点击加载更多' }}
          </button>
          <text v-else class="load-done-text">已加载全部 {{ total }} 份资料</text>
        </view>
      </view>

      <view class="safe-bottom-spacer" />
    </scroll-view>

    <!-- 底部操作菜单（查看详情 / 删除） -->
    <view v-if="actionTarget" class="sheet-mask" @click="closeActionMenu">
      <view class="action-sheet" @click.stop>
        <view class="action-sheet-group">
          <button class="btn-reset action-sheet-item" @click="openDetail(actionTarget)">
            查看详情
          </button>
          <button class="btn-reset action-sheet-item danger" @click="requestDeleteFromMenu">
            删除资料
          </button>
        </view>
        <button class="btn-reset action-sheet-cancel" @click="closeActionMenu">取消</button>
      </view>
    </view>

    <!-- 删除二次确认弹窗 -->
    <view v-if="pendingDeleteDoc" class="dialog-mask" @click="cancelDelete">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">确认删除</view>
          <view class="dialog-desc">
            删除「{{ pendingDeleteDoc.title }}」及其附件后无法恢复，确定继续吗？
          </view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" :disabled="deleting" @click="cancelDelete">取消</button>
          <button class="dialog-btn danger" :disabled="deleting" @click="confirmDelete">
            {{ deleting ? '删除中...' : '确定删除' }}
          </button>
        </view>
      </view>
    </view>

    <!-- 资料详情预览弹窗 -->
    <view v-if="detailDoc" class="dialog-mask" @click="closeDetail">
      <view class="dialog-box detail-dialog-box" @click.stop>
        <view class="dialog-body detail-dialog-body">
          <view class="dialog-title">{{ detailDoc.title }}</view>

          <view class="detail-meta-list">
            <view class="detail-meta-row">
              <text class="detail-meta-label">资料类型</text>
              <text class="detail-meta-val">{{ detailDoc.docTypeLabel || getDocTypeLabel(detailDoc.docType) }}</text>
            </view>
            <view class="detail-meta-row">
              <text class="detail-meta-label">就诊日期</text>
              <text class="detail-meta-val">{{ detailDoc.visitDate }}</text>
            </view>
            <view class="detail-meta-row">
              <text class="detail-meta-label">备注说明</text>
              <text class="detail-meta-val">{{ detailDoc.remark || '暂无备注' }}</text>
            </view>
          </view>

          <!-- 附件列表（走鉴权下载接口） -->
          <view class="detail-section-title">关联附件（{{ detailDoc.files.length }}）</view>
          <view class="detail-files-list">
            <view
              v-for="file in detailDoc.files"
              :key="file.fileId"
              class="detail-file-row"
              @click="handlePreviewFile(file)"
            >
              <view class="detail-file-info">
                <text class="detail-file-name">{{ file.fileName }}</text>
                <text class="detail-file-meta">
                  {{ file.fileType.toUpperCase() }} · {{ formatFileSize(file.fileSize) }}
                </text>
              </view>
              <text class="detail-file-action">
                {{ file.fileType === 'pdf' ? '打开' : '预览' }}
              </text>
            </view>
          </view>

          <!-- 文档正文与医疗合规区隔（PRD DOC-05） -->
          <view class="detail-section-header">
            <view class="detail-section-title-group">
              <text class="detail-section-title no-margin">文档提取文本</text>
              <text class="detail-ocr-badge" :class="`status-${detailDoc.ocrStatus.toLowerCase()}`">
                {{ getOcrStatusLabel(detailDoc.ocrStatus) }}
              </text>
            </view>
            <button
              v-if="detailDoc.ocrStatus === 'PENDING'"
              class="btn-reset detail-ocr-action-btn"
              :disabled="refreshingDetail"
              @click="handleRefreshDetail"
            >
              {{ refreshingDetail ? '刷新中...' : '刷新状态' }}
            </button>
            <button
              v-else
              class="btn-reset detail-ocr-action-btn"
              :disabled="reparsing"
              @click="handleReparseDetail"
            >
              {{ reparsing ? '提交中...' : '重新解析' }}
            </button>
          </view>
          <view class="detail-ocr-box">
            <text v-if="detailDoc.ocrText" class="detail-ocr-text">{{ detailDoc.ocrText }}</text>
            <text v-else class="detail-ocr-empty">
              {{ getOcrStatusLabel(detailDoc.ocrStatus) }}（仅保留原始资料元信息与附件）
            </text>
            <view class="detail-ocr-disclaimer">
              {{ detailDoc.ocrDisclaimer || '以上内容仅作个人资料辅助参考，不能替代医生面诊或诊断结论。' }}
            </view>
          </view>
        </view>

        <view class="dialog-actions">
          <button class="dialog-btn primary" @click="closeDetail">知道了</button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
/* 1:1 复刻 static/css/library-devices.css 健康资料库样式 */
.library-page {
  height: 100vh;
  background-color: var(--bg-page);
}

.nav-plus-btn {
  width: 32px;
  height: 32px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.nav-plus-img {
  width: 22px;
  height: 22px;
}

.ld-search-wrap {
  flex: none;
  background-color: var(--bg-card);
  padding: 8px 16px 10px;
}

.ld-search-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 36px;
  padding: 0 10px 0 12px;
  background-color: var(--bg-input);
  border-radius: 6px;
}

.search-icon {
  width: 15px;
  height: 15px;
  flex: none;
}

.search-input {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  color: var(--text-1);
}

.search-clear {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background-color: #DCDFE6;
  color: #FFFFFF;
  font-size: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: none;
}

.search-btn {
  padding: 4px 8px;
  font-size: 13px;
  color: var(--primary);
  font-weight: 500;
  flex: none;
}

/* 分类 Tabs + 筛选 */
.lib-tabs-bar {
  flex: none;
  position: relative;
  display: flex;
  align-items: center;
  height: 44px;
  padding: 0 12px;
  background-color: var(--bg-card);
  border-bottom: 1px solid var(--divider-color);
  z-index: 15;
}

.lib-tab {
  position: relative;
  flex: 1;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  color: var(--text-1);
  white-space: nowrap;

  &.active {
    color: var(--primary);
    font-weight: 500;
  }
}

.lib-tab-line {
  position: absolute;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  width: 20px;
  height: 3px;
  border-radius: 2px;
  background-color: var(--primary);
}

.lib-tab-divider {
  flex: none;
  width: 1px;
  height: 14px;
  background-color: var(--border-color);
  margin: 0 2px;
}

.lib-filter-btn {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 0 8px 0 10px;
  height: 100%;
  font-size: 14px;
  color: var(--text-2);
  white-space: nowrap;

  &.active {
    color: var(--primary);
    font-weight: 500;
  }
}

.filter-triangle {
  width: 10px;
  height: 6px;
}

.lib-filter-dropdown {
  position: absolute;
  top: 44px;
  right: 12px;
  width: 142px;
  background-color: var(--bg-card);
  border-radius: 8px;
  box-shadow: 0 6px 20px rgba(0, 0, 0, 0.12);
  border: 1px solid var(--divider-color);
  z-index: 35;
  overflow: hidden;
}

.lib-filter-opt {
  width: 100%;
  height: 40px;
  padding: 0 14px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  background-color: var(--bg-card);
  font-size: 13px;
  color: var(--text-1);
  text-align: left;

  &.active {
    color: var(--primary);
    font-weight: 500;
  }
}

.lib-filter-opt + .lib-filter-opt {
  border-top: 1px solid var(--divider-color);
}

.filter-check {
  font-size: 12px;
  color: var(--primary);
}

/* 总数提示条 */
.lib-summary-bar {
  flex: none;
  padding: 10px 16px 2px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.lib-total-text {
  font-size: 12px;
  color: var(--text-3);
}

.lib-summary-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.lib-chip {
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  background-color: var(--primary-light);
  color: var(--primary);
  font-size: 11px;
}

.lib-clear-btn {
  font-size: 12px;
  color: var(--primary);
}

/* 列表与卡片 */
.lib-list-scroll {
  flex: 1;
  min-height: 0;
  padding: 10px 16px 0;
}

.lib-empty-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.lib-empty-btn {
  width: 180px;
  height: 40px;
  font-size: 14px;
}

.lib-card {
  background-color: var(--bg-card);
  border-radius: 12px;
  padding: 16px;
  box-shadow: 0 2px 8px rgba(16, 24, 40, 0.04);
}

.lib-card + .lib-card {
  margin-top: 12px;
}

.lib-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.lib-card-title {
  flex: 1;
  min-width: 0;
  font-size: 16px;
  font-weight: 500;
  color: var(--text-1);
  line-height: 22px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lib-card-more {
  width: 28px;
  height: 24px;
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  flex: none;
}

.more-dots-img {
  width: 18px;
  height: 18px;
}

.lib-card-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 4px;
  font-size: 13px;
  color: var(--text-3);
}

.lib-card-type {
  color: var(--primary);
}

.lib-card-info {
  margin-top: 12px;
  padding: 10px 14px;
  background-color: #F7F8FA;
  border-radius: 8px;
}

.lib-info-row {
  display: flex;
  align-items: flex-start;
  font-size: 13px;
  line-height: 21px;
}

.lib-info-row + .lib-info-row {
  margin-top: 2px;
}

.lib-info-label {
  flex: none;
  width: 44px;
  color: var(--text-2);
}

.lib-info-val {
  flex: 1;
  min-width: 0;
  color: var(--text-3);
  word-break: break-all;
}

.lib-card-foot {
  margin-top: 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.lib-file-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-2);
}

.doc-file-icon {
  width: 16px;
  height: 16px;
}

.lib-view-btn {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 13px;
  color: var(--text-3);
}

.foot-arrow {
  width: 14px;
  height: 14px;
}

.lib-load-more {
  padding: 18px 0 8px;
  display: flex;
  justify-content: center;
}

.load-more-btn {
  font-size: 13px;
  color: var(--primary);
  padding: 6px 14px;
}

.load-done-text {
  font-size: 12px;
  color: var(--text-3);
}

/* 底部 ActionSheet */
.sheet-mask {
  position: fixed;
  top: 0;
  right: 0;
  bottom: 0;
  left: 0;
  background-color: rgba(0, 0, 0, 0.48);
  z-index: 900;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  padding: 12px;
}

/* #ifdef H5 */
@media (min-width: 451px) {
  .sheet-mask {
    max-width: 375px;
    left: 50%;
    transform: translateX(-50%);
  }
}
/* #endif */

.action-sheet {
  width: 100%;
  padding-bottom: env(safe-area-inset-bottom);
}

.action-sheet-group {
  background-color: var(--bg-card);
  border-radius: 12px;
  overflow: hidden;
}

.action-sheet-item {
  width: 100%;
  height: 50px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  color: var(--text-1);

  &.danger {
    color: var(--danger);
  }
}

.action-sheet-item + .action-sheet-item {
  border-top: 1px solid var(--divider-color);
}

.action-sheet-cancel {
  width: 100%;
  height: 50px;
  margin-top: 8px;
  background-color: var(--bg-card);
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  color: var(--text-2);
}

.dialog-btn.danger {
  color: var(--danger);
  font-weight: 500;
}

/* 资料详情弹窗 */
.detail-dialog-box {
  max-width: 332px;
}

.detail-dialog-body {
  text-align: left;
  max-height: 70vh;
  overflow-y: auto;
}

.detail-dialog-body .dialog-title {
  text-align: center;
  margin-bottom: 12px;
}

.detail-meta-list {
  background-color: #F7F8FA;
  border-radius: 8px;
  padding: 10px 12px;
}

.detail-meta-row {
  display: flex;
  gap: 8px;
  font-size: 13px;
  line-height: 20px;
}

.detail-meta-row + .detail-meta-row {
  margin-top: 4px;
}

.detail-meta-label {
  width: 58px;
  flex: none;
  color: var(--text-2);
}

.detail-meta-val {
  flex: 1;
  min-width: 0;
  color: var(--text-1);
  word-break: break-all;
}

.detail-section-title {
  margin-top: 14px;
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-1);

  &.no-margin {
    margin: 0;
  }
}

.detail-section-header {
  margin-top: 14px;
  margin-bottom: 8px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.detail-section-title-group {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.detail-ocr-badge {
  padding: 2px 6px;
  border-radius: 4px;
  font-size: 10px;
  background-color: #EBEEF5;
  color: var(--text-2);

  &.status-pending {
    background-color: #E8F3FF;
    color: var(--primary);
  }

  &.status-success {
    background-color: #E8FFEA;
    color: #00B42A;
  }

  &.status-failed {
    background-color: #FFECE8;
    color: var(--danger);
  }
}

.detail-ocr-action-btn {
  flex: none;
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  background-color: var(--primary-light);
  color: var(--primary);
  font-size: 12px;
  font-weight: 500;

  &[disabled] {
    opacity: 0.6;
  }
}

.detail-files-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.detail-file-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background-color: #F7F8FA;
}

.detail-file-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.detail-file-name {
  font-size: 13px;
  color: var(--text-1);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.detail-file-meta {
  font-size: 11px;
  color: var(--text-3);
}

.detail-file-action {
  flex: none;
  padding: 4px 10px;
  border-radius: var(--radius-pill);
  background-color: var(--primary-light);
  color: var(--primary);
  font-size: 12px;
  font-weight: 500;
}

.detail-ocr-box {
  padding: 10px 12px;
  border-radius: 8px;
  background-color: #F7F8FA;
}

.detail-ocr-text {
  display: block;
  font-size: 12px;
  color: var(--text-1);
  line-height: 1.55;
  white-space: pre-wrap;
  word-break: break-all;
}

.detail-ocr-empty {
  display: block;
  font-size: 12px;
  color: var(--text-3);
}

.detail-ocr-disclaimer {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px solid var(--divider-color);
  font-size: 11px;
  color: var(--warning);
  line-height: 1.45;
}
</style>
