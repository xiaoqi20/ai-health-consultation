<script setup lang="ts">
import { onLoad } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import {
  createMedicationPlan,
  deleteMedicationPlan,
  getMedicationDetail,
  updateMedicationPlan,
} from '@/api/medication'
import AppNavBar from '@/components/AppNavBar.vue'
import DisclaimerBar from '@/components/DisclaimerBar.vue'
import PageState from '@/components/PageState.vue'
import type {
  MedicationFreqType,
  MedicationFreqUnit,
  MedicationPlanStatus,
  SaveMedicationPlanRequest,
} from '@/types/medication'
import { formatTodayDate } from '@/types/medication'
import { ICON_ARROW_RIGHT_GRAY } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '添加用药',
  },
})

interface PeriodPreset {
  label: string
  defaultTime: string
}

interface RemindTimeItem {
  id: number
  time: string
  period?: string
}

/** 常见服药时段及其默认推荐时间点（多选时自动联动生成对应提醒） */
const PERIOD_PRESETS: readonly PeriodPreset[] = [
  { label: '早餐前', defaultTime: '07:30' },
  { label: '早餐后', defaultTime: '08:30' },
  { label: '午餐前', defaultTime: '11:30' },
  { label: '午餐后', defaultTime: '12:30' },
  { label: '晚餐前', defaultTime: '17:30' },
  { label: '晚餐后', defaultTime: '18:30' },
  { label: '睡前', defaultTime: '22:00' },
]

const PERIOD_LABEL_SET = new Set<string>(PERIOD_PRESETS.map((item) => item.label))

const FREQ_OPTIONS: Array<{ value: MedicationFreqType; label: string }> = [
  { value: 'DAILY', label: '每天' },
  { value: 'WEEKLY', label: '每周' },
  { value: 'MONTHLY', label: '每月' },
  { value: 'CUSTOM', label: '自定义' },
]

const UNIT_OPTIONS: Array<{ value: MedicationFreqUnit; label: string }> = [
  { value: 'DAY', label: '天' },
  { value: 'WEEK', label: '周' },
  { value: 'MONTH', label: '月' },
]

const planId = ref<number | null>(null)
const isEditMode = computed<boolean>(() => planId.value !== null)
const pageLoading = ref<boolean>(false)
const loadError = ref<boolean>(false)
const submitting = ref<boolean>(false)

let nextTimeRowId = 2
const drugName = ref<string>('')
const startDate = ref<string>(formatTodayDate())
const endDate = ref<string>('')
const dosage = ref<string>('')
const freqType = ref<MedicationFreqType>('DAILY')
const customInterval = ref<string>('')
const customUnit = ref<MedicationFreqUnit>('DAY')
const remindItems = ref<RemindTimeItem[]>([{ id: 1, time: '08:00' }])
const hasManualTimeEdit = ref<boolean>(false)
const remark = ref<string>('')
const remindEnabled = ref<boolean>(true)
const planStatus = ref<MedicationPlanStatus>('ACTIVE')

const selectedPeriods = computed<string[]>(() =>
  remindItems.value
    .map((item) => item.period)
    .filter((period): period is string => Boolean(period)),
)

const unitLabelMap: Record<MedicationFreqUnit, string> = {
  DAY: '天',
  WEEK: '周',
  MONTH: '月',
}

/** 拆分备注中由快捷时段组成的前缀和用户手写补充说明 */
function splitRemarkParts(rawRemark: string): { periods: string[]; manualText: string } {
  const trimmed = rawRemark.trim()
  if (!trimmed) {
    return { periods: [], manualText: '' }
  }
  const sepIndex = trimmed.search(/[，,\s]/)
  const head = sepIndex >= 0 ? trimmed.slice(0, sepIndex) : trimmed
  const tail = sepIndex >= 0 ? trimmed.slice(sepIndex + 1).replace(/^[，,\s]+/, '').trim() : ''
  const headParts = head
    .split(/[、/]/)
    .map((part) => part.trim())
    .filter(Boolean)
  if (headParts.length > 0 && headParts.every((part) => PERIOD_LABEL_SET.has(part))) {
    return { periods: headParts, manualText: tail }
  }
  return { periods: [], manualText: trimmed }
}

