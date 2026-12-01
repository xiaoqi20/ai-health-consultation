<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import {
  addFamilyHistory,
  deleteFamilyHistory,
  getHealthArchive,
  updateFamilyHistory,
} from '@/api/profile'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import type { FamilyHistoryVO, FamilyRelationCode } from '@/types/profile'
import { FAMILY_RELATION_OPTIONS, formatRelation } from '@/types/profile'
import { ICON_ARROW_RIGHT_GRAY } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '家族病史',
  },
})

const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const saving = ref<boolean>(false)
const list = ref<FamilyHistoryVO[]>([])
const swipedId = ref<number | null>(null)
const touchStartX = ref<number>(0)

// 视图切换：列表态 / 表单态
const viewMode = ref<'list' | 'form'>('list')
const editingId = ref<number | null>(null)
const formRelation = ref<FamilyRelationCode>('FATHER')
const formDiseaseName = ref<string>('')
const formNote = ref<string>('')

// 成员关系选择器与删除确认弹窗
const showRelationPicker = ref<boolean>(false)
const relationPickerIndex = ref<number[]>([0])
const pendingDeleteItem = ref<FamilyHistoryVO | null>(null)

const navTitle = computed(() => {
  if (viewMode.value === 'list') return '家族病史'
  return editingId.value !== null ? '编辑家族病史' : '添加家族病史'
})

async function fetchFamilyList(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    const res = await getHealthArchive()
    list.value = res.familyHistories
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void fetchFamilyList()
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
  formRelation.value = 'FATHER'
  formDiseaseName.value = ''
  formNote.value = ''
  viewMode.value = 'form'
}

function openEditForm(item: FamilyHistoryVO): void {
  swipedId.value = null
  editingId.value = item.id
  formRelation.value = item.relation
  formDiseaseName.value = item.diseaseName
  formNote.value = item.note || ''
  viewMode.value = 'form'
}

function openRelationPicker(): void {
  const idx = FAMILY_RELATION_OPTIONS.findIndex((opt) => opt.code === formRelation.value)
  relationPickerIndex.value = [idx >= 0 ? idx : 0]
  showRelationPicker.value = true
}

function handleRelationPickerChange(event: { detail: { value: number[] } }): void {
  relationPickerIndex.value = event.detail.value
}

function confirmRelationPicker(): void {
  const idx = relationPickerIndex.value[0] ?? 0
  const selected = FAMILY_RELATION_OPTIONS[idx] ?? FAMILY_RELATION_OPTIONS[0]
  formRelation.value = selected.code
  showRelationPicker.value = false
}

