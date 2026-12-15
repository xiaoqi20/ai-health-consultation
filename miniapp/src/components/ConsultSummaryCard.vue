<script setup lang="ts">
import type { ConsultNextAction, ConsultSummaryCardVO } from '@/types/consult'
import { getSourceTypeLabel } from '@/types/consult'
import {
  ICON_ADVICE_BULB_ORANGE,
  ICON_ADVICE_CHECK_ORANGE,
  ICON_CLIPBOARD_REF,
  ICON_EXPERT_WHITE,
  ICON_HOSPITAL_WHITE,
} from '@/utils/icons'

interface Props {
  card: ConsultSummaryCardVO
}

defineProps<Props>()

const emit = defineEmits<{
  (e: 'action', action: ConsultNextAction): void
}>()

function handleAction(action: ConsultNextAction): void {
  emit('action', action)
}
</script>

<template>
  <view class="summary-card">
    <!-- 卡片头部 -->
    <view class="summary-header">
      <image class="summary-header-icon" :src="ICON_CLIPBOARD_REF" mode="aspectFit" />
      <text class="summary-header-title">{{ card.title || '健康参考分析' }}</text>
    </view>

    <!-- 建议关注要点（仅存在实际分析建议时展示） -->
    <view v-if="card.focusPoints && card.focusPoints.length > 0" class="advice-box">
      <view class="advice-title">
        <image class="advice-bulb-img" :src="ICON_ADVICE_BULB_ORANGE" mode="aspectFit" />
        <text>健康参考建议</text>
      </view>
      <view class="advice-list">
        <view v-for="(point, idx) in card.focusPoints" :key="idx" class="advice-item">
          <image class="advice-check-img" :src="ICON_ADVICE_CHECK_ORANGE" mode="aspectFit" />
          <text class="advice-item-text">{{ point }}</text>
        </view>
      </view>
    </view>

    <!-- 常规按需就医建议（温和蓝灰区块，独立于紧急红框） -->
    <view v-if="card.visitAdvice" class="visit-advice-box">
      <text class="visit-advice-badge">就医建议</text>
      <text class="visit-advice-text">{{ card.visitAdvice }}</text>
    </view>

    <!-- 引用溯源区：有实际引用时展示标签清单，仅文字对话时简化为单行 -->
    <view v-if="card.references && card.references.length > 0" class="ref-section">
      <text class="ref-label">参考来源追溯</text>
      <view class="ref-tags">
        <view
          v-for="(refItem, rIdx) in card.references"
          :key="`${refItem.sourceType}-${refItem.sourceId ?? 'none'}-${rIdx}`"
          class="ref-tag"
        >
          <text class="ref-tag-kind">{{ getSourceTypeLabel(refItem.sourceType) }}</text>
          <text class="ref-tag-title">{{ refItem.title }}</text>
        </view>
      </view>
    </view>
    <view v-else class="ref-inline-tip">参考来源：本次对话</view>

    <!-- 进一步就医入口（按需展示附近医院 / 专家咨询） -->
    <view
      v-if="card.nextStepActions && card.nextStepActions.length > 0"
      class="service-entry-grid"
      :class="{ 'single-col': card.nextStepActions.length === 1 }"
    >
      <button
        v-if="card.nextStepActions.includes('NEARBY_HOSPITAL')"
        class="btn-reset service-entry-card"
        @click="handleAction('NEARBY_HOSPITAL')"
      >
        <view class="service-entry-icon">
          <image class="service-entry-img" :src="ICON_HOSPITAL_WHITE" mode="aspectFit" />
        </view>
        <text class="service-entry-label">附近医院</text>
      </button>
      <button
        v-if="card.nextStepActions.includes('EXP_CONSULT')"
        class="btn-reset service-entry-card"
        @click="handleAction('EXP_CONSULT')"
      >
        <view class="service-entry-icon">
          <image class="service-entry-img" :src="ICON_EXPERT_WHITE" mode="aspectFit" />
        </view>
        <text class="service-entry-label">专家咨询</text>
      </button>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.summary-card {
  background-color: #FFFFFF;
  border-radius: 14px;
  padding: 16px 14px;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.03);
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.summary-header {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 0 2px;
}

.summary-header-icon {
  width: 16px;
  height: 16px;
  flex: none;
}

.summary-header-title {
  font-size: 14px;
  font-weight: 500;
  color: #4E5969;
}

.visit-advice-box {
  background-color: #F2F7FF;
  border-radius: 10px;
  padding: 10px 12px;
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.visit-advice-badge {
  flex: none;
  padding: 2px 6px;
  border-radius: 4px;
  background-color: #E8F3FF;
  color: #165DFF;
  font-size: 11px;
  font-weight: 500;
  line-height: 1.3;
}

.visit-advice-text {
  flex: 1;
  font-size: 12.5px;
  line-height: 1.5;
  color: #334155;
}

.advice-box {
  background-color: #FFF7E8;
  border-radius: 10px;
  padding: 14px 16px;
}

.advice-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  font-weight: 600;
  color: #C96A00;
  margin-bottom: 10px;
}

.advice-bulb-img {
  width: 16px;
  height: 16px;
  flex: none;
}

.advice-list {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.advice-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.advice-check-img {
  width: 13px;
  height: 13px;
  flex: none;
  margin-top: 3px;
}

.advice-item-text {
  flex: 1;
  font-size: 13.5px;
  line-height: 1.45;
  color: #C96A00;
}

.ref-section {
  background-color: #F7F8FA;
  border-radius: 10px;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.ref-label {
  font-size: 12px;
  color: #86909C;
}

.ref-tags {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.ref-tag {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.ref-tag-kind {
  flex: none;
  padding: 2px 6px;
  border-radius: 4px;
  background-color: #E8F3FF;
  color: #165DFF;
  font-size: 11px;
}

.ref-tag-title {
  flex: 1;
  min-width: 0;
  font-size: 12.5px;
  color: #4E5969;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.ref-inline-tip {
  font-size: 12px;
  line-height: 1.4;
  color: #86909C;
  padding: 0 2px;
}

.service-entry-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  margin-top: 2px;
}

.service-entry-grid.single-col {
  grid-template-columns: 1fr;
}

.service-entry-card {
  background-color: #F7F8FA;
  border-radius: 10px;
  padding: 14px 10px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.03);
}

.service-entry-card:active {
  opacity: 0.85;
}

.service-entry-icon {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background-color: #165DFF;
  display: flex;
  align-items: center;
  justify-content: center;
}

.service-entry-img {
  width: 18px;
  height: 18px;
}

.service-entry-label {
  font-size: 14px;
  color: var(--text-1);
}
</style>
