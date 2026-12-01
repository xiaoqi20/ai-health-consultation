<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { getHealthArchive, updateBasicInfo } from '@/api/profile'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import type { FamilyRelationCode, HealthArchiveVO } from '@/types/profile'
import {
  formatBloodType,
  formatGender,
  formatHeight,
  formatRelation,
  formatWeight,
} from '@/types/profile'
import { ICON_ARROW_RIGHT_GRAY } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '健康档案',
  },
})

const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const archive = ref<HealthArchiveVO | null>(null)
const updatingAuth = ref<boolean>(false)

const basicFields = computed(() => {
  const b = archive.value?.basicInfo
  return [
    { label: '姓名', value: b?.realName || '未填写', empty: !b?.realName },
    { label: '性别', value: formatGender(b?.gender), empty: !b?.gender || b.gender === 'UNKNOWN' },
    { label: '血型', value: formatBloodType(b?.bloodType), empty: !b?.bloodType || b.bloodType === 'UNKNOWN' },
    { label: '身高', value: formatHeight(b?.heightCm), empty: b?.heightCm === null || b?.heightCm === undefined },
    { label: '体重', value: formatWeight(b?.weightKg), empty: b?.weightKg === null || b?.weightKg === undefined },
  ]
})

/** 将家族病史按家庭成员关系分组聚合展示 */
const groupedFamilyHistories = computed(() => {
  const list = archive.value?.familyHistories ?? []
  const order: FamilyRelationCode[] = ['FATHER', 'MOTHER', 'SIBLING', 'GRANDPARENT', 'OTHER']
  const map = new Map<FamilyRelationCode, string[]>()
  for (const item of list) {
    const current = map.get(item.relation) ?? []
    current.push(item.diseaseName)
    map.set(item.relation, current)
  }
  return order
    .filter((rel) => (map.get(rel)?.length ?? 0) > 0)
    .map((rel) => ({
      relation: rel,
      relationLabel: formatRelation(rel),
      diseasesText: (map.get(rel) ?? []).join('、'),
    }))
})

async function fetchArchive(): Promise<void> {
  if (!archive.value) {
    loading.value = true
  }
  loadError.value = false
  try {
    archive.value = await getHealthArchive()
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void fetchArchive()
})

function goBasic(): void {
  uni.navigateTo({ url: '/pages-sub/profile/basic' })
}

function goAllergy(): void {
  uni.navigateTo({ url: '/pages-sub/profile/allergy' })
}

function goChronic(): void {
  uni.navigateTo({ url: '/pages-sub/profile/chronic' })
}

function goFamily(): void {
  uni.navigateTo({ url: '/pages-sub/profile/family' })
}

async function handleToggleAiAuth(event: { detail: { value: boolean } }): Promise<void> {
  if (!archive.value || updatingAuth.value) return
  const nextVal = Boolean(event.detail.value)
  const prevVal = archive.value.basicInfo.aiReadAuthorized
  archive.value.basicInfo.aiReadAuthorized = nextVal
  updatingAuth.value = true
  try {
    const updated = await updateBasicInfo({ aiReadAuthorized: nextVal })
    archive.value.basicInfo = updated
    uni.showToast({
      title: nextVal ? '已开启 AI 参考档案授权' : '已关闭 AI 读取本人档案',
      icon: 'none',
    })
  } catch {
    archive.value.basicInfo.aiReadAuthorized = prevVal
  } finally {
    updatingAuth.value = false
  }
}
</script>