/** 根据当前时间项绑定的时段刷新备注前缀，同时完整保留用户手写备注 */
function syncRemarkFromItems(): void {
  const { manualText } = splitRemarkParts(remark.value)
  const activePeriods = Array.from(
    new Set(
      remindItems.value
        .map((item) => item.period)
        .filter((period): period is string => Boolean(period)),
    ),
  )
  const prefix = activePeriods.join('、')
  if (!prefix) {
    remark.value = manualText
    return
  }
  remark.value = manualText ? `${prefix}，${manualText}` : prefix
}

function sortItemsByTime(items: RemindTimeItem[]): RemindTimeItem[] {
  return [...items].sort((a, b) => a.time.localeCompare(b.time))
}

async function fetchDetail(id: number): Promise<void> {
  pageLoading.value = true
  loadError.value = false
  try {
    const detail = await getMedicationDetail(id)
    drugName.value = detail.drugName
    startDate.value = detail.startDate
    endDate.value = detail.endDate ?? ''
    dosage.value = detail.dosage
    freqType.value = detail.freqType
    customInterval.value = detail.freqType === 'CUSTOM' ? String(detail.freqInterval) : ''
    customUnit.value = detail.freqType === 'CUSTOM' ? detail.freqUnit : 'DAY'
    remark.value = detail.remark ?? ''
    remindEnabled.value = detail.remindEnabled
    planStatus.value = detail.status

    const times = detail.remindTimes.length > 0 ? detail.remindTimes : ['08:00']
    const { periods } = splitRemarkParts(remark.value)
    const canBindPeriods = periods.length === times.length
    remindItems.value = times.map((time, idx) => ({
      id: nextTimeRowId++,
      time,
      ...(canBindPeriods ? { period: periods[idx] } : {}),
    }))
    hasManualTimeEdit.value = true
  } catch {
    loadError.value = true
  } finally {
    pageLoading.value = false
  }
}

onLoad((query) => {
  const rawId = query?.id
  if (rawId) {
    const parsedId = Number(rawId)
    if (Number.isInteger(parsedId) && parsedId > 0) {
      planId.value = parsedId
      void fetchDetail(parsedId)
    }
  }
})

function handleSelectFreq(nextType: MedicationFreqType): void {
  if (freqType.value === nextType) return
  freqType.value = nextType
  // PRD MED-02：更换频率时清除不再适用的临时自定义字段
  if (nextType !== 'CUSTOM') {
    customInterval.value = ''
    customUnit.value = nextType === 'WEEKLY' ? 'WEEK' : nextType === 'MONTHLY' ? 'MONTH' : 'DAY'
  } else {
    customUnit.value = 'DAY'
  }
}

function handleStartDateChange(ev: { detail: { value: string } }): void {
  startDate.value = ev.detail.value
}

function handleEndDateChange(ev: { detail: { value: string } }): void {
  endDate.value = ev.detail.value
}

function clearEndDate(): void {
  endDate.value = ''
}

function handleTimeChange(index: number, ev: unknown): void {
  const val = (ev as { detail?: { value?: string } } | null)?.detail?.value
  if (!val) return
  hasManualTimeEdit.value = true
  const next = remindItems.value.map((item, idx) => (idx === index ? { ...item, time: val } : item))
  remindItems.value = sortItemsByTime(next)
  syncRemarkFromItems()
}

function addRemindTime(): void {
  if (remindItems.value.length >= 8) {
    uni.showToast({ title: '最多支持添加 8 个服药时间点', icon: 'none' })
    return
  }
  hasManualTimeEdit.value = true
  const existingTimes = new Set(remindItems.value.map((item) => item.time))
  const candidates = ['12:00', '18:00', '21:00', '09:00', '14:00', '20:00', '22:00', '08:00']
  const nextDefault = candidates.find((c) => !existingTimes.has(c)) ?? '08:30'
  remindItems.value = sortItemsByTime([
    ...remindItems.value,
    { id: nextTimeRowId++, time: nextDefault },
  ])
}

function removeRemindTime(index: number): void {
  if (remindItems.value.length <= 1) {
    uni.showToast({ title: '至少保留一个服药时间点', icon: 'none' })
    return
  }
  remindItems.value = remindItems.value.filter((_, idx) => idx !== index)
  syncRemarkFromItems()
}

