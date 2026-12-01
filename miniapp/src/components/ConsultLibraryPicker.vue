<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { getHealthDocs } from '@/api/library'
import PageState from '@/components/PageState.vue'
import type { HealthDocVO } from '@/types/library'
import { summarizeFiles } from '@/types/library'
import { ICON_CHECK_WHITE, ICON_NAV_CLOSE, ICON_SEARCH_GRAY } from '@/utils/icons'

interface Props {
  visible: boolean
  selectedDocIds: number[]
  maxTotal?: number
  currentOtherCount?: number
}

const props = withDefaults(defineProps<Props>(), {
  maxTotal: 5,
  currentOtherCount: 0,
})

const emit = defineEmits<{
  (e: 'close'): void
  (e: 'confirm', docs: HealthDocVO[]): void
}>()

const loading = ref<boolean>(false)
const loadError = ref<boolean>(false)
const keyword = ref<string>('')
const docs = ref<HealthDocVO[]>([])
const pickedIds = ref<number[]>([])

const maxDocSelectable = computed(() => Math.max(0, props.maxTotal - props.currentOtherCount))

watch(
  () => props.visible,
  (val) => {
    if (val) {
      pickedIds.value = [...props.selectedDocIds]
      void loadDocs()
    }
  },
)

async function loadDocs(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    const page = await getHealthDocs({
      pageNum: 1,
      pageSize: 30,
      keyword: keyword.value.trim() || undefined,
    })
    docs.value = page.list
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function isPicked(docId: number): boolean {
  return pickedIds.value.includes(docId)
}

function toggleDoc(doc: HealthDocVO): void {
  if (isPicked(doc.id)) {
    pickedIds.value = pickedIds.value.filter((id) => id !== doc.id)
    return
  }
  if (pickedIds.value.length >= maxDocSelectable.value) {
    uni.showToast({
      title: `单次提问最多关联 ${props.maxTotal} 份资料或附件`,
      icon: 'none',
    })
    return
  }
  pickedIds.value = [...pickedIds.value, doc.id]
}

function handleConfirm(): void {
  const docMap = new Map<number, HealthDocVO>()
  docs.value.forEach((d) => docMap.set(d.id, d))
  const chosen = pickedIds.value
    .map((id) => docMap.get(id))
    .filter((item): item is HealthDocVO => Boolean(item))
  emit('confirm', chosen)
}

function goCreateDoc(): void {
  emit('close')
  uni.navigateTo({ url: '/pages-sub/library/create' })
}
</script>

<template>
  <view v-if="visible" class="picker-overlay" @click="emit('close')">
    <view class="picker-sheet" @click.stop>
      <view class="picker-head">
        <text class="picker-title">从健康资料库选择</text>
        <button class="btn-reset picker-close-btn" aria-label="关闭选择" @click="emit('close')">
          <image class="picker-close-img" :src="ICON_NAV_CLOSE" mode="aspectFit" />
        </button>
      </view>

      <!-- 搜索框 -->
      <view class="picker-search-wrap">
        <view class="picker-search-box">
          <image class="picker-search-icon" :src="ICON_SEARCH_GRAY" mode="aspectFit" />
          <input
            v-model="keyword"
            class="picker-search-input"
            type="text"
            placeholder="搜索病历、检查或检验报告"
            placeholder-style="color: #86909C;"
            confirm-type="search"
            @confirm="loadDocs"
          />
          <button class="btn-reset picker-search-btn" @click="loadDocs">搜索</button>
        </view>
        <text class="picker-tip">
          分析前仅读取您主动勾选的资料（当前已选 {{ pickedIds.length }}/{{ maxDocSelectable }} 份）
        </text>
      </view>

      <!-- 列表内容 -->
      <scroll-view scroll-y class="picker-scroll">
        <PageState v-if="loading" status="loading" message="正在加载健康资料库..." />
        <PageState
          v-else-if="loadError"
          status="error"
          message="加载健康资料失败"
          @retry="loadDocs"
        />
        <PageState
          v-else-if="docs.length === 0"
          status="empty"
          message="暂无可选健康资料，可前往资料库上传后关联"
          action-text="去上传资料"
          @action="goCreateDoc"
        />
        <view v-else class="picker-list">
          <view
            v-for="doc in docs"
            :key="doc.id"
            class="picker-item"
            :class="{ selected: isPicked(doc.id) }"
            @click="toggleDoc(doc)"
          >
            <view class="picker-checkbox" :class="{ checked: isPicked(doc.id) }">
              <image
                v-if="isPicked(doc.id)"
                class="picker-check-icon"
                :src="ICON_CHECK_WHITE"
                mode="aspectFit"
              />
            </view>
            <view class="picker-item-body">
              <view class="picker-item-top">
                <text class="picker-item-title">{{ doc.title }}</text>
                <text class="picker-item-type">{{ doc.docTypeLabel }}</text>
              </view>
              <view class="picker-item-meta">
                <text>就诊日期：{{ doc.visitDate }}</text>
                <text>{{ summarizeFiles(doc.files) }}</text>
              </view>
            </view>
          </view>
        </view>
      </scroll-view>

      <!-- 底部确认栏 -->
      <view class="picker-footer">
        <button class="btn-reset picker-cancel-btn" @click="emit('close')">取消</button>
        <button class="btn-reset picker-confirm-btn" @click="handleConfirm">
          确认关联（{{ pickedIds.length }}）
        </button>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.picker-overlay {
  position: fixed;
  inset: 0;
  background-color: rgba(0, 0, 0, 0.45);
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  z-index: 60;
}

.picker-sheet {
  background-color: #FFFFFF;
  border-radius: 16px 16px 0 0;
  max-height: 76vh;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding-bottom: constant(safe-area-inset-bottom);
  padding-bottom: env(safe-area-inset-bottom);
}

.picker-head {
  height: 52px;
  padding: 0 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid #F2F3F5;
}

.picker-title {
  font-size: 16px;
  font-weight: 500;
  color: var(--text-1);
}

.picker-close-btn {
  width: 30px;
  height: 30px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.picker-close-img {
  width: 18px;
  height: 18px;
}

.picker-search-wrap {
  padding: 12px 16px 8px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.picker-search-box {
  height: 38px;
  background-color: #F7F8FA;
  border-radius: 999px;
  padding: 0 12px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.picker-search-icon {
  width: 15px;
  height: 15px;
  flex: none;
}

.picker-search-input {
  flex: 1;
  font-size: 14px;
  color: var(--text-1);
}

.picker-search-btn {
  font-size: 13px;
  color: #165DFF;
  padding: 4px 6px;
}

.picker-tip {
  font-size: 12px;
  color: #86909C;
}

.picker-scroll {
  flex: 1;
  min-height: 180px;
  max-height: 45vh;
  padding: 6px 16px 12px;
}

.picker-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.picker-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 12px;
  border-radius: 10px;
  background-color: #F7F8FA;
  border: 1px solid transparent;
}

.picker-item.selected {
  background-color: #F2F7FF;
  border-color: #94BFFF;
}

.picker-checkbox {
  flex: none;
  width: 18px;
  height: 18px;
  margin-top: 2px;
  border-radius: 4px;
  border: 1.5px solid #C9CDD4;
  background-color: #FFFFFF;
  display: flex;
  align-items: center;
  justify-content: center;
}

.picker-checkbox.checked {
  border-color: #165DFF;
  background-color: #165DFF;
}

.picker-check-icon {
  width: 10px;
  height: 8px;
}

.picker-item-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.picker-item-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.picker-item-title {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  font-weight: 500;
  color: var(--text-1);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.picker-item-type {
  flex: none;
  font-size: 11px;
  padding: 2px 6px;
  border-radius: 4px;
  background-color: #E8F3FF;
  color: #165DFF;
}

.picker-item-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: #86909C;
}

.picker-footer {
  padding: 10px 16px 14px;
  border-top: 1px solid #F2F3F5;
  display: grid;
  grid-template-columns: 1fr 2fr;
  gap: 10px;
}

.picker-cancel-btn {
  height: 42px;
  border-radius: 10px;
  background-color: #F2F3F5;
  color: #4E5969;
  font-size: 15px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.picker-confirm-btn {
  height: 42px;
  border-radius: 10px;
  background-color: #165DFF;
  color: #FFFFFF;
  font-size: 15px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;
}
</style>
