<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import {
  addChronicDisease,
  deleteChronicDisease,
  getHealthArchive,
  updateChronicDisease,
} from '@/api/profile'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import type { ChronicDiseaseVO } from '@/types/profile'
import { ICON_ARROW_RIGHT_GRAY } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '慢性病史',
  },
})

const currentYear = new Date().getFullYear()
const yearOptions = Array.from({ length: currentYear - 1950 + 1 }, (_, idx) => 1950 + idx)

const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const saving = ref<boolean>(false)
const list = ref<ChronicDiseaseVO[]>([])
const swipedId = ref<number | null>(null)
const touchStartX = ref<number>(0)

// 视图切换：列表态 / 表单态
const viewMode = ref<'list' | 'form'>('list')
const editingId = ref<number | null>(null)
const formYear = ref<number>(currentYear)
const formDiseaseName = ref<string>('')
const formRemark = ref<string>('')

// 年份底部滚轮与删除二次确认弹窗
const showYearPicker = ref<boolean>(false)
const yearPickerIndex = ref<number[]>([yearOptions.length - 1])
const pendingDeleteItem = ref<ChronicDiseaseVO | null>(null)

const navTitle = computed(() => {
  if (viewMode.value === 'list') return '慢性病史'
  return editingId.value !== null ? '编辑' : '添加'
})

async function fetchChronicList(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    const res = await getHealthArchive()
    list.value = res.chronicDiseases
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void fetchChronicList()
})

function handleBack(): void {
  if (viewMode.value === 'form') {
    viewMode.value = 'list'
    editingId.value = null
    return
  }
  const pages = getCurrentPages()
  if (pages.length > 1) {
    uni.navigateBack()
  } else {
    uni.reLaunch({ url: '/pages-sub/profile/index' })
  }
}

function handleTouchStart(event: { touches: Array<{ clientX: number }> }): void {
  touchStartX.value = event.touches[0]?.clientX ?? 0
}

function handleTouchEnd(id: number, event: { changedTouches: Array<{ clientX: number }> }): void {
  const endX = event.changedTouches[0]?.clientX ?? touchStartX.value
  const deltaX = endX - touchStartX.value
  if (deltaX < -30) {
    swipedId.value = id
  } else if (deltaX > 30 && swipedId.value === id) {
    swipedId.value = null
  }
}

function handleTouchEndUnknown(id: number, event: unknown): void {
  const ev = event as { changedTouches?: Array<{ clientX: number }> }
  handleTouchEnd(id, { changedTouches: ev.changedTouches ?? [] })
}

function toggleSwipe(id: number): void {
  swipedId.value = swipedId.value === id ? null : id
}

function openCreateForm(): void {
  swipedId.value = null
  editingId.value = null
  formYear.value = currentYear
  formDiseaseName.value = ''
  formRemark.value = ''
  viewMode.value = 'form'
}

function openEditForm(item: ChronicDiseaseVO): void {
  swipedId.value = null
  editingId.value = item.id
  formYear.value = item.diagnosedYear
  formDiseaseName.value = item.diseaseName
  formRemark.value = item.remark || ''
  viewMode.value = 'form'
}

function openYearPicker(): void {
  const idx = yearOptions.indexOf(formYear.value)
  yearPickerIndex.value = [idx >= 0 ? idx : yearOptions.length - 1]
  showYearPicker.value = true
}

function handleYearPickerChange(event: { detail: { value: number[] } }): void {
  yearPickerIndex.value = event.detail.value
}

function confirmYearPicker(): void {
  const idx = yearPickerIndex.value[0] ?? yearOptions.length - 1
  formYear.value = yearOptions[idx] ?? currentYear
  showYearPicker.value = false
}

function requestDelete(item: ChronicDiseaseVO): void {
  if (saving.value) return
  pendingDeleteItem.value = item
}

function cancelDelete(): void {
  pendingDeleteItem.value = null
}

async function confirmDelete(): Promise<void> {
  const target = pendingDeleteItem.value
  if (!target || saving.value) return
  saving.value = true
  try {
    await deleteChronicDisease(target.id)
    list.value = list.value.filter((item) => item.id !== target.id)
    swipedId.value = null
    pendingDeleteItem.value = null
    uni.showToast({ title: '已删除', icon: 'success' })
  } catch {
    // 错误提示由 http.ts 统一弹出
  } finally {
    saving.value = false
  }
}

