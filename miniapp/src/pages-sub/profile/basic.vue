<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { getHealthArchive, updateBasicInfo } from '@/api/profile'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import type { BasicInfoVO, BloodTypeCode, GenderCode, UpdateBasicInfoRequest } from '@/types/profile'
import { formatBloodType, formatGender, formatHeight, formatWeight } from '@/types/profile'
import { ICON_ARROW_RIGHT_GRAY } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '基本信息',
  },
})

type PickerField = 'gender' | 'bloodType' | 'heightCm'
type DialogField = 'realName' | 'weightKg'

const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const saving = ref<boolean>(false)
const basicInfo = ref<BasicInfoVO>({
  realName: '',
  gender: 'UNKNOWN',
  bloodType: 'UNKNOWN',
  heightCm: null,
  weightKg: null,
  aiReadAuthorized: false,
})

// 底部滚轮选择器状态
const activePicker = ref<PickerField | null>(null)
const pickerTitle = ref<string>('')
const pickerOptions = ref<string[]>([])
const pickerIndex = ref<number[]>([0])

// 中央输入弹窗状态
const activeDialog = ref<DialogField | null>(null)
const dialogTitle = ref<string>('')
const dialogPlaceholder = ref<string>('')
const dialogDraft = ref<string>('')

const genderChoices: Array<{ code: GenderCode; label: string }> = [
  { code: 'MALE', label: '男' },
  { code: 'FEMALE', label: '女' },
]

const bloodChoices: Array<{ code: BloodTypeCode; label: string }> = [
  { code: 'A', label: 'A型' },
  { code: 'B', label: 'B型' },
  { code: 'AB', label: 'AB型' },
  { code: 'O', label: 'O型' },
]

const heightNumbers = Array.from({ length: 121 }, (_, idx) => 100 + idx)

const basicRows = computed(() => [
  { key: 'realName' as const, label: '姓名', value: basicInfo.value.realName || '未填写', empty: !basicInfo.value.realName },
  { key: 'gender' as const, label: '性别', value: formatGender(basicInfo.value.gender), empty: basicInfo.value.gender === 'UNKNOWN' },
  { key: 'bloodType' as const, label: '血型', value: formatBloodType(basicInfo.value.bloodType), empty: basicInfo.value.bloodType === 'UNKNOWN' },
  { key: 'heightCm' as const, label: '身高', value: formatHeight(basicInfo.value.heightCm), empty: basicInfo.value.heightCm === null },
  { key: 'weightKg' as const, label: '体重', value: formatWeight(basicInfo.value.weightKg), empty: basicInfo.value.weightKg === null },
])

async function fetchBasicInfo(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    const res = await getHealthArchive()
    basicInfo.value = res.basicInfo
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void fetchBasicInfo()
})

function handleRowClick(key: PickerField | DialogField): void {
  if (saving.value) return
  if (key === 'realName') {
    activeDialog.value = 'realName'
    dialogTitle.value = '姓名'
    dialogPlaceholder.value = '请输入真实姓名'
    dialogDraft.value = basicInfo.value.realName || ''
    return
  }
  if (key === 'weightKg') {
    activeDialog.value = 'weightKg'
    dialogTitle.value = '体重 (kg)'
    dialogPlaceholder.value = '请输入体重数值，如 65.5'
    dialogDraft.value = basicInfo.value.weightKg !== null ? String(basicInfo.value.weightKg) : ''
    return
  }
  if (key === 'gender') {
    activePicker.value = 'gender'
    pickerTitle.value = '选择性别'
    pickerOptions.value = genderChoices.map((g) => g.label)
    const idx = genderChoices.findIndex((g) => g.code === basicInfo.value.gender)
    pickerIndex.value = [idx >= 0 ? idx : 0]
    return
  }
  if (key === 'bloodType') {
    activePicker.value = 'bloodType'
    pickerTitle.value = '选择血型'
    pickerOptions.value = bloodChoices.map((b) => b.label)
    const idx = bloodChoices.findIndex((b) => b.code === basicInfo.value.bloodType)
    pickerIndex.value = [idx >= 0 ? idx : 0]
    return
  }
  if (key === 'heightCm') {
    activePicker.value = 'heightCm'
    pickerTitle.value = '选择身高'
    pickerOptions.value = heightNumbers.map((h) => `${h}cm`)
    const currentHeight = basicInfo.value.heightCm !== null ? Math.round(basicInfo.value.heightCm) : 170
    const idx = heightNumbers.indexOf(currentHeight)
    pickerIndex.value = [idx >= 0 ? idx : 70]
  }
}

function handlePickerChange(event: { detail: { value: number[] } }): void {
  pickerIndex.value = event.detail.value
}

function closePicker(): void {
  activePicker.value = null
}

function closeDialog(): void {
  activeDialog.value = null
}

async function saveBasicPatch(payload: UpdateBasicInfoRequest, successText: string): Promise<boolean> {
  if (saving.value) return false
  saving.value = true
  try {
    basicInfo.value = await updateBasicInfo(payload)
    uni.showToast({ title: successText, icon: 'success' })
    return true
  } catch {
    return false
  } finally {
    saving.value = false
  }
}

async function confirmPicker(): Promise<void> {
  const field = activePicker.value
  if (!field || saving.value) return
  const idx = pickerIndex.value[0] ?? 0
  if (field === 'gender') {
    const selected = genderChoices[idx] ?? genderChoices[0]
    const ok = await saveBasicPatch({ gender: selected.code }, '性别已更新')
    if (ok) closePicker()
    return
  }
  if (field === 'bloodType') {
    const selected = bloodChoices[idx] ?? bloodChoices[0]
    const ok = await saveBasicPatch({ bloodType: selected.code }, '血型已更新')
    if (ok) closePicker()
    return
  }
  if (field === 'heightCm') {
    const selectedHeight = heightNumbers[idx] ?? 170
    const ok = await saveBasicPatch({ heightCm: selectedHeight }, '身高已更新')
    if (ok) closePicker()
  }
}

