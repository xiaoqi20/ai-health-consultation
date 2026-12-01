<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { ref } from 'vue'
import { addAllergy, deleteAllergy, getHealthArchive } from '@/api/profile'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import type { AllergyItemVO } from '@/types/profile'
import { ICON_CLOSE_ORANGE } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '过敏史',
  },
})

const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const saving = ref<boolean>(false)
const allergies = ref<AllergyItemVO[]>([])

const showAddDialog = ref<boolean>(false)
const allergenDraft = ref<string>('')
const pendingDeleteItem = ref<AllergyItemVO | null>(null)

async function fetchAllergies(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    const res = await getHealthArchive()
    allergies.value = res.allergies
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void fetchAllergies()
})

function openAddDialog(): void {
  allergenDraft.value = ''
  showAddDialog.value = true
}

function closeAddDialog(): void {
  showAddDialog.value = false
}

async function confirmAdd(): Promise<void> {
  if (saving.value) return
  const name = allergenDraft.value.trim()
  if (!name) {
    uni.showToast({ title: '请输入过敏原名称', icon: 'none' })
    return
  }
  if (name.length > 20) {
    uni.showToast({ title: '标签名称最多 20 个字符', icon: 'none' })
    return
  }
  if (allergies.value.some((item) => item.allergenName === name)) {
    uni.showToast({ title: '该过敏标签已存在', icon: 'none' })
    return
  }
  saving.value = true
  try {
    const created = await addAllergy({ allergenName: name })
    allergies.value.push(created)
    showAddDialog.value = false
    uni.showToast({ title: '已添加', icon: 'success' })
  } catch {
    // 统一错误提示由 http.ts 处理
  } finally {
    saving.value = false
  }
}

function requestDelete(item: AllergyItemVO): void {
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
    await deleteAllergy(target.id)
    allergies.value = allergies.value.filter((item) => item.id !== target.id)
    pendingDeleteItem.value = null
    uni.showToast({ title: '已删除', icon: 'success' })
  } catch {
    // 统一错误提示由 http.ts 处理
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <view class="page-shell allergy-page">
    <AppNavBar title="过敏史" :show-back="true" />

    <view class="allergy-body">
      <PageState v-if="loading" status="loading" message="正在加载过敏史..." />
      <PageState
        v-else-if="loadError"
        status="error"
        message="过敏史加载失败，请重试"
        @retry="fetchAllergies"
      />
      <view v-else class="allergy-board-card">
        <view v-if="allergies.length > 0" class="allergy-tags-wrap">
          <view
            v-for="item in allergies"
            :key="item.id"
            class="allergy-edit-pill"
            @click="requestDelete(item)"
          >
            <text>{{ item.allergenName }}</text>
            <image class="allergy-pill-close" :src="ICON_CLOSE_ORANGE" mode="aspectFit" />
          </view>
        </view>
        <view v-else class="allergy-empty-tip">暂无过敏史，点击下方按钮添加</view>
      </view>
    </view>

    <!-- 底部添加按钮 -->
    <view class="allergy-footer">
      <button class="btn btn-primary" @click="openAddDialog">+ 添加</button>
    </view>

    <!-- 中央删除确认弹窗（1:1 复刻原型 27） -->
    <view v-if="pendingDeleteItem" class="dialog-mask" @click="cancelDelete">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">删除提示</view>
          <view class="dialog-desc">
            确定要删除“{{ pendingDeleteItem.allergenName }}”标签吗？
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

    <!-- 中央添加标签弹窗（1:1 复刻原型 28） -->
    <view v-if="showAddDialog" class="dialog-mask" @click="closeAddDialog">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">添加标签</view>
          <view class="dialog-input-wrap">
            <input
              v-model="allergenDraft"
              class="dialog-input"
              :maxlength="20"
              placeholder="请输入过敏原标签，如 青霉素"
              @confirm="confirmAdd"
            />
          </view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="closeAddDialog">取消</button>
          <button class="dialog-btn primary" :disabled="saving" @click="confirmAdd">
            {{ saving ? '保存中...' : '确定' }}
          </button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
/* 1:1 复刻 static/css/profile.css 过敏史页样式 */
.allergy-page {
  height: 100vh;
  background-color: var(--bg-page);
}

.allergy-body {
  flex: 1;
  min-height: 0;
  padding: 12px 12px 10px;
  display: flex;
  flex-direction: column;
}

.allergy-board-card {
  flex: 1;
  min-height: 0;
  background-color: var(--bg-card);
  border-radius: var(--radius-md);
  padding: 16px;
  overflow-y: auto;
}

.allergy-tags-wrap {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.allergy-edit-pill {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 14px;
  border-radius: var(--radius-pill);
  background-color: var(--warning-bg);
  color: var(--warning);
  font-size: 15px;
  line-height: 20px;
}

.allergy-pill-close {
  width: 13px;
  height: 13px;
  flex-shrink: 0;
}

.allergy-empty-tip {
  font-size: 14px;
  color: var(--text-3);
  line-height: 22px;
}

.allergy-footer {
  flex: none;
  padding: 10px 16px calc(12px + env(safe-area-inset-bottom));
}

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
