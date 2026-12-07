<script setup lang="ts">
import { computed, onUnmounted, ref } from 'vue'
import { sendChangePasswordSms, updateUserPassword } from '@/api/user'
import AppNavBar from '@/components/AppNavBar.vue'
import { useUserStore } from '@/store/user'
import type { UpdatePasswordMode } from '@/types/auth'
import { ICON_EYE_OFF, ICON_EYE_ON, ICON_LOCK, ICON_PHONE } from '@/utils/icons'
import { validateLoginPassword } from '@/utils/password'

definePage({
  style: {
    navigationBarTitleText: '密码管理',
  },
})

const userStore = useUserStore()
const hasPassword = computed(() => Boolean(userStore.userInfo?.hasPassword))
const phoneMasked = computed(() => userStore.userInfo?.phoneMasked || '当前绑定手机号')

// 已设置密码时支持原密码与短信验证码两种校验切换；未设置密码固定走短信设密
const verifyTab = ref<'OLD' | 'SMS'>('OLD')
const oldPassword = ref<string>('')
const smsCode = ref<string>('')
const newPassword = ref<string>('')
const confirmPassword = ref<string>('')

const showOldPassword = ref<boolean>(false)
const showNewPassword = ref<boolean>(false)
const showConfirmPassword = ref<boolean>(false)

const countdown = ref<number>(0)
const sendingSms = ref<boolean>(false)
const submitting = ref<boolean>(false)

let timer: ReturnType<typeof setInterval> | null = null

const pageTitle = computed(() => (hasPassword.value ? '修改密码' : '设置密码'))

onUnmounted(() => {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
})

function startCountdown(seconds: number): void {
  if (timer) clearInterval(timer)
  countdown.value = seconds
  timer = setInterval(() => {
    if (countdown.value <= 1) {
      countdown.value = 0
      if (timer) {
        clearInterval(timer)
        timer = null
      }
      return
    }
    countdown.value -= 1
  }, 1000)
}

async function handleSendSms(): Promise<void> {
  if (countdown.value > 0 || sendingSms.value) return
  sendingSms.value = true
  try {
    const res = await sendChangePasswordSms()
    startCountdown(res.cooldownSeconds || 60)
    if (res.mockCode) {
      smsCode.value = res.mockCode
      uni.showToast({
        title: `演示验证码：${res.mockCode}（5分钟有效）`,
        icon: 'none',
        duration: 3000,
      })
    } else {
      uni.showToast({ title: '验证码已发送至当前绑定手机号', icon: 'none' })
    }
  } finally {
    sendingSms.value = false
  }
}