/** 切换快捷时段：多选联动生成对应推荐时间点，并保持备注同步 */
function togglePeriodChip(preset: PeriodPreset): void {
  const existingIdx = remindItems.value.findIndex((item) => item.period === preset.label)
  if (existingIdx >= 0) {
    if (remindItems.value.length > 1) {
      remindItems.value = remindItems.value.filter((_, idx) => idx !== existingIdx)
    } else {
      remindItems.value = [{ ...remindItems.value[0], period: undefined }]
    }
    syncRemarkFromItems()
    return
  }

  // 初次新增尚未手动改动默认 08:00 时，直接替换为所选时段的推荐时间
  const isInitialPlaceholder =
    remindItems.value.length === 1 &&
    !remindItems.value[0].period &&
    !hasManualTimeEdit.value

  if (isInitialPlaceholder) {
    remindItems.value = [
      { id: remindItems.value[0].id, time: preset.defaultTime, period: preset.label },
    ]
    syncRemarkFromItems()
    return
  }

  if (remindItems.value.length >= 8) {
    uni.showToast({ title: '最多支持添加 8 个服药时间点', icon: 'none' })
    return
  }

  remindItems.value = sortItemsByTime([
    ...remindItems.value,
    { id: nextTimeRowId++, time: preset.defaultTime, period: preset.label },
  ])
  syncRemarkFromItems()
}

function toggleRemindSwitch(ev: { detail: { value: boolean } }): void {
  remindEnabled.value = ev.detail.value
}

function toggleStopStatus(): void {
  planStatus.value = planStatus.value === 'STOPPED' ? 'ACTIVE' : 'STOPPED'
}

function validateAndBuildPayload(): SaveMedicationPlanRequest | null {
  const name = drugName.value.trim()
  const dose = dosage.value.trim()
  if (!name) {
    uni.showToast({ title: '请输入药物名称', icon: 'none' })
    return null
  }
  if (!startDate.value) {
    uni.showToast({ title: '请选择用药开始日期', icon: 'none' })
    return null
  }
  if (endDate.value && endDate.value < startDate.value) {
    uni.showToast({ title: '结束日期不能早于开始日期', icon: 'none' })
    return null
  }
  if (!dose) {
    uni.showToast({ title: '请输入单次用药剂量', icon: 'none' })
    return null
  }

  let freqInterval = 1
  let freqUnit: MedicationFreqUnit = 'DAY'
  if (freqType.value === 'WEEKLY') {
    freqUnit = 'WEEK'
  } else if (freqType.value === 'MONTHLY') {
    freqUnit = 'MONTH'
  } else if (freqType.value === 'CUSTOM') {
    const rawText = customInterval.value.trim()
    if (!/^[1-9]\d*$/.test(rawText)) {
      uni.showToast({ title: '自定义频率间隔必须为正整数', icon: 'none' })
      return null
    }
    const parsed = Number(rawText)
    if (parsed < 1 || parsed > 365) {
      uni.showToast({ title: '自定义间隔天数请在 1~365 之间', icon: 'none' })
      return null
    }
    freqInterval = parsed
    freqUnit = customUnit.value
  }

  const timeSet = Array.from(
    new Set(remindItems.value.map((item) => item.time.trim()).filter(Boolean)),
  )
  if (timeSet.length === 0) {
    uni.showToast({ title: '请至少选择一个服用时间点', icon: 'none' })
    return null
  }
  const timePattern = /^([01]\d|2[0-3]):[0-5]\d$/
  if (!timeSet.every((t) => timePattern.test(t))) {
    uni.showToast({ title: '服用时间格式有误，请重新选择', icon: 'none' })
    return null
  }

  return {
    drugName: name,
    dosage: dose,
    startDate: startDate.value,
    endDate: endDate.value || null,
    freqType: freqType.value,
    freqInterval,
    freqUnit,
    remindTimes: timeSet,
    remark: remark.value.trim(),
    remindEnabled: remindEnabled.value,
    ...(isEditMode.value && (planStatus.value === 'ACTIVE' || planStatus.value === 'STOPPED')
      ? { status: planStatus.value }
      : {}),
  }
}