async function confirmDialog(): Promise<void> {
  const field = activeDialog.value
  if (!field || saving.value) return
  const trimmed = dialogDraft.value.trim()
  if (field === 'realName') {
    if (!trimmed) {
      uni.showToast({ title: '请输入姓名', icon: 'none' })
      return
    }
    if (trimmed.length > 20) {
      uni.showToast({ title: '姓名最多输入 20 个字符', icon: 'none' })
      return
    }
    const ok = await saveBasicPatch({ realName: trimmed }, '姓名已更新')
    if (ok) closeDialog()
    return
  }
  if (field === 'weightKg') {
    const clean = trimmed.replace(/kg$/i, '').trim()
    if (!/^\d+(\.\d{1})?$/.test(clean)) {
      uni.showToast({ title: '请输入有效体重（最多 1 位小数）', icon: 'none' })
      return
    }
    const num = Number(clean)
    if (Number.isNaN(num) || num < 20 || num > 250) {
      uni.showToast({ title: '体重范围应在 20 至 250 kg 之间', icon: 'none' })
      return
    }
    const ok = await saveBasicPatch({ weightKg: num }, '体重已更新')
    if (ok) closeDialog()
  }
}
</script>

<template>
  <view class="page-shell basic-page">
    <AppNavBar title="基本信息" :show-back="true" />

    <scroll-view scroll-y class="basic-scroll">
      <PageState v-if="loading" status="loading" message="正在读取基本信息..." />
      <PageState
        v-else-if="loadError"
        status="error"
        message="加载基本信息失败，请重试"
        @retry="fetchBasicInfo"
      />
      <view v-else class="basic-body">
        <view class="basic-list-card">
          <button
            v-for="row in basicRows"
            :key="row.key"
            class="btn-reset basic-row"
            @click="handleRowClick(row.key)"
          >
            <text class="basic-row-label">{{ row.label }}</text>
            <view class="basic-row-right">
              <text class="basic-row-val" :class="{ empty: row.empty }">{{ row.value }}</text>
              <image class="basic-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
            </view>
          </button>
        </view>
      </view>
    </scroll-view>

    <!-- 底部滚轮选择器（性别 / 血型 / 身高，1:1 复刻原型 24） -->
    <view v-if="activePicker" class="picker-mask" @click="closePicker">
      <view class="profile-picker-sheet" @click.stop>
        <view class="profile-picker-header">
          <button class="btn-reset profile-picker-btn" @click="closePicker">取消</button>
          <text class="profile-picker-title">{{ pickerTitle }}</text>
          <button class="btn-reset profile-picker-btn" :disabled="saving" @click="confirmPicker">
            {{ saving ? '保存中' : '确定' }}
          </button>
        </view>
        <picker-view
          class="profile-picker-view"
          indicator-style="height: 44px;"
          :value="pickerIndex"
          @change="handlePickerChange"
        >
          <picker-view-column>
            <view v-for="opt in pickerOptions" :key="opt" class="profile-picker-item">
              {{ opt }}
            </view>
          </picker-view-column>
        </picker-view>
      </view>
    </view>

    <!-- 中央输入弹窗（姓名 / 体重，1:1 复刻原型 25/28） -->
    <view v-if="activeDialog" class="dialog-mask" @click="closeDialog">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">{{ dialogTitle }}</view>
          <view class="dialog-input-wrap">
            <input
              v-model="dialogDraft"
              class="dialog-input"
              :type="activeDialog === 'weightKg' ? 'digit' : 'text'"
              :maxlength="activeDialog === 'weightKg' ? 6 : 20"
              :placeholder="dialogPlaceholder"
              @confirm="confirmDialog"
            />
          </view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="closeDialog">取消</button>
          <button class="dialog-btn primary" :disabled="saving" @click="confirmDialog">
            {{ saving ? '保存中...' : '确定' }}
          </button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
/* 1:1 复刻 static/css/profile.css 基本信息页样式 */
.basic-page {
  height: 100vh;
  background-color: var(--bg-page);
}

.basic-scroll {
  flex: 1;
  min-height: 0;
}

.basic-body {
  padding: 12px;
}

.basic-list-card {
  background-color: var(--bg-card);
  border-radius: var(--radius-md);
  overflow: hidden;
}

.basic-row {
  height: 56px;
  padding: 0 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  background-color: var(--bg-card);
  text-align: left;
}

.basic-row + .basic-row {
  border-top: 1px solid var(--divider-color);
}

.basic-row-label {
  font-size: 15px;
  color: var(--text-1);
}

.basic-row-right {
  display: flex;
  align-items: center;
  gap: 6px;
}

.basic-row-val {
  font-size: 15px;
  color: var(--text-3);

  &.empty {
    color: var(--text-4);
  }
}

.basic-arrow {
  width: 16px;
  height: 16px;
}

/* 底部滚轮遮罩 */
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
  background-color: var(--bg-card);
}

.profile-picker-item {
  height: 44px;
  line-height: 44px;
  text-align: center;
  font-size: 16px;
  color: var(--text-1);
}

/* 中央输入弹窗输入框 */
.dialog-input-wrap {
  margin-top: 12px;
  height: 40px;
  padding: 0 12px;
  background-color: var(--bg-input);
  border-radius: var(--radius-xs);
  display: flex;
  align-items: center;
}

.dialog-input {
  width: 100%;
  font-size: 15px;
  color: var(--text-1);
  text-align: left;
}
</style>