async function submitForm(): Promise<void> {
  if (saving.value) return
  const rawName = formDiseaseName.value.trim()
  const remark = formRemark.value.trim()
  if (!rawName) {
    uni.showToast({ title: '请输入病史名', icon: 'none' })
    return
  }

  saving.value = true
  try {
    if (editingId.value !== null) {
      const updated = await updateChronicDisease(editingId.value, {
        diseaseName: rawName,
        diagnosedYear: formYear.value,
        remark,
      })
      const idx = list.value.findIndex((item) => item.id === editingId.value)
      if (idx >= 0) {
        list.value[idx] = updated
      }
      viewMode.value = 'list'
      editingId.value = null
      uni.showToast({ title: '保存成功', icon: 'success' })
      return
    }

    // 支持按“、”或逗号拆分为多条记录保存（兼容原型 31 提示文案）
    const parts = rawName
      .split(/[、,，]+/)
      .map((s) => s.trim())
      .filter(Boolean)
    if (parts.length === 0) {
      uni.showToast({ title: '请输入有效的病史名', icon: 'none' })
      return
    }

    for (const part of parts) {
      const created = await addChronicDisease({
        diseaseName: part,
        diagnosedYear: formYear.value,
        remark,
      })
      list.value.unshift(created)
    }
    viewMode.value = 'list'
    uni.showToast({ title: '添加成功', icon: 'success' })
  } catch {
    // 错误提示由 http.ts 统一弹出
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <view class="page-shell chronic-page">
    <!-- 在表单态拦截返回动作，优先回到列表态 -->
    <AppNavBar :title="navTitle">
      <template #left>
        <button class="btn-reset nav-back-btn" aria-label="返回" @click="handleBack">
          <text class="nav-back-arrow">‹</text>
        </button>
      </template>
    </AppNavBar>

    <!-- 视图1：慢性病史列表（1:1 复刻原型 29 / 30） -->
    <scroll-view v-if="viewMode === 'list'" scroll-y class="chronic-scroll" @click="swipedId = null">
      <PageState v-if="loading" status="loading" message="正在加载慢性病史..." />
      <PageState
        v-else-if="loadError"
        status="error"
        message="慢性病史加载失败，请重试"
        @retry="fetchChronicList"
      />
      <PageState
        v-else-if="list.length === 0"
        status="empty"
        message="暂无慢性病史，点击下方按钮添加"
      />
      <view v-else class="chronic-list-wrap">
        <view
          v-for="item in list"
          :key="item.id"
          class="chronic-swipe-item"
          :class="{ swiped: swipedId === item.id }"
          @touchstart="handleTouchStart"
          @touchend="handleTouchEndUnknown(item.id, $event)"
        >
          <view class="chronic-swipe-actions">
            <button
              class="btn-reset chronic-action-btn edit"
              @click.stop="openEditForm(item)"
            >
              编辑
            </button>
            <button
              class="btn-reset chronic-action-btn delete"
              @click.stop="requestDelete(item)"
            >
              删除
            </button>
          </view>

          <view class="chronic-swipe-content" @click.stop="toggleSwipe(item.id)">
            <view class="chronic-main-row">
              <text class="chronic-row-year">{{ item.diagnosedYear }}年</text>
              <text class="chronic-row-name">{{ item.diseaseName }}</text>
            </view>
            <text v-if="item.remark" class="chronic-row-remark">{{ item.remark }}</text>
          </view>
        </view>
      </view>
    </scroll-view>

    <!-- 视图2：添加 / 编辑慢性病史表单（1:1 复刻原型 31） -->
    <scroll-view v-else scroll-y class="chronic-form-wrap">
      <view class="chronic-time-row" @click="openYearPicker">
        <text class="chronic-time-label">选择时间</text>
        <view class="chronic-time-right">
          <text>{{ formYear }}年</text>
          <image class="chronic-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
        </view>
      </view>

      <view class="chronic-textarea-card">
        <textarea
          v-model="formDiseaseName"
          class="chronic-textarea"
          :maxlength="100"
          :placeholder="editingId !== null ? '请输入慢性病名称' : '请输入病史名，多个病史用“、”分开'"
        />
        <view class="chronic-char-count">{{ formDiseaseName.length }}/100</view>
      </view>

      <view class="chronic-remark-card">
        <view class="chronic-remark-label">补充说明（选填）</view>
        <textarea
          v-model="formRemark"
          class="chronic-remark-input"
          :maxlength="200"
          placeholder="可记录用药控制情况或就诊医院备注"
        />
        <view class="chronic-char-count">{{ formRemark.length }}/200</view>
      </view>
    </scroll-view>

    <!-- 底部操作按钮 -->
    <view v-if="viewMode === 'list'" class="chronic-footer">
      <button class="btn btn-primary" @click="openCreateForm">+ 添加</button>
    </view>
    <view v-else class="chronic-footer">
      <button class="btn btn-primary" :disabled="saving" @click="submitForm">
        {{ saving ? '保存中...' : '确定' }}
      </button>
    </view>

    <!-- 年份底部滚轮选择器 -->
    <view v-if="showYearPicker" class="picker-mask" @click="showYearPicker = false">
      <view class="profile-picker-sheet" @click.stop>
        <view class="profile-picker-header">
          <button class="btn-reset profile-picker-btn" @click="showYearPicker = false">取消</button>
          <text class="profile-picker-title">选择时间</text>
          <button class="btn-reset profile-picker-btn" @click="confirmYearPicker">确定</button>
        </view>
        <picker-view
          class="profile-picker-view"
          indicator-style="height: 44px;"
          :value="yearPickerIndex"
          @change="handleYearPickerChange"
        >
          <picker-view-column>
            <view v-for="y in yearOptions" :key="y" class="profile-picker-item">
              {{ y }}年
            </view>
          </picker-view-column>
        </picker-view>
      </view>
    </view>

    <!-- 删除二次确认弹窗 -->
    <view v-if="pendingDeleteItem" class="dialog-mask" @click="cancelDelete">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">删除提示</view>
          <view class="dialog-desc">
            确定要删除“{{ pendingDeleteItem.diseaseName }}”吗？
          </view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="cancelDelete">取消</button>
          <button class="dialog-btn primary" :disabled="saving" @click="confirmDelete">
            {{ saving ? '删除中...' : '确定' }}
          </button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
/* 1:1 复刻 static/css/profile.css 慢性病史样式 */
.chronic-page {
  height: 100vh;
  background-color: var(--bg-page);
}

.nav-back-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 2px 6px;
}

.nav-back-arrow {
  font-size: 28px;
  line-height: 1;
  color: var(--text-1);
}

.chronic-scroll,
.chronic-form-wrap {
  flex: 1;
  min-height: 0;
}

.chronic-list-wrap {
  padding-top: 8px;
}

.chronic-swipe-item {
  position: relative;
  min-height: 54px;
  background-color: var(--bg-card);
  overflow: hidden;
  border-bottom: 1px solid var(--divider-color);
}

.chronic-swipe-actions {
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  width: 128px;
  display: flex;
  z-index: 1;
}

.chronic-action-btn {
  flex: 1;
  color: #FFFFFF;
  font-size: 15px;
  display: flex;
  align-items: center;
  justify-content: center;

  &.edit {
    background-color: #A9AEB8;
  }

  &.delete {
    background-color: var(--danger);
  }
}

.chronic-swipe-content {
  position: relative;
  z-index: 2;
  min-height: 54px;
  padding: 12px 16px;
  background-color: var(--bg-card);
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 4px;
  transition: transform 0.22s ease;
}

.chronic-swipe-item.swiped .chronic-swipe-content {
  transform: translateX(-128px);
}

.chronic-main-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.chronic-row-year,
.chronic-row-name {
  font-size: 15px;
  color: var(--text-1);
}

.chronic-row-name {
  text-align: right;
  word-break: break-all;
}

.chronic-row-remark {
  font-size: 12px;
  color: var(--text-3);
  line-height: 1.4;
}

/* 表单态 */
.chronic-time-row {
  margin-top: 8px;
  height: 52px;
  padding: 0 16px;
  background-color: var(--bg-card);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.chronic-time-label {
  font-size: 15px;
  color: var(--text-1);
}

.chronic-time-right {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  color: var(--text-3);
}

.chronic-arrow {
  width: 16px;
  height: 16px;
}

.chronic-textarea-card,
.chronic-remark-card {
  margin-top: 10px;
  background-color: var(--bg-card);
  padding: 14px 16px 12px;
  display: flex;
  flex-direction: column;
}

.chronic-textarea {
  width: 100%;
  height: 92px;
  font-size: 15px;
  line-height: 22px;
  color: var(--text-1);
}

.chronic-remark-label {
  font-size: 13px;
  color: var(--text-3);
  margin-bottom: 8px;
}

.chronic-remark-input {
  width: 100%;
  height: 68px;
  font-size: 14px;
  line-height: 20px;
  color: var(--text-1);
}

.chronic-char-count {
  text-align: right;
  font-size: 13px;
  color: var(--text-3);
  margin-top: 6px;
}

.chronic-footer {
  flex: none;
  padding: 10px 16px calc(12px + env(safe-area-inset-bottom));
}

/* 年份底部滚轮选择器 */
.picker-mask {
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
}

/* #ifdef H5 */
@media (min-width: 451px) {
  .picker-mask {
    max-width: 375px;
    left: 50%;
    transform: translateX(-50%);
  }
}
/* #endif */

.profile-picker-sheet {
  width: 100%;
  background-color: var(--bg-card);
  padding-bottom: env(safe-area-inset-bottom);
}

.profile-picker-header {
  height: 48px;
  padding: 0 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid var(--divider-color);
}

.profile-picker-btn {
  font-size: 16px;
  color: var(--primary);
  padding: 6px 4px;
}

.profile-picker-title {
  font-size: 15px;
  font-weight: 500;
  color: var(--text-1);
}

.profile-picker-view {
  width: 100%;
  height: 216px;
}

.profile-picker-item {
  height: 44px;
  line-height: 44px;
  text-align: center;
  font-size: 16px;
  color: var(--text-1);
}
</style>