async function handleSubmit(): Promise<void> {
  if (submitting.value) return
  const payload = validateAndBuildPayload()
  if (!payload) return

  submitting.value = true
  try {
    if (planId.value !== null) {
      await updateMedicationPlan(planId.value, payload)
      uni.showToast({ title: '已保存修改', icon: 'success' })
    } else {
      await createMedicationPlan(payload)
      uni.showToast({ title: '已添加用药计划', icon: 'success' })
    }
    setTimeout(() => {
      uni.navigateBack()
    }, 350)
  } catch {
    // PRD MED-04：保存失败保留已填写表单状态供用户修改重试
  } finally {
    submitting.value = false
  }
}

function handleDelete(): void {
  if (planId.value === null) return
  const targetId = planId.value
  uni.showModal({
    title: '删除用药记录',
    content: `确定要删除“${drugName.value || '该药品'}”的记录吗？`,
    confirmColor: '#F53F3F',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await deleteMedicationPlan(targetId)
        uni.showToast({ title: '已删除', icon: 'success' })
        setTimeout(() => {
          uni.navigateBack()
        }, 300)
      } catch {
        // 统一拦截器提示错误
      }
    },
  })
}
</script>

<template>
  <view class="page-shell med-edit-page">
    <AppNavBar :title="isEditMode ? '编辑用药' : '添加用药'" :show-back="true" />

    <scroll-view scroll-y class="med-edit-scroll">
      <PageState v-if="pageLoading" status="loading" message="正在读取用药计划..." />
      <PageState
        v-else-if="loadError"
        status="error"
        message="加载用药详情失败"
        @retry="() => planId && fetchDetail(planId)"
      />

      <view v-else class="med-form-wrap">
        <!-- 药物名称 -->
        <view class="med-form-row">
          <text class="med-form-label">药物名称</text>
          <input
            v-model="drugName"
            class="med-form-input"
            type="text"
            :maxlength="40"
            placeholder="请输入药物名称（如 阿司匹林）"
          />
        </view>

        <!-- 开始与结束日期 -->
        <picker mode="date" :value="startDate" @change="handleStartDateChange">
          <view class="med-form-row clickable">
            <text class="med-form-label">开始日期</text>
            <view class="med-form-right has-value">
              <text>{{ startDate }}</text>
              <image class="med-arrow-icon" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
            </view>
          </view>
        </picker>

        <view class="med-form-row">
          <text class="med-form-label">结束日期</text>
          <picker class="med-date-picker-flex" mode="date" :value="endDate || startDate" @change="handleEndDateChange">
            <view class="med-form-right" :class="{ 'has-value': Boolean(endDate) }">
              <text>{{ endDate || '长期服用（可选）' }}</text>
              <image class="med-arrow-icon" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
            </view>
          </picker>
          <button
            v-if="endDate"
            class="btn-reset med-clear-date-btn"
            @click="clearEndDate"
          >
            设为长期
          </button>
        </view>

        <!-- 单次剂量 -->
        <view class="med-form-row">
          <text class="med-form-label">用药剂量</text>
          <input
            v-model="dosage"
            class="med-form-input"
            type="text"
            :maxlength="30"
            placeholder="例如：1片、1粒、5mg"
          />
        </view>

        <!-- 服用频率（原型 41/42） -->
        <view class="med-form-block">
          <view class="med-block-title">服用频率</view>
          <view class="med-freq-group">
            <button
              v-for="opt in FREQ_OPTIONS"
              :key="opt.value"
              class="btn-reset med-pill-btn"
              :class="{ active: freqType === opt.value }"
              @click="handleSelectFreq(opt.value)"
            >
              {{ opt.label }}
            </button>
          </view>

          <!-- 自定义周期输入（仅自定义态可见，正整数校验） -->
          <view v-if="freqType === 'CUSTOM'" class="med-custom-box">
            <view class="med-custom-row">
              <text class="med-custom-text">每隔</text>
              <input
                v-model="customInterval"
                class="med-custom-input"
                type="number"
                :maxlength="3"
                placeholder="正整数"
              />
              <text class="med-custom-text">{{ unitLabelMap[customUnit] }}服用一次</text>
            </view>
            <view class="med-unit-row">
              <button
                v-for="unit in UNIT_OPTIONS"
                :key="unit.value"
                class="btn-reset med-unit-chip"
                :class="{ active: customUnit === unit.value }"
                @click="customUnit = unit.value"
              >
                按{{ unit.label }}
              </button>
            </view>
          </view>
        </view>

        <!-- 服用时段快捷选择 + 提醒时间点（原型 43） -->
        <view class="med-form-block">
          <view class="med-block-head">
            <text class="med-block-title">服用时间</text>
            <button class="btn-reset med-add-time-btn" @click="addRemindTime">
              + 添加时间点
            </button>
          </view>

          <view class="med-period-chips">
            <button
              v-for="preset in PERIOD_PRESETS"
              :key="preset.label"
              class="btn-reset med-period-chip"
              :class="{ active: selectedPeriods.includes(preset.label) }"
              @click="togglePeriodChip(preset)"
            >
              {{ preset.label }}
            </button>
          </view>

          <view class="med-time-list">
            <view
              v-for="(item, idx) in remindItems"
              :key="item.id"
              class="med-time-item"
            >
              <picker
                class="med-time-picker"
                mode="time"
                :value="item.time"
                @change="handleTimeChange(idx, $event)"
              >
                <view class="med-time-picker-inner">
                  <text class="med-time-index">
                    {{ item.period ? `第 ${idx + 1} 次 · ${item.period}` : `第 ${idx + 1} 次提醒` }}
                  </text>
                  <view class="med-time-val-wrap">
                    <text class="med-time-val">{{ item.time }}</text>
                    <image class="med-arrow-icon" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
                  </view>
                </view>
              </picker>
              <button
                v-if="remindItems.length > 1"
                class="btn-reset med-remove-time-btn"
                @click="removeRemindTime(idx)"
              >
                移除
              </button>
            </view>
          </view>
        </view>

        <!-- 备注 -->
        <view class="med-form-row">
          <text class="med-form-label">服药备注</text>
          <input
            v-model="remark"
            class="med-form-input"
            type="text"
            :maxlength="60"
            placeholder="例如：饭后半小时温水送服"
          />
        </view>

        <!-- 提醒开关与状态控制 -->
        <view class="med-form-row med-switch-row">
          <text class="med-form-label wide">开启用药提醒</text>
          <switch
            :checked="remindEnabled"
            color="#165DFF"
            @change="toggleRemindSwitch"
          />
        </view>

        <view v-if="isEditMode" class="med-edit-extra">
          <button class="btn-reset med-status-toggle-btn" @click="toggleStopStatus">
            {{ planStatus === 'STOPPED' ? '恢复为当前用药' : '暂停（停用）该用药计划' }}
          </button>
          <button class="btn-reset med-delete-btn" @click="handleDelete">
            删除用药记录
          </button>
        </view>

        <view class="med-safe-tip">
          <DisclaimerBar text="剂量与服用频率按您自行录入信息保存，不构成医疗处方，如需增减药量请咨询医生。" />
        </view>
      </view>
    </scroll-view>

    <view class="med-footer">
      <button
        class="btn-reset med-submit-btn"
        :disabled="submitting"
        @click="handleSubmit"
      >
        {{ submitting ? '保存中...' : '确定' }}
      </button>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.med-edit-page {
  height: 100vh;
  background-color: #F7F8FA;
}

