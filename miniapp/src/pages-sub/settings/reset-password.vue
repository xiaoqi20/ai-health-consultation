<script setup lang="ts">
import { onLoad } from '@dcloudio/uni-app'
import { computed, onUnmounted, ref } from 'vue'
import { resetPassword, sendSmsCode, verifyResetPasswordCode } from '@/api/auth'
import AppNavBar from '@/components/AppNavBar.vue'
import { ICON_EYE_OFF, ICON_EYE_ON, ICON_LOCK, ICON_PHONE } from '@/utils/icons'
import { validateLoginPassword } from '@/utils/password'

definePage({
  style: {
    navigationBarTitleText: '找回密码',
  },
})

const step = ref<1 | 2 | 3>(1)
const phone = ref<string>('')
const smsCode = ref<string>('')
const resetTicket = ref<string>('')
const newPassword = ref<string>('')
const confirmPassword = ref<string>('')
const showNewPassword = ref<boolean>(false)
const showConfirmPassword = ref<boolean>(false)

const countdown = ref<number>(0)
const sendingSms = ref<boolean>(false)
const submitting = ref<boolean>(false)
const showHelpModal = ref<boolean>(false)

let timer: ReturnType<typeof setInterval> | null = null

const maskedPhone = computed(() => {
  const clean = phone.value.trim()
  if (/^1\d{10}$/.test(clean)) {
    return `${clean.slice(0, 3)}****${clean.slice(7)}`
  }
  return clean
})

onLoad((query) => {
  if (typeof query?.phone === 'string' && /^1\d{10}$/.test(query.phone.trim())) {
    phone.value = query.phone.trim()
  }
})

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

async function sendResetSms(enterStep2: boolean): Promise<void> {
  if (sendingSms.value) return
  if (countdown.value > 0) {
    if (enterStep2) step.value = 2
    return
  }
  const cleanPhone = phone.value.trim()
  if (!/^1\d{10}$/.test(cleanPhone)) {
    uni.showToast({ title: '请输入正确的 11 位手机号', icon: 'none' })
    return
  }

  sendingSms.value = true
  try {
    const res = await sendSmsCode({ phone: cleanPhone, scene: 'RESET_PASSWORD' })
    startCountdown(res.cooldownSeconds || 60)
    if (res.mockCode) {
      smsCode.value = res.mockCode
      uni.showToast({
        title: `演示验证码：${res.mockCode}（5分钟有效）`,
        icon: 'none',
        duration: 3000,
      })
    } else {
      uni.showToast({ title: '验证码已发送，请注意查收', icon: 'none' })
    }
    if (enterStep2) {
      step.value = 2
    }
  } finally {
    sendingSms.value = false
  }
}

async function handleVerifyCode(): Promise<void> {
  if (submitting.value) return
  const cleanPhone = phone.value.trim()
  const cleanCode = smsCode.value.trim()
  if (!/^\d{6}$/.test(cleanCode)) {
    uni.showToast({ title: '请输入 6 位数字验证码', icon: 'none' })
    return
  }

  submitting.value = true
  try {
    const res = await verifyResetPasswordCode({ phone: cleanPhone, code: cleanCode })
    resetTicket.value = res.resetTicket
    step.value = 3
  } finally {
    submitting.value = false
  }
}