<template>
  <view class="page-shell profile-page">
    <AppNavBar title="健康档案" :show-back="true" />

    <scroll-view scroll-y class="profile-scroll">
      <PageState v-if="loading && !archive" status="loading" message="正在加载健康档案..." />
      <PageState
        v-else-if="loadError && !archive"
        status="error"
        message="健康档案加载失败，请重试"
        @retry="fetchArchive"
      />

      <view v-else class="profile-content">
        <!-- 基本信息卡片（2列网格） -->
        <view class="archive-card" @click="goBasic">
          <view class="archive-card-head">
            <text class="archive-card-title">基本信息</text>
            <image class="archive-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
          </view>
          <view class="basic-grid">
            <view v-for="field in basicFields" :key="field.label" class="basic-cell">
              <view class="basic-cell-label">{{ field.label }}</view>
              <view class="basic-cell-value" :class="{ empty: field.empty }">
                {{ field.value }}
              </view>
            </view>
          </view>
        </view>

        <!-- 过敏史卡片 -->
        <view class="archive-card" @click="goAllergy">
          <view class="archive-card-head">
            <text class="archive-card-title">过敏史</text>
            <image class="archive-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
          </view>
          <view v-if="archive && archive.allergies.length > 0" class="allergy-tags-wrap">
            <text v-for="item in archive.allergies" :key="item.id" class="allergy-pill">
              {{ item.allergenName }}
            </text>
          </view>
          <view v-else class="archive-empty-tip">暂无过敏史，点击添加</view>
        </view>

        <!-- 慢性病史卡片 -->
        <view class="archive-card" @click="goChronic">
          <view class="archive-card-head">
            <text class="archive-card-title">慢性病史</text>
            <image class="archive-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
          </view>
          <view v-if="archive && archive.chronicDiseases.length > 0" class="history-stack">
            <view v-for="item in archive.chronicDiseases" :key="item.id" class="history-item">
              <view class="history-item-sub">{{ item.diagnosedYear }}年确诊</view>
              <view class="history-item-main">{{ item.diseaseName }}</view>
            </view>
          </view>
          <view v-else class="archive-empty-tip">暂无慢性病史，点击添加</view>
        </view>

        <!-- 家族病史卡片 -->
        <view class="archive-card" @click="goFamily">
          <view class="archive-card-head">
            <text class="archive-card-title">家族病史</text>
            <image class="archive-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
          </view>
          <view v-if="groupedFamilyHistories.length > 0" class="history-stack">
            <view v-for="item in groupedFamilyHistories" :key="item.relation" class="history-item">
              <view class="history-item-sub">{{ item.relationLabel }}</view>
              <view class="history-item-main">{{ item.diseasesText }}</view>
            </view>
          </view>
          <view v-else class="archive-empty-tip">暂无家族病史，点击添加</view>
        </view>

        <!-- AI 问答读取本人档案授权开关与隐私范围说明（ARC-05） -->
        <view v-if="archive" class="archive-auth-card">
          <view class="archive-auth-row">
            <view class="archive-auth-meta">
              <text class="archive-auth-title">允许 AI 问答参考我的健康档案</text>
              <text class="archive-auth-desc">
                仅在您本人提问时作为健康信息参考，当前仅支持本人账户独立管理，不支持跨账户或家庭成员共享。
              </text>
            </view>
            <switch
              :checked="archive.basicInfo.aiReadAuthorized"
              :disabled="updatingAuth"
              color="#165DFF"
              @change="handleToggleAiAuth"
            />
          </view>
        </view>

        <view class="safe-bottom-spacer" />
      </view>
    </scroll-view>
  </view>
</template>

<style lang="scss" scoped>
/* 1:1 复刻 static/css/profile.css 总览页样式 */
.profile-page {
  height: 100vh;
  background-color: var(--bg-page);
}

.profile-scroll {
  flex: 1;
  min-height: 0;
}

.profile-content {
  padding: 12px 12px 24px;
}

.archive-card {
  background-color: var(--bg-card);
  border-radius: var(--radius-md);
  padding: 16px;
}

.archive-card + .archive-card {
  margin-top: 12px;
}

.archive-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}

.archive-card-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-1);
  line-height: 22px;
}

.archive-arrow {
  width: 16px;
  height: 16px;
  flex-shrink: 0;
}

/* 基本信息 2 列网格 */
.basic-grid {
  display: grid;
  grid-template-columns: 1.15fr 1fr;
  row-gap: 16px;
  column-gap: 12px;
}

.basic-cell-label {
  font-size: 13px;
  color: var(--text-3);
  line-height: 18px;
  margin-bottom: 4px;
}

.basic-cell-value {
  font-size: 15px;
  color: var(--text-1);
  line-height: 21px;
  word-break: break-all;

  &.empty {
    color: var(--text-4);
  }
}

/* 过敏史淡黄胶囊 */
.allergy-tags-wrap {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.allergy-pill {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 5px 16px;
  border-radius: var(--radius-pill);
  background-color: var(--warning-bg);
  color: var(--warning);
  font-size: 14px;
  line-height: 20px;
}

.archive-empty-tip {
  font-size: 14px;
  color: var(--text-3);
  line-height: 20px;
}

/* 慢性病史与家族病史列表块 */
.history-stack {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.history-item-sub {
  font-size: 13px;
  color: var(--text-3);
  line-height: 18px;
  margin-bottom: 4px;
}

.history-item-main {
  font-size: 15px;
  color: var(--text-1);
  line-height: 21px;
}

/* AI 档案读取授权卡片 */
.archive-auth-card {
  margin-top: 12px;
  background-color: var(--bg-card);
  border-radius: var(--radius-md);
  padding: 16px;
}

.archive-auth-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.archive-auth-meta {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.archive-auth-title {
  font-size: 15px;
  font-weight: 500;
  color: var(--text-1);
}

.archive-auth-desc {
  font-size: 12px;
  color: var(--text-3);
  line-height: 1.5;
}
</style>
