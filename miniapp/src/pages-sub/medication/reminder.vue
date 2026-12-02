<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import {
  batchUpdateMedicationReminder,
  getMedicationList,
  getMedicationRemindLogs,
  updateMedicationReminder,
} from '@/api/medication'
import AppNavBar from '@/components/AppNavBar.vue'
import DisclaimerBar from '@/components/DisclaimerBar.vue'
import PageState from '@/components/PageState.vue'
import type {
  MedicationPlanVO,
  MedicationRemindLogVO,
  WxSubscribeStatus,
} from '@/types/medication'
import { getWxSubscribeStatusLabel } from '@/types/medication'

definePage({
  style: {
    navigationBarTitleText: '用药提醒设置',
  },
})

const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const activePlans = ref<MedicationPlanVO[]>([])
const remindLogs = ref<MedicationRemindLogVO[]>([])
const authorizing = ref<boolean>(false)
const batchUpdating = ref<boolean>(false)
const subscribeNotice = ref<string>('')

const allRemindEnabled = computed<boolean>(() => {
  if (activePlans.value.length === 0) return false
  return activePlans.value.every((p) => p.remindEnabled)
})

const summarySubscribeStatus = computed<WxSubscribeStatus>(() => {
  if (activePlans.value.length === 0) return 'NOT_ASKED'
  if (activePlans.value.some((p) => p.wxSubscribeStatus === 'ACCEPTED')) return 'ACCEPTED'
  if (activePlans.value.some((p) => p.wxSubscribeStatus === 'REJECTED')) return 'REJECTED'
  if (activePlans.value.some((p) => p.wxSubscribeStatus === 'UNAVAILABLE')) return 'UNAVAILABLE'
  return 'NOT_ASKED'
})

async function fetchData(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    const [medRes, logList] = await Promise.all([
      getMedicationList('ACTIVE'),
      getMedicationRemindLogs(20),
    ])
    activePlans.value = medRes.list
    remindLogs.value = logList
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void fetchData()
})

async function handleToggleAll(ev: { detail: { value: boolean } }): Promise<void> {
  if (batchUpdating.value || activePlans.value.length === 0) return
  const enabled = ev.detail.value
  batchUpdating.value = true
  try {
    const res = await batchUpdateMedicationReminder({ remindEnabled: enabled })
    activePlans.value = res.plans
    uni.showToast({
      title: enabled ? '已开启全部当前用药提醒' : '已关闭全部当前用药提醒',
      icon: 'success',
    })
  } catch {
    await fetchData()
  } finally {
    batchUpdating.value = false
  }
}

async function handleTogglePlan(plan: MedicationPlanVO, ev: unknown): Promise<void> {
  const nextVal = Boolean((ev as { detail?: { value?: boolean } } | null)?.detail?.value)
  try {
    const updated = await updateMedicationReminder(plan.id, { remindEnabled: nextVal })
    activePlans.value = activePlans.value.map((item) => (item.id === plan.id ? updated : item))
  } catch {
    await fetchData()
  }
}

async function reportSubscribeStatus(status: WxSubscribeStatus, tipText: string): Promise<void> {
  subscribeNotice.value = tipText
  if (activePlans.value.length > 0) {
    try {
      const res = await batchUpdateMedicationReminder({ wxSubscribeStatus: status })
      activePlans.value = res.plans
    } catch {
      // 保留本地提示说明
    }
  }
}