async function handleSubmit(): Promise<void> {
  if (submitting.value) return

  let mode: UpdatePasswordMode = 'SET_BY_SMS'
  if (hasPassword.value) {
    mode = verifyTab.value === 'OLD' ? 'CHANGE_BY_OLD' : 'CHANGE_BY_SMS'
  }

  if (mode === 'CHANGE_BY_OLD') {
    if (!oldPassword.value) {
      uni.showToast({ title: '请输入原登录密码', icon: 'none' })
      return
    }
  } else {
    if (!/^\d{6}$/.test(smsCode.value.trim())) {
      uni.showToast({ title: '请输入 6 位数字验证码', icon: 'none' })
      return
    }
  }

  const pwdError = validateLoginPassword(newPassword.value)
  if (pwdError) {
    uni.showToast({ title: pwdError, icon: 'none' })
    return
  }
  if (newPassword.value !== confirmPassword.value) {
    uni.showToast({ title: '两次输入的新密码不一致', icon: 'none' })
    return
  }

  submitting.value = true
  try {
    await updateUserPassword({
      mode,
      oldPassword: mode === 'CHANGE_BY_OLD' ? oldPassword.value : undefined,
      smsCode: mode !== 'CHANGE_BY_OLD' ? smsCode.value.trim() : undefined,
      newPassword: newPassword.value,
    })
    uni.showToast({ title: '密码已更新，请重新登录', icon: 'success' })
    setTimeout(() => {
      userStore.clearAuth()
      uni.reLaunch({ url: '/pages/login/index?state=05' })
    }, 500)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <view class="page-shell bg-white pwd-page">
    <AppNavBar :title="pageTitle" :show-back="true" />

    <view class="pwd-body">
      <view class="pwd-header">
        <view class="pwd-title">{{ pageTitle }}</view>
        <view class="pwd-subtitle">
          {{ hasPassword ? '修改密码后需使用新密码重新登录' : '设置登录密码后可使用手机号+密码快捷登录' }}
        </view>
      </view>

      <!-- 已设置密码时提供原密码 / 短信验证码双校验切换 -->
      <view v-if="hasPassword" class="mode-tabs">
        <button
          class="btn-reset mode-tab"
          :class="{ active: verifyTab === 'OLD' }"
          @click="verifyTab = 'OLD'"
        >
          原密码验证
        </button>
        <button
          class="btn-reset mode-tab"
          :class="{ active: verifyTab === 'SMS' }"
          @click="verifyTab = 'SMS'"
        >
          短信验证码验证
        </button>
      </view>

      <view class="pwd-form">
        <!-- 仅短信模式或首次设密时只读展示当前绑定脱敏手机号并发送验证码 -->
        <template v-if="!hasPassword || verifyTab === 'SMS'">
          <view class="auth-input-pill readonly-pill">
            <image class="auth-input-icon" :src="ICON_PHONE" mode="aspectFit" />
            <text class="readonly-phone">{{ phoneMasked }}</text>
            <text class="readonly-tag">当前绑定号</text>
          </view>

          <view class="auth-input-pill has-code-btn">
            <image class="auth-input-icon" :src="ICON_LOCK" mode="aspectFit" />
            <input
              v-model="smsCode"
              class="auth-input"
              type="number"
              :maxlength="6"
              placeholder="请输入短信验证码"
              placeholder-style="color: #B9BEC7;"
            />
            <button
              class="btn-reset code-send-btn"
              :class="{ counting: countdown > 0 || sendingSms }"
              :disabled="countdown > 0 || sendingSms"
              @click="handleSendSms"
            >
              {{ countdown > 0 ? `${countdown}s` : sendingSms ? '发送中' : '获取' }}
            </button>
          </view>
        </template>

        <!-- 原密码验证输入框 -->
        <template v-else>
          <view class="auth-input-pill">
            <image class="auth-input-icon" :src="ICON_LOCK" mode="aspectFit" />
            <input
              v-model="oldPassword"
              class="auth-input"
              type="text"
              :password="!showOldPassword"
              :maxlength="20"
              placeholder="请输入原登录密码"
              placeholder-style="color: #B9BEC7;"
            />
            <button
              class="btn-reset pwd-toggle-btn"
              aria-label="显示或隐藏原密码"
              @click="showOldPassword = !showOldPassword"
            >
              <image class="pwd-eye-img" :src="showOldPassword ? ICON_EYE_ON : ICON_EYE_OFF" mode="aspectFit" />
            </button>
          </view>
        </template>

        <!-- 新密码与确认密码 -->
        <view class="auth-input-pill">
          <image class="auth-input-icon" :src="ICON_LOCK" mode="aspectFit" />
          <input
            v-model="newPassword"
            class="auth-input"
            type="text"
            :password="!showNewPassword"
            :maxlength="20"
            placeholder="请输入8~20位字母数字新密码"
            placeholder-style="color: #B9BEC7;"
          />
          <button
            class="btn-reset pwd-toggle-btn"
            aria-label="显示或隐藏新密码"
            @click="showNewPassword = !showNewPassword"
          >
            <image class="pwd-eye-img" :src="showNewPassword ? ICON_EYE_ON : ICON_EYE_OFF" mode="aspectFit" />
          </button>
        </view>

        <view class="auth-input-pill">
          <image class="auth-input-icon" :src="ICON_LOCK" mode="aspectFit" />
          <input
            v-model="confirmPassword"
            class="auth-input"
            type="text"
            :password="!showConfirmPassword"
            :maxlength="20"
            placeholder="请再次确认新密码"
            placeholder-style="color: #B9BEC7;"
          />
          <button
            class="btn-reset pwd-toggle-btn"
            aria-label="显示或隐藏确认密码"
            @click="showConfirmPassword = !showConfirmPassword"
          >
            <image class="pwd-eye-img" :src="showConfirmPassword ? ICON_EYE_ON : ICON_EYE_OFF" mode="aspectFit" />
          </button>
        </view>

        <view class="pwd-rule-tip">密码需为 8~20 位，且同时包含英文字母与数字，不可含空格</view>

        <view class="pwd-submit-wrap">
          <button
            class="btn btn-primary pwd-btn"
            :disabled="submitting"
            @click="handleSubmit"
          >
            {{ submitting ? '保存中...' : '确认保存' }}
          </button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.pwd-page {
  min-height: 100vh;
}

.pwd-body {
  flex: 1;
  padding: 24px 28px 32px;
}

.pwd-header {
  margin-top: 12px;
  text-align: center;
}

.pwd-title {
  font-size: 22px;
  font-weight: 500;
  color: var(--text-1);
}

.pwd-subtitle {
  margin-top: 8px;
  font-size: 13px;
  color: var(--text-3);
}

.mode-tabs {
  margin-top: 24px;
  display: flex;
  background-color: var(--bg-input);
  border-radius: var(--radius-pill);
  padding: 4px;
}

.mode-tab {
  flex: 1;
  height: 36px;
  border-radius: var(--radius-pill);
  font-size: 14px;
  color: var(--text-2);
  display: flex;
  align-items: center;
  justify-content: center;
}

.mode-tab.active {
  background-color: #FFFFFF;
  color: var(--primary);
  font-weight: 500;
  box-shadow: 0 2px 6px rgba(15, 23, 42, 0.06);
}

.pwd-form {
  margin-top: 24px;
}

.auth-input-pill {
  display: flex;
  align-items: center;
  height: 46px;
  padding: 0 18px;
  background-color: var(--bg-input);
  border-radius: var(--radius-pill);
}

.auth-input-pill + .auth-input-pill {
  margin-top: 14px;
}

.auth-input-pill.has-code-btn {
  padding-right: 10px;
}

.readonly-pill {
  justify-content: flex-start;
  background-color: #F2F4F8;
}

.readonly-phone {
  flex: 1;
  font-size: 15px;
  color: var(--text-2);
}

.readonly-tag {
  font-size: 12px;
  color: var(--text-3);
}

.auth-input-icon {
  flex: none;
  width: 16px;
  height: 16px;
  margin-right: 10px;
}

.auth-input {
  flex: 1;
  min-width: 0;
  height: 24px;
  font-size: 15px;
  color: var(--text-1);
}

.pwd-toggle-btn {
  flex: none;
  width: 28px;
  height: 28px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  margin-left: 6px;
}

.pwd-eye-img {
  width: 18px;
  height: 18px;
}

.code-send-btn {
  flex: none;
  min-width: 72px;
  height: 28px;
  padding: 0 14px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--primary);
  background-color: transparent;
  color: var(--primary);
  font-size: 13px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.code-send-btn.counting {
  border-color: #C9CDD4;
  color: var(--text-3);
}

.pwd-rule-tip {
  margin-top: 12px;
  font-size: 12px;
  color: var(--text-3);
  padding-left: 6px;
}

.pwd-submit-wrap {
  margin-top: 28px;
}

.pwd-btn {
  height: 46px;
  font-size: 15px;
  font-weight: 500;
  border-radius: var(--radius-pill);
}
</style>