function requestDelete(item: FamilyHistoryVO): void {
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
    await deleteFamilyHistory(target.id)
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
  const diseaseName = formDiseaseName.value.trim()
  const note = formNote.value.trim()
  if (!diseaseName) {
    uni.showToast({ title: '请输入家族病史名称', icon: 'none' })
    return
  }

  saving.value = true
  try {
    if (editingId.value !== null) {
      const updated = await updateFamilyHistory(editingId.value, {
        relation: formRelation.value,
        diseaseName,
        note,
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

    const created = await addFamilyHistory({
      relation: formRelation.value,
      diseaseName,
      note,
    })
    list.value.unshift(created)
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
  <view class="page-shell family-page">
    <AppNavBar :title="navTitle">
      <template #left>
        <button class="btn-reset nav-back-btn" aria-label="返回" @click="handleBack">
          <text class="nav-back-arrow">‹</text>
        </button>
      </template>
    </AppNavBar>

    <!-- 视图1：家族病史列表 -->
    <scroll-view v-if="viewMode === 'list'" scroll-y class="family-scroll" @click="swipedId = null">
      <view class="family-scope-tip">
        家族病史仅限您本人健康管理与问诊参考使用，当前不支持跨账户或家庭成员档案共享。
      </view>

      <PageState v-if="loading" status="loading" message="正在加载家族病史..." />
      <PageState
        v-else-if="loadError"
        status="error"
        message="家族病史加载失败，请重试"
        @retry="fetchFamilyList"
      />
      <PageState
        v-else-if="list.length === 0"
        status="empty"
        message="暂无家族病史，点击下方按钮添加"
      />
      <view v-else class="family-list-wrap">
        <view
          v-for="item in list"
          :key="item.id"
          class="family-swipe-item"
          :class="{ swiped: swipedId === item.id }"
          @touchstart="handleTouchStart"
          @touchend="handleTouchEndUnknown(item.id, $event)"
        >
          <view class="family-swipe-actions">
            <button
              class="btn-reset family-action-btn edit"
              @click.stop="openEditForm(item)"
            >
              编辑
            </button>
            <button
              class="btn-reset family-action-btn delete"
              @click.stop="requestDelete(item)"
            >
              删除
            </button>
          </view>

          <view class="family-swipe-content" @click.stop="toggleSwipe(item.id)">
            <view class="family-main-row">
              <text class="tag tag-blue family-rel-tag">{{ formatRelation(item.relation) }}</text>
              <text class="family-disease-name">{{ item.diseaseName }}</text>
            </view>
            <text v-if="item.note" class="family-note-text">{{ item.note }}</text>
          </view>
        </view>
      </view>
    </scroll-view>

    <!-- 视图2：添加 / 编辑家族病史表单 -->
    <scroll-view v-else scroll-y class="family-form-wrap">
      <view class="family-relation-row" @click="openRelationPicker">
        <text class="family-relation-label">成员关系</text>
        <view class="family-relation-right">
          <text>{{ formatRelation(formRelation) }}</text>
          <image class="family-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
        </view>
      </view>

      <view class="family-textarea-card">
        <textarea
          v-model="formDiseaseName"
          class="family-textarea"
          :maxlength="100"
          placeholder="请输入家族病史名称，如 高血压、糖尿病"
        />
        <view class="family-char-count">{{ formDiseaseName.length }}/100</view>
      </view>

      <view class="family-note-card">
        <view class="family-note-label">补充说明（选填）</view>
        <textarea
          v-model="formNote"
          class="family-note-input"
          :maxlength="200"
          placeholder="可补充发病年龄或就诊说明"
        />
        <view class="family-char-count">{{ formNote.length }}/200</view>
      </view>
    </scroll-view>

    <!-- 底部操作按钮 -->
    <view v-if="viewMode === 'list'" class="family-footer">
      <button class="btn btn-primary" @click="openCreateForm">+ 添加</button>
    </view>
    <view v-else class="family-footer">
      <button class="btn btn-primary" :disabled="saving" @click="submitForm">
        {{ saving ? '保存中...' : '确定' }}
      </button>
    </view>

    <!-- 家庭成员关系滚轮选择器 -->
    <view v-if="showRelationPicker" class="picker-mask" @click="showRelationPicker = false">
      <view class="profile-picker-sheet" @click.stop>
        <view class="profile-picker-header">
          <button class="btn-reset profile-picker-btn" @click="showRelationPicker = false">取消</button>
          <text class="profile-picker-title">选择成员关系</text>
          <button class="btn-reset profile-picker-btn" @click="confirmRelationPicker">确定</button>
        </view>
        <picker-view
          class="profile-picker-view"
          indicator-style="height: 44px;"
          :value="relationPickerIndex"
          @change="handleRelationPickerChange"
        >
          <picker-view-column>
            <view
              v-for="opt in FAMILY_RELATION_OPTIONS"
              :key="opt.code"
              class="profile-picker-item"
            >
              {{ opt.label }}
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
            确定要删除“{{ formatRelation(pendingDeleteItem.relation) }} - {{ pendingDeleteItem.diseaseName }}”吗？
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
.family-page {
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

.family-scroll,
.family-form-wrap {
  flex: 1;
  min-height: 0;
}

.family-scope-tip {
  margin: 10px 12px 0;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  background-color: var(--primary-lighter);
  color: var(--text-2);
  font-size: 12px;
  line-height: 1.5;
}

.family-list-wrap {
  padding-top: 8px;
}

.family-swipe-item {
  position: relative;
  min-height: 58px;
  background-color: var(--bg-card);
  overflow: hidden;
  border-bottom: 1px solid var(--divider-color);
}

.family-swipe-actions {
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  width: 128px;
  display: flex;
  z-index: 1;
}

.family-action-btn {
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

.family-swipe-content {
  position: relative;
  z-index: 2;
  min-height: 58px;
  padding: 12px 16px;
  background-color: var(--bg-card);
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 6px;
  transition: transform 0.22s ease;
}

.family-swipe-item.swiped .family-swipe-content {
  transform: translateX(-128px);
}

.family-main-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.family-rel-tag {
  flex-shrink: 0;
}

.family-disease-name {
  font-size: 15px;
  color: var(--text-1);
  text-align: right;
  word-break: break-all;
}

.family-note-text {
  font-size: 12px;
  color: var(--text-3);
  line-height: 1.4;
}

.family-relation-row {
  margin-top: 8px;
  height: 52px;
  padding: 0 16px;
  background-color: var(--bg-card);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.family-relation-label {
  font-size: 15px;
  color: var(--text-1);
}

.family-relation-right {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  color: var(--text-3);
}

.family-arrow {
  width: 16px;
  height: 16px;
}

.family-textarea-card,
.family-note-card {
  margin-top: 10px;
  background-color: var(--bg-card);
  padding: 14px 16px 12px;
  display: flex;
  flex-direction: column;
}

.family-textarea {
  width: 100%;
  height: 92px;
  font-size: 15px;
  line-height: 22px;
  color: var(--text-1);
}

.family-note-label {
  font-size: 13px;
  color: var(--text-3);
  margin-bottom: 8px;
}

.family-note-input {
  width: 100%;
  height: 68px;
  font-size: 14px;
  line-height: 20px;
  color: var(--text-1);
}

.family-char-count {
  text-align: right;
  font-size: 13px;
  color: var(--text-3);
  margin-top: 6px;
}

.family-footer {
  flex: none;
  padding: 10px 16px calc(12px + env(safe-area-inset-bottom));
}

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