async function handleSubscribeAuth(): Promise<void> {
  if (authorizing.value) return
  authorizing.value = true
  try {
    // #ifdef MP-WEIXIN
    const templateId = (import.meta.env.VITE_WX_MEDICATION_TEMPLATE_ID ?? '').trim()
    if (!templateId) {
      const msg = '暂未配置正式微信订阅消息模板，已记录系统内提醒安排；重要服药时间建议配合手机系统闹钟。'
      await reportSubscribeStatus('UNAVAILABLE', msg)
      uni.showModal({
        title: '微信订阅模板说明',
        content: msg,
        showCancel: false,
      })
      return
    }

    await new Promise<void>((resolve) => {
      interface WxSubMsgRes {
        [key: string]: string
      }
      interface WxSubGlobal {
        requestSubscribeMessage?: (opts: {
          tmplIds: string[]
          success?: (res: WxSubMsgRes) => void
          fail?: () => void
        }) => void
      }
      const wxGlobal = (globalThis as unknown as { wx?: WxSubGlobal }).wx
      if (!wxGlobal || typeof wxGlobal.requestSubscribeMessage !== 'function') {
        void reportSubscribeStatus('UNAVAILABLE', '当前微信客户端版本暂不支持订阅消息接口。').finally(resolve)
        return
      }
      wxGlobal.requestSubscribeMessage({
        tmplIds: [templateId],
        success: (res) => {
          const decision = res[templateId]
          if (decision === 'accept') {
            void reportSubscribeStatus(
              'ACCEPTED',
              '已完成一次微信订阅消息授权，提醒将在微信允许的场景和有效次数内尝试下发。',
            )
              .then(() => {
                uni.showToast({ title: '已授权微信提醒', icon: 'success' })
              })
              .finally(resolve)
          } else if (decision === 'reject') {
            void reportSubscribeStatus(
              'REJECTED',
              '您已拒绝本次订阅授权，可在小程序设置中重新开启后再点击授权。',
            )
              .then(() => {
                uni.showToast({ title: '未同意订阅提醒', icon: 'none' })
              })
              .finally(resolve)
          } else {
            void reportSubscribeStatus(
              'UNAVAILABLE',
              '当前模板暂不可用或被微信限制，请以应用内记录和系统闹钟为准。',
            ).finally(resolve)
          }
        },
        fail: () => {
          void reportSubscribeStatus(
            'UNAVAILABLE',
            '调用微信订阅授权未成功，已记录为不可用状态，请稍后重试。',
          )
            .then(() => {
              uni.showToast({ title: '订阅授权未完成', icon: 'none' })
            })
            .finally(resolve)
        },
      })
    })
    // #endif

    // #ifndef MP-WEIXIN
    const h5Msg = '当前运行在非微信小程序环境，暂不支持微信订阅消息授权，请进入微信小程序端授权或使用系统闹钟辅助提醒。'
    await reportSubscribeStatus('UNAVAILABLE', h5Msg)
    uni.showModal({
      title: '提醒通道说明',
      content: h5Msg,
      showCancel: false,
    })
    // #endif
  } finally {
    authorizing.value = false
  }
}

function getLogTagClass(status: MedicationRemindLogVO['sendStatus']): string {
  if (status === 'SENT') return 'is-sent'
  if (status === 'FAILED') return 'is-failed'
  return 'is-skipped'
}
</script>

<template>
  <view class="page-shell med-reminder-page">
    <AppNavBar title="用药提醒设置" :show-back="true" />

    <scroll-view scroll-y class="med-reminder-scroll">
      <PageState v-if="loading" status="loading" message="正在加载提醒配置..." />
      <PageState
        v-else-if="loadError"
        status="error"
        message="加载提醒配置失败"
        @retry="fetchData"
      />

      <view v-else class="med-reminder-body">
        <!-- 总开关卡片 -->
        <view class="rem-card rem-row-card">
          <view class="rem-row-text">
            <view class="rem-title">全部当前用药提醒</view>
            <view class="rem-sub">
              {{ activePlans.length > 0 ? `共 ${activePlans.length} 项进行中的用药计划` : '暂无进行中的用药计划' }}
            </view>
          </view>
          <switch
            :checked="allRemindEnabled"
            :disabled="activePlans.length === 0 || batchUpdating"
            color="#165DFF"
            @change="handleToggleAll"
          />
        </view>

        <!-- 微信订阅消息授权卡（PRD MED-03） -->
        <view class="rem-card">
          <view class="rem-sub-head">
            <text class="rem-title">微信订阅消息授权</text>
            <text class="rem-auth-badge" :class="`is-${summarySubscribeStatus.toLowerCase()}`">
              {{ getWxSubscribeStatusLabel(summarySubscribeStatus) }}
            </text>
          </view>
          <view class="rem-desc">
            {{
              subscribeNotice ||
                '开启并主动授权后，系统将按您的用药时间点在微信批准的模板、场景和有效次数内尝试触发提醒。'
            }}
          </view>
          <button
            class="btn-reset rem-auth-btn"
            :disabled="authorizing"
            @click="handleSubscribeAuth"
          >
            {{ authorizing ? '处理中...' : '授权 / 更新微信服务通知' }}
          </button>
        </view>

        <!-- 按药品逐条控制 -->
        <view class="rem-section-title">按药品管理提醒</view>
        <view v-if="activePlans.length === 0" class="rem-card rem-empty-text">
          暂无进行中的用药计划，请先在“我的用药”中添加。
        </view>
        <view v-else class="rem-list-card">
          <view
            v-for="plan in activePlans"
            :key="plan.id"
            class="rem-plan-item"
          >
            <view class="rem-plan-info">
              <view class="rem-plan-name">{{ plan.drugName }}</view>
              <view class="rem-plan-meta">
                {{ plan.freqLabel }} · {{ plan.remindTimes.join(' / ') }} · {{ plan.wxSubscribeLabel }}
              </view>
            </view>
            <switch
              :checked="plan.remindEnabled"
              color="#165DFF"
              @change="handleTogglePlan(plan, $event)"
            />
          </view>
        </view>

        <!-- 近期提醒触发记录 -->
        <view class="rem-section-title">近期提醒触发记录</view>
        <view v-if="remindLogs.length === 0" class="rem-card rem-empty-text">
          暂无提醒触发记录
        </view>
        <view v-else class="rem-list-card">
          <view v-for="log in remindLogs" :key="log.id" class="rem-log-item">
            <view class="rem-log-top">
              <text class="rem-log-drug">{{ log.drugName }}</text>
              <text class="rem-log-status" :class="getLogTagClass(log.sendStatus)">
                {{ log.sendStatusLabel }}
              </text>
            </view>
            <view class="rem-log-time">
              计划时间：{{ log.scheduledDate }} {{ log.scheduledTime }}
            </view>
            <view v-if="log.failReason" class="rem-log-reason">
              说明：{{ log.failReason }}
            </view>
          </view>
        </view>

        <view class="rem-safe-tip">
          <DisclaimerBar text="微信小程序暂不支持自定义系统铃声与持续震动，且订阅消息受微信次数及系统通知权限影响无法承诺必达，重要药物请配合手机系统闹钟。" />
        </view>
      </view>
    </scroll-view>
  </view>
