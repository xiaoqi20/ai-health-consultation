<script setup lang="ts">
interface Props {
  visible: boolean
  recording: boolean
  transcribing: boolean
  formattedTime: string
  finalizedText: string
  partialText: string
  degradedMode: boolean
}

const props = defineProps<Props>()

const emit = defineEmits<{
  cancel: []
  finish: []
}>()
</script>

<template>
  <view v-if="props.visible" class="voice-panel">
    <view class="voice-panel-head">
      <view class="voice-status-left">
        <view class="voice-dot" :class="{ active: props.recording }" />
        <text class="voice-status-text">
          {{ props.transcribing ? '正在识别语音…' : '正在聆听，请清晰描述您的症状' }}
        </text>
      </view>
      <text class="voice-timer">{{ props.formattedTime }} / 01:00</text>
    </view>

    <view v-if="props.degradedMode" class="voice-degraded-tip">
      当前为模拟语音转写演示结果，完成后可自由编辑后发送
    </view>

    <!-- 流式实时预览区：已定稿正常色 + 当前句候选浅灰虚下划线 -->
    <view class="voice-preview-box">
      <template v-if="props.finalizedText || props.partialText">
        <text class="voice-final-text">{{ props.finalizedText }}</text>
        <text v-if="props.partialText" class="voice-partial-text">{{ props.partialText }}</text>
      </template>
      <text v-else class="voice-placeholder">
        {{ props.transcribing ? '正在完成语音汇总处理…' : '边说边自动上屏，支持实时纠错…' }}
      </text>
    </view>

    <!-- 声波反馈与操作栏 -->
    <view class="voice-panel-actions">
      <button
        class="btn-reset voice-action-btn cancel"
        :disabled="props.transcribing"
        @click="emit('cancel')"
      >
        取消
      </button>

      <view class="voice-wave" :class="{ animating: props.recording && !props.transcribing }">
        <view class="wave-bar b1" />
        <view class="wave-bar b2" />
        <view class="wave-bar b3" />
        <view class="wave-bar b4" />
        <view class="wave-bar b5" />
      </view>

      <button
        class="btn-reset voice-action-btn finish"
        :disabled="props.transcribing"
        @click="emit('finish')"
      >
        {{ props.transcribing ? '处理中' : '完成' }}
      </button>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.voice-panel {
  margin-top: 8px;
  padding: 12px 14px;
  background-color: #F7F9FC;
  border: 1px solid #E5E9F2;
  border-radius: 14px;
}

.voice-panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.voice-status-left {
  display: flex;
  align-items: center;
  gap: 6px;
}

.voice-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background-color: #9CA3AF;
}

.voice-dot.active {
  background-color: #165DFF;
  animation: pulseDot 1.2s ease-in-out infinite;
}

.voice-status-text {
  font-size: 12px;
  color: #4E5969;
  font-weight: 500;
}

.voice-timer {
  font-size: 12px;
  color: #86909C;
  font-variant-numeric: tabular-nums;
}

.voice-degraded-tip {
  margin-top: 6px;
  padding: 4px 8px;
  border-radius: 6px;
  background-color: #FFF7E8;
  color: #C96A00;
  font-size: 11px;
  line-height: 1.4;
}

.voice-preview-box {
  margin-top: 8px;
  min-height: 44px;
  padding: 8px 10px;
  background-color: #FFFFFF;
  border-radius: 10px;
  line-height: 1.6;
  font-size: 14px;
  word-break: break-all;
}

.voice-final-text {
  color: #1D2129;
}

.voice-partial-text {
  color: #86909C;
  border-bottom: 1px dashed #94A3B8;
}

.voice-placeholder {
  color: #B9BEC7;
  font-size: 13px;
}

.voice-panel-actions {
  margin-top: 10px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.voice-action-btn {
  min-width: 72px;
  height: 34px;
  padding: 0 14px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.voice-action-btn.cancel {
  background-color: #EEF1F6;
  color: #4E5969;
}

.voice-action-btn.finish {
  background-color: #165DFF;
  color: #FFFFFF;
}

.voice-wave {
  flex: 1;
  height: 22px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
}

.wave-bar {
  width: 4px;
  height: 8px;
  border-radius: 999px;
  background-color: #93B4FF;
}

.voice-wave.animating .wave-bar {
  background-color: #165DFF;
  animation: waveBounce 0.9s ease-in-out infinite;
}

.voice-wave.animating .b2 {
  animation-delay: 0.15s;
}

.voice-wave.animating .b3 {
  animation-delay: 0.3s;
}

.voice-wave.animating .b4 {
  animation-delay: 0.45s;
}

.voice-wave.animating .b5 {
  animation-delay: 0.6s;
}

@keyframes pulseDot {
  0%,
  100% {
    opacity: 1;
    transform: scale(1);
  }
  50% {
    opacity: 0.4;
    transform: scale(0.8);
  }
}

@keyframes waveBounce {
  0%,
  100% {
    height: 6px;
  }
  50% {
    height: 20px;
  }
}
</style>