.med-edit-scroll {
  flex: 1;
  min-height: 0;
}

.med-form-wrap {
  padding: 10px 0 24px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.med-form-row {
  background-color: #FFFFFF;
  min-height: 54px;
  padding: 12px 18px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.med-form-row.clickable:active {
  background-color: #FAFBFD;
}

.med-form-label {
  width: 84px;
  flex: none;
  font-size: 15px;
  color: #1D2129;
  line-height: 22px;
}

.med-form-label.wide {
  width: auto;
  flex: 1;
}

.med-form-input {
  flex: 1;
  min-width: 0;
  font-size: 15px;
  color: #1D2129;
  text-align: right;
}

.med-date-picker-flex {
  flex: 1;
  min-width: 0;
}

.med-form-right {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
  font-size: 15px;
  color: #86909C;
}

.med-form-right.has-value {
  color: #1D2129;
}

.med-arrow-icon {
  width: 14px;
  height: 14px;
  flex: none;
}

.med-clear-date-btn {
  flex: none;
  height: 26px;
  padding: 0 10px;
  border-radius: 999px;
  background-color: #F2F3F5;
  color: #4E5969;
  font-size: 12px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.med-form-block {
  background-color: #FFFFFF;
  padding: 16px 18px;
}

.med-block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.med-block-title {
  font-size: 15px;
  font-weight: 500;
  color: #1D2129;
}

.med-freq-group {
  margin-top: 14px;
  display: flex;
  align-items: center;
  gap: 10px;
}

.med-pill-btn {
  flex: 1;
  height: 36px;
  border-radius: 999px;
  background-color: #F7F8FA;
  color: #1D2129;
  font-size: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.med-pill-btn.active {
  background-color: #165DFF;
  color: #FFFFFF;
  font-weight: 500;
}

.med-custom-box {
  margin-top: 14px;
  padding: 12px;
  border-radius: 10px;
  background-color: #F7F8FA;
}

.med-custom-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.med-custom-text {
  font-size: 14px;
  color: #1D2129;
}

.med-custom-input {
  width: 84px;
  height: 34px;
  padding: 0 10px;
  border-radius: 8px;
  background-color: #FFFFFF;
  border: 1px solid #E5E6EB;
  text-align: center;
  font-size: 14px;
  color: #1D2129;
}

.med-unit-row {
  margin-top: 10px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.med-unit-chip {
  height: 28px;
  padding: 0 12px;
  border-radius: 999px;
  background-color: #FFFFFF;
  border: 1px solid #E5E6EB;
  color: #4E5969;
  font-size: 12px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.med-unit-chip.active {
  border-color: #165DFF;
  background-color: #E8F3FF;
  color: #165DFF;
  font-weight: 500;
}

.med-add-time-btn {
  height: 28px;
  padding: 0 12px;
  border-radius: 999px;
  background-color: #E8F3FF;
  color: #165DFF;
  font-size: 12px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.med-period-chips {
  margin-top: 12px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.med-period-chip {
  height: 28px;
  padding: 0 11px;
  border-radius: 999px;
  background-color: #F7F8FA;
  color: #4E5969;
  font-size: 12px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.med-period-chip.active {
  background-color: #E8F3FF;
  color: #165DFF;
  font-weight: 500;
}

.med-time-list {
  margin-top: 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.med-time-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 10px;
  background-color: #F7F8FA;
}

.med-time-picker {
  flex: 1;
  min-width: 0;
}

.med-time-picker-inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.med-time-index {
  font-size: 13px;
  color: #4E5969;
}

.med-time-val-wrap {
  display: flex;
  align-items: center;
  gap: 6px;
}

.med-time-val {
  font-size: 16px;
  font-weight: 600;
  color: #165DFF;
}

.med-remove-time-btn {
  flex: none;
  height: 26px;
  padding: 0 10px;
  border-radius: 999px;
  background-color: #FFF2F0;
  color: #F53F3F;
  font-size: 12px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.med-switch-row {
  padding-top: 10px;
  padding-bottom: 10px;
}

.med-edit-extra {
  padding: 4px 16px 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.med-status-toggle-btn {
  width: 100%;
  height: 42px;
  border-radius: 999px;
  background-color: #FFFFFF;
  border: 1px solid #E5E6EB;
  color: #4E5969;
  font-size: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.med-delete-btn {
  width: 100%;
  height: 42px;
  border-radius: 999px;
  background-color: #FFF2F0;
  border: 1px solid #FFCCC7;
  color: #F53F3F;
  font-size: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.med-safe-tip {
  padding: 0 14px;
}

.med-footer {
  flex: none;
  background-color: #FFFFFF;
  padding: 12px 16px calc(12px + env(safe-area-inset-bottom));
  border-top: 1px solid #F2F3F5;
}

.med-submit-btn {
  width: 100%;
  height: 44px;
  border-radius: 999px;
  background-color: #165DFF;
  color: #FFFFFF;
  font-size: 16px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.med-submit-btn[disabled] {
  opacity: 0.65;
}
</style>
