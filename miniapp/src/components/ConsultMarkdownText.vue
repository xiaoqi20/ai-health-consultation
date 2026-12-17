<script setup lang="ts">
import { computed } from 'vue'
import { parseSafeMarkdown } from '@/utils/streamParser'

interface Props {
  /** 待展示的回答文本（仅渲染受限安全 Markdown 子集） */
  content: string
  /** 是否处于流式输出中，为 true 时在末尾显示轻量光标 */
  streaming?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  streaming: false,
})

const blocks = computed(() => parseSafeMarkdown(props.content))
</script>

<template>
  <view class="md-root">
    <template v-for="(block, bIdx) in blocks" :key="bIdx">
      <view
        v-if="block.type === 'heading'"
        class="md-heading"
        :class="`md-heading-${block.level}`"
      >
        <text
          v-for="(span, sIdx) in block.inlines"
          :key="sIdx"
          class="md-span"
          :class="{ 'md-bold': span.type === 'bold', 'md-code': span.type === 'code' }"
        >
          {{ span.text }}
        </text>
        <text v-if="streaming && bIdx === blocks.length - 1" class="md-cursor">▍</text>
      </view>

      <view v-else-if="block.type === 'ul-item'" class="md-list-item">
        <text class="md-bullet">•</text>
        <view class="md-list-content">
          <text
            v-for="(span, sIdx) in block.inlines"
            :key="sIdx"
            class="md-span"
            :class="{ 'md-bold': span.type === 'bold', 'md-code': span.type === 'code' }"
          >
            {{ span.text }}
          </text>
          <text v-if="streaming && bIdx === blocks.length - 1" class="md-cursor">▍</text>
        </view>
      </view>

      <view v-else-if="block.type === 'ol-item'" class="md-list-item">
        <text class="md-ol-marker">{{ block.marker }}</text>
        <view class="md-list-content">
          <text
            v-for="(span, sIdx) in block.inlines"
            :key="sIdx"
            class="md-span"
            :class="{ 'md-bold': span.type === 'bold', 'md-code': span.type === 'code' }"
          >
            {{ span.text }}
          </text>
          <text v-if="streaming && bIdx === blocks.length - 1" class="md-cursor">▍</text>
        </view>
      </view>

      <view v-else class="md-paragraph">
        <text
          v-for="(span, sIdx) in block.inlines"
          :key="sIdx"
          class="md-span"
          :class="{ 'md-bold': span.type === 'bold', 'md-code': span.type === 'code' }"
        >
          {{ span.text }}
        </text>
        <text v-if="streaming && bIdx === blocks.length - 1" class="md-cursor">▍</text>
      </view>
    </template>

    <view v-if="blocks.length === 0 && streaming" class="md-paragraph">
      <text class="md-cursor">▍</text>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.md-root {
  display: flex;
  flex-direction: column;
  gap: 8px;
  font-size: 14px;
  line-height: 1.55;
  color: var(--text-1);
  word-break: break-word;
}

.md-heading {
  font-weight: 600;
  color: #1D2129;
  line-height: 1.45;
}

.md-heading-1 {
  font-size: 16px;
}

.md-heading-2 {
  font-size: 15px;
}

.md-heading-3 {
  font-size: 14.5px;
}

.md-paragraph {
  white-space: pre-wrap;
}

.md-list-item {
  display: flex;
  align-items: flex-start;
  gap: 6px;
}

.md-bullet,
.md-ol-marker {
  flex: none;
  color: #165DFF;
  font-weight: 600;
  line-height: 1.55;
}

.md-list-content {
  flex: 1;
  min-width: 0;
  white-space: pre-wrap;
}

.md-span {
  white-space: pre-wrap;
}

.md-bold {
  font-weight: 600;
  color: #1D2129;
}

.md-code {
  padding: 1px 5px;
  margin: 0 2px;
  border-radius: 4px;
  background-color: #F2F3F5;
  color: #334155;
  font-size: 13px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}

.md-cursor {
  display: inline-block;
  margin-left: 2px;
  color: #165DFF;
  font-size: 13px;
  animation: mdCursorBlink 1s steps(2, start) infinite;
}

@keyframes mdCursorBlink {
  0%,
  45% {
    opacity: 1;
  }
  50%,
  100% {
    opacity: 0.15;
  }
}
</style>