async function handleResetSubmit(): Promise<void> {
  if (submitting.value) return
  const cleanPhone = phone.value.trim()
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
    await resetPassword({
      phone: cleanPhone,
      resetTicket: resetTicket.value,
      newPassword: newPassword.value,
    })
    uni.showToast({ title: '密码重置成功，请登录', icon: 'success' })
    setTimeout(() => {
      uni.redirectTo({ url: `/pages/login/index?state=05&phone=${cleanPhone}` })
    }, 450)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <view class="page-shell bg-white reset-page">
    <AppNavBar :title="step === 1 ? '找回密码' : step === 2 ? '手机验证' : '设置新密码'" :show-back="true" />

    <view class="reset-body">
      <!-- 步骤 1：输入手机号 -->
      <template v-if="step === 1">
        <view class="reset-header">
          <view class="reset-title">找回密码</view>
          <view class="reset-sub">请输入您注册时绑定的手机号以接收验证码</view>
        </view>

        <view class="reset-form">
          <view class="auth-input-pill">
            <image class="auth-input-icon" :src="ICON_PHONE" mode="aspectFit" />
            <text class="auth-area-code">+86</text>
            <input
              v-model="phone"
              class="auth-input"
              type="number"
              :maxlength="11"
              placeholder="请输入11位手机号"
              placeholder-style="color: #B9BEC7;"
            />
          </view>

          <view class="reset-submit-wrap">
            <button
              class="btn btn-primary reset-btn"
              :disabled="sendingSms"
              @click="sendResetSms(true)"
            >
              {{ sendingSms ? '发送中...' : '下一步' }}
            </button>
          </view>
        </view>
      </template>

      <!-- 步骤 2：手机验证码核验 -->
      <template v-else-if="step === 2">
        <view class="reset-header">
          <view class="reset-title">手机找回</view>
          <view class="reset-desc-lines">
            <view>短信验证码已经发送至您的手机号</view>
            <view class="reset-phone-hl">+86 {{ maskedPhone }}</view>
            <view class="reset-muted">5 分钟内有效，请尽快使用</view>
          </view>
        </view>

        <view class="reset-form">
          <view class="auth-input-pill has-code-btn">
            <image class="auth-input-icon" :src="ICON_LOCK" mode="aspectFit" />
            <input
              v-model="smsCode"
              class="auth-input"
              type="number"
              :maxlength="6"
              placeholder="请输入验证码"
              placeholder-style="color: #B9BEC7;"
            />
            <button
              class="btn-reset code-send-btn"
              :class="{ counting: countdown > 0 || sendingSms }"
              :disabled="countdown > 0 || sendingSms"
              @click="sendResetSms(false)"
            >
              {{ countdown > 0 ? `${countdown}s` : sendingSms ? '发送中' : '获取' }}
            </button>
          </view>

          <view class="reset-aux-row">
            <button class="btn-reset aux-link-btn" @click="step = 1">更换手机号</button>
            <button class="btn-reset aux-link-btn" @click="showHelpModal = true">收不到验证码</button>
          </view>

          <view class="reset-submit-wrap">
            <button
              class="btn btn-primary reset-btn"
              :disabled="submitting"
              @click="handleVerifyCode"
            >
              {{ submitting ? '验证中...' : '下一步' }}
            </button>
          </view>
        </view>
      </template>

      <!-- 步骤 3：设置新密码 -->
      <template v-else>
        <view class="reset-header">
          <view class="reset-title">重置登录密码</view>
          <view class="reset-sub">找回手机号：+86 {{ maskedPhone }}</view>
        </view>

        <view class="reset-form">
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
              aria-label="显示或隐藏密码"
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

          <view class="reset-submit-wrap">
            <button
              class="btn btn-primary reset-btn"
              :disabled="submitting"
              @click="handleResetSubmit"
            >
              {{ submitting ? '提交中...' : '确定' }}
            </button>
          </view>
        </view>
      </template>
    </view>

    <!-- 收不到验证码帮助弹窗 -->
    <view v-if="showHelpModal" class="dialog-mask" @click="showHelpModal = false">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">收不到验证码说明</view>
          <view class="dialog-desc">
            请核对手机号是否正确，确保手机未拦截 1069 开头服务短信；若 60 秒倒计时结束仍未收到，可点击重新获取。
          </view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn primary" @click="showHelpModal = false">我知道了</button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.reset-page {
  min-height: 100vh;
}

.reset-body {
  flex: 1;
  padding: 28px 32px 32px;
}

.reset-header {
  margin-top: 18px;
  text-align: center;
}

.reset-title {
  font-size: 24px;
  font-weight: 500;
  color: var(--text-1);
  line-height: 34px;
}

.reset-sub {
  margin-top: 10px;
  font-size: 13px;
  color: var(--text-3);
  line-height: 20px;
}

.reset-desc-lines {
  margin-top: 14px;
  font-size: 14px;
  color: var(--text-3);
  line-height: 1.8;
}

.reset-phone-hl {
  color: var(--text-1);
  font-weight: 500;
}

.reset-muted {
  font-size: 12px;
  color: #9CA3AF;
}

.reset-form {
  margin-top: 32px;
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

.auth-input-icon {
  flex: none;
  width: 16px;
  height: 16px;
  margin-right: 10px;
}

.auth-area-code {
  flex: none;
  font-size: 15px;
  color: var(--text-1);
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

.reset-aux-row {
  margin-top: 12px;
  display: flex;
  justify-content: space-between;
}

.aux-link-btn {
  color: var(--primary);
  font-size: 13px;
}

.reset-submit-wrap {
  margin-top: 30px;
}

.reset-btn {
  height: 46px;
  font-size: 15px;
  font-weight: 500;
  border-radius: var(--radius-pill);
}
</style>
