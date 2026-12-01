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
  disclaimer?: string
}

withDefaults(defineProps<Props>(), {
  disclaimer: '以上内容仅供健康参考，不能替代专业医生的面诊、诊断或处方。',
})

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

    <!-- 急危重症提示（如有） -->
    <view v-if="card.urgentNotice" class="urgent-banner">
      <text class="urgent-badge">就医提示</text>
      <text class="urgent-text">{{ card.urgentNotice }}</text>
    </view>

    <!-- 建议关注要点（暖黄建议框，1:1 复刻原型建议措施卡） -->
    <view v-if="card.focusPoints.length > 0" class="advice-box">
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

    <!-- 引用溯源区（确保输入可确认、结果可追溯） -->
    <view class="ref-section">
      <text class="ref-label">参考来源追溯</text>
      <view v-if="card.references.length > 0" class="ref-tags">
        <view
          v-for="(refItem, rIdx) in card.references"
          :key="`${refItem.sourceType}-${refItem.sourceId ?? 'none'}-${rIdx}`"
          class="ref-tag"
        >
          <text class="ref-tag-kind">{{ getSourceTypeLabel(refItem.sourceType) }}</text>
          <text class="ref-tag-title">{{ refItem.title }}</text>
        </view>
      </view>
      <view v-else class="ref-empty-tip">
        本次未关联个人资料，仅基于您的文字描述提供通用健康科普参考
      </view>
    </view>

    <!-- 进一步就医入口（附近医院 / 专家咨询） -->
    <view v-if="card.nextStepActions.length > 0" class="service-entry-grid">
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

    <!-- 强制免责声明快照 -->
    <view class="card-disclaimer">{{ disclaimer }}</view>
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

.urgent-banner {
  background-color: #FFF2F0;
  border: 1px solid #FFCCC7;
  border-radius: 10px;
  padding: 10px 12px;
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.urgent-badge {
  flex: none;
  padding: 2px 6px;
  border-radius: 4px;
  background-color: #F53F3F;
  color: #FFFFFF;
  font-size: 11px;
  font-weight: 500;
  line-height: 1.3;
}

.urgent-text {
  flex: 1;
  font-size: 12.5px;
  line-height: 1.5;
  color: #CF1322;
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

.ref-empty-tip {
  font-size: 12px;
  line-height: 1.5;
  color: #86909C;
}

.service-entry-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  margin-top: 2px;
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

.card-disclaimer {
  font-size: 11.5px;
  line-height: 1.45;
  color: #86909C;
  padding-top: 2px;
  border-top: 1px solid #F2F3F5;
}
</style>