</template>

<style lang="scss" scoped>
.med-reminder-page {
  height: 100vh;
  background-color: #F7F8FA;
}

.med-reminder-scroll {
  flex: 1;
  min-height: 0;
}

.med-reminder-body {
  padding: 12px 14px 28px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.rem-card {
  background-color: #FFFFFF;
  border-radius: 12px;
  padding: 16px;
}

.rem-row-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.rem-row-text {
  flex: 1;
  min-width: 0;
}

.rem-title {
  font-size: 15px;
  font-weight: 600;
  color: #1D2129;
}

.rem-sub {
  margin-top: 4px;
  font-size: 12px;
  color: #86909C;
}

.rem-sub-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.rem-auth-badge {
  padding: 3px 9px;
  border-radius: 999px;
  font-size: 12px;
  background-color: #F2F3F5;
  color: #4E5969;
}

.rem-auth-badge.is-accepted {
  background-color: #E8FFEA;
  color: #00A83C;
}

.rem-auth-badge.is-rejected {
  background-color: #FFF2F0;
  color: #F53F3F;
}

.rem-desc {
  margin-top: 8px;
  font-size: 13px;
  line-height: 1.55;
  color: #4E5969;
}

.rem-auth-btn {
  margin-top: 12px;
  width: 100%;
  height: 40px;
  border-radius: 999px;
  background-color: #165DFF;
  color: #FFFFFF;
  font-size: 14px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
}

.rem-auth-btn[disabled] {
  opacity: 0.65;
}

.rem-section-title {
  padding: 4px 4px 0;
  font-size: 13px;
  font-weight: 500;
  color: #86909C;
}

.rem-empty-text {
  font-size: 13px;
  color: #86909C;
  text-align: center;
}

.rem-list-card {
  background-color: #FFFFFF;
  border-radius: 12px;
  overflow: hidden;
}

.rem-plan-item {
  padding: 14px 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  border-bottom: 1px solid #F2F3F5;
}

.rem-plan-item:last-child {
  border-bottom: none;
}

.rem-plan-info {
  flex: 1;
  min-width: 0;
}

.rem-plan-name {
  font-size: 15px;
  font-weight: 500;
  color: #1D2129;
}

.rem-plan-meta {
  margin-top: 4px;
  font-size: 12px;
  color: #86909C;
}

.rem-log-item {
  padding: 12px 16px;
  border-bottom: 1px solid #F2F3F5;
}

.rem-log-item:last-child {
  border-bottom: none;
}

.rem-log-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.rem-log-drug {
  font-size: 14px;
  font-weight: 500;
  color: #1D2129;
}

.rem-log-status {
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
}

.rem-log-status.is-sent {
  background-color: #E8FFEA;
  color: #00A83C;
}

.rem-log-status.is-failed {
  background-color: #FFF2F0;
  color: #F53F3F;
}

.rem-log-status.is-skipped {
  background-color: #F2F3F5;
  color: #86909C;
}

.rem-log-time {
  margin-top: 4px;
  font-size: 12px;
  color: #86909C;
}

.rem-log-reason {
  margin-top: 3px;
  font-size: 12px;
  color: #4E5969;
}

.rem-safe-tip {
  padding-top: 4px;
}
</style>
