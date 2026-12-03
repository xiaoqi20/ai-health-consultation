<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { getAgreements, loginBySms, sendSmsCode } from '@/api/auth'
import AppNavBar from '@/components/AppNavBar.vue'
import { useAppStore } from '@/store/app'
import { useUserStore } from '@/store/user'
import {
  ICON_APPLE_WHITE,
  ICON_CHECK_WHITE,
  ICON_LOCK,
  ICON_NAV_BACK,
  ICON_NAV_CLOSE,
  ICON_PHONE,
  ICON_WECHAT_WHITE,
} from '@/utils/icons'
import { getNavBarMetrics } from '@/utils/navBar'

definePage({
  style: {
    navigationBarTitleText: '登录',
  },
})

const hasCapsule = getNavBarMetrics().hasCapsule

type LoginViewState = '03' | '04' | '10'
type ProtocolKey = 'cmcc' | 'user' | 'privacy' | 'children'

const termsVersion = ref<string>('v1.0')

const protocolDocs = ref<Record<ProtocolKey, { title: string; content: string }>>({
  cmcc: {
    title: '中国移动认证服务条款',
    content:
      '本服务由中国移动通信集团有限公司提供本机号码一键认证与安全校验能力。在您同意本条款后，系统将基于运营商网络网关核验当前设备手机号码归属，仅用于快速登录身份确认，不会留存无关通信记录。',
  },
  user: {
    title: '服务条款',
    content:
      '本服务提供的健康问答、症状与病历分析仅供健康科普与就医参考，不替代执业医师线下面诊、临床诊断或处方。',
  },
  privacy: {
    title: '隐私政策',
    content:
      '个人健康档案、检查资料与问诊记录严格按本人账户隔离存储，未经您的明确授权不会向第三方共享。',
  },
  children: {
    title: '儿童个人信息保护政策',
    content:
      '若涉及未满十四周岁未成年人的健康信息录入，须由监护人阅读并同意本保护政策后在监护下使用。',
  },
})

const userStore = useUserStore()
const appStore = useAppStore()

// 默认展示 04 手机验证码登录，支持切换至 03 一键登录与 10 更多验证方式
const viewState = ref<LoginViewState>('04')
const phone = ref<string>('')
const smsCode = ref<string>('')
const agreed = ref<boolean>(false)
const countdown = ref<number>(0)
const sendingSms = ref<boolean>(false)
const submitting = ref<boolean>(false)

// 协议阅读弹窗与短信发送确认弹窗状态
const activeProtocol = ref<ProtocolKey | null>(null)
const showSmsHelpConfirm = ref<boolean>(false)

let timer: ReturnType<typeof setInterval> | null = null

const protocolDetail = computed(() => (activeProtocol.value ? protocolDocs.value[activeProtocol.value] : null))
const displayHelpPhone = computed(() => (phone.value.trim() ? phone.value.trim() : '1590000000'))

onMounted(async () => {
  try {
    const list = await getAgreements()
    const keyMap: Record<string, ProtocolKey> = {
      TERMS: 'user',
      PRIVACY: 'privacy',
      CHILDREN_PRIVACY: 'children',
    }
    list.forEach((item) => {
      const targetKey = keyMap[item.type]
      if (targetKey) {
        protocolDocs.value[targetKey] = {
          title: item.title,
          content: item.summary,
        }
      }
      if (item.type === 'TERMS' && item.version) {
        termsVersion.value = item.version
      }
    })
  } catch {
    // 拉取失败时保留本地兜底协议文案，不阻塞登录流程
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

function handleClose(): void {
  if (userStore.isLoggedIn) {
    uni.reLaunch({ url: '/pages/ai-chat/index' })
  } else {
    uni.showToast({ title: '请先登录后使用健康服务', icon: 'none' })
  }
}

function handleRegisterTip(): void {
  uni.showToast({ title: '首版未注册手机号验证通过后将自动注册', icon: 'none' })
}

async function handleSendSms(): Promise<void> {
  if (countdown.value > 0 || sendingSms.value) return
  const cleanPhone = phone.value.trim()
  if (!/^1\d{10}$/.test(cleanPhone)) {
    uni.showToast({ title: '请输入正确的 11 位手机号', icon: 'none' })
    return
  }

  sendingSms.value = true
  try {
    const res = await sendSmsCode({ phone: cleanPhone })
    startCountdown(res.cooldownSeconds || 60)
    if (res.mockCode) {
      // 本地演示模式辅助回填并提示模拟验证码
      smsCode.value = res.mockCode
      uni.showToast({
        title: `演示验证码：${res.mockCode}（5分钟有效）`,
        icon: 'none',
        duration: 3000,
      })
    } else {
      uni.showToast({ title: '验证码已发送，请注意查收', icon: 'none' })
    }
  } finally {
    sendingSms.value = false
  }
}

async function handleSmsLogin(): Promise<void> {
  if (submitting.value) return
  if (!agreed.value) {
    uni.showToast({ title: '请先阅读并勾选同意服务条款与隐私政策', icon: 'none' })
    return
  }
  const cleanPhone = phone.value.trim()
  const cleanCode = smsCode.value.trim()
  if (!/^1\d{10}$/.test(cleanPhone)) {
    uni.showToast({ title: '请输入正确的 11 位手机号', icon: 'none' })
    return
  }
  if (!cleanCode) {
    uni.showToast({ title: '请输入短信验证码', icon: 'none' })
    return
  }

  submitting.value = true
  try {
    const res = await loginBySms({
      phone: cleanPhone,
      code: cleanCode,
      agreedTerms: true,
      termsVersion: termsVersion.value,
    })
    userStore.setAuth(res.token, res.user)
    appStore.setAgreedTermsVersion(termsVersion.value)
    uni.showToast({ title: '登录成功', icon: 'success' })
    setTimeout(() => {
      uni.reLaunch({ url: '/pages/ai-chat/index' })
    }, 300)
  } finally {
    submitting.value = false
  }
}

async function handleOneClickDemoLogin(): Promise<void> {
  if (!agreed.value) {
    uni.showToast({ title: '请先阅读并勾选同意服务条款与隐私政策', icon: 'none' })
    return
  }
  // 本地演示一键登录复用验证码登录链路（仅在返回演示验证码时自动提交）
  const demoPhone = '15900009998'
  const res = await sendSmsCode({ phone: demoPhone })
  if (!res.mockCode) {
    uni.showToast({ title: '当前未开启模拟验证码，请使用手机号验证码登录', icon: 'none' })
    viewState.value = '04'
    return
  }
  phone.value = demoPhone
  smsCode.value = res.mockCode
  await handleSmsLogin()
}

function handleQuickLogin(channel: string): void {
  if (!agreed.value) {
    uni.showToast({ title: '请先阅读并勾选同意服务条款与隐私政策', icon: 'none' })
    return
  }
  uni.showToast({ title: `${channel}快捷登录属后续扩展能力，当前请使用手机号验证码登录`, icon: 'none' })
}

function confirmProtocolAgree(): void {
  agreed.value = true
  activeProtocol.value = null
}

function confirmHelpSms(): void {
  showSmsHelpConfirm.value = false
  uni.showToast({ title: '已触发上行短信核验提示，请返回获取验证码', icon: 'none' })
  viewState.value = '04'
}
</script>

<template>
  <view class="page-shell bg-white login-page">
    <!-- 状态 03：手机号一键登录（演示视图） -->
    <template v-if="viewState === '03'">
      <AppNavBar>
        <template #left>
          <button class="btn-reset auth-nav-icon" aria-label="关闭" @click="handleClose">
            <image class="nav-close-img" :src="ICON_NAV_CLOSE" mode="aspectFit" />
          </button>
        </template>
        <template #left-extra>
          <button v-if="hasCapsule" class="btn-reset auth-nav-register" @click="handleRegisterTip">
            注册
          </button>
        </template>
        <template #right>
          <button v-if="!hasCapsule" class="btn-reset auth-nav-register" @click="handleRegisterTip">
            注册
          </button>
        </template>
      </AppNavBar>

      <view class="auth-body">
        <view class="oneclick-hero">
          <view class="oneclick-phone">159****9998</view>
          <view class="oneclick-carrier">中国移动提供认证服务</view>
        </view>

        <view class="oneclick-actions">
          <button class="btn btn-primary auth-btn" @click="handleOneClickDemoLogin">
            本机手机号一键登录
          </button>
          <button class="btn btn-soft auth-btn" @click="viewState = '04'">
            其他手机号/账号登录
          </button>
        </view>

        <view class="oneclick-tip">未注册的手机号将自动注册并登录</view>

        <view class="auth-footer">
          <view class="quick-login-divider">
            <view class="divider-line" />
            <text class="divider-text">快速登录</text>
            <view class="divider-line" />
          </view>

          <view class="quick-login-icons">
            <button
              class="btn-reset quick-icon-btn wechat"
              aria-label="微信快速登录"
              @click="handleQuickLogin('微信')"
            >
              <image class="quick-wechat-img" :src="ICON_WECHAT_WHITE" mode="aspectFit" />
            </button>
            <button
              class="btn-reset quick-icon-btn apple"
              aria-label="Apple快速登录"
              @click="handleQuickLogin('Apple')"
            >
              <image class="quick-apple-img" :src="ICON_APPLE_WHITE" mode="aspectFit" />
            </button>
          </view>

          <view class="agreement-row">
            <button
              class="btn-reset agree-checkbox"
              :class="{ checked: agreed }"
              aria-label="同意用户协议"
              @click="agreed = !agreed"
            >
              <image v-if="agreed" class="agree-check-img" :src="ICON_CHECK_WHITE" mode="aspectFit" />
            </button>
            <view class="agree-text">
              我已阅读并同意
              <text class="agree-link" @click="activeProtocol = 'cmcc'">《中国移动认证服务条款》</text>
              和AI智能医疗辅助系统
              <text class="agree-link" @click="activeProtocol = 'user'">用户协议</text>、
              <text class="agree-link" @click="activeProtocol = 'privacy'">隐私政策</text>
              以及
              <text class="agree-link" @click="activeProtocol = 'children'">儿童个人信息保护政策</text>
            </view>
          </view>
        </view>
      </view>
    </template>

    <!-- 状态 04：手机验证码登录（首版默认主入口） -->
    <template v-else-if="viewState === '04'">
      <AppNavBar>
        <template #left>
          <button class="btn-reset auth-nav-icon" aria-label="关闭" @click="handleClose">
            <image class="nav-close-img" :src="ICON_NAV_CLOSE" mode="aspectFit" />
          </button>
        </template>
        <template #left-extra>
          <button v-if="hasCapsule" class="btn-reset auth-nav-register" @click="handleRegisterTip">
            注册
          </button>
        </template>
        <template #right>
          <button v-if="!hasCapsule" class="btn-reset auth-nav-register" @click="handleRegisterTip">
            注册
          </button>
        </template>
      </AppNavBar>

      <view class="auth-body">
        <view class="auth-header">
          <view class="auth-title">手机验证码登录</view>
          <view class="auth-subtitle">未注册手机号将自动注册并登录</view>
        </view>

        <view class="auth-form">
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
              @click="handleSendSms"
            >
              {{ countdown > 0 ? `${countdown}s` : sendingSms ? '发送中' : '获取' }}
            </button>
          </view>

          <view class="auth-aux-row">
            <button class="btn-reset auth-link-btn" @click="viewState = '10'">
              收不到验证码
            </button>
          </view>

          <view class="auth-submit-wrap">
            <button
              class="btn btn-primary auth-btn"
              :class="{ disabled: submitting }"
              :disabled="submitting"
              @click="handleSmsLogin"
            >
              {{ submitting ? '登录中...' : '登录' }}
            </button>
          </view>

          <view class="auth-switch-wrap">
            <button class="btn-reset auth-link-btn switch-link" @click="viewState = '03'">
              用本机号一键演示登录
            </button>
          </view>
        </view>

        <view class="auth-footer">
          <view class="quick-login-divider">
            <view class="divider-line" />
            <text class="divider-text">快速登录</text>
            <view class="divider-line" />
          </view>

          <view class="quick-login-icons">
            <button
              class="btn-reset quick-icon-btn wechat"
              aria-label="微信快速登录"
              @click="handleQuickLogin('微信')"
            >
              <image class="quick-wechat-img" :src="ICON_WECHAT_WHITE" mode="aspectFit" />
            </button>
            <button
              class="btn-reset quick-icon-btn apple"
              aria-label="Apple快速登录"
              @click="handleQuickLogin('Apple')"
            >
              <image class="quick-apple-img" :src="ICON_APPLE_WHITE" mode="aspectFit" />
            </button>
          </view>

          <view class="agreement-row">
            <button
              class="btn-reset agree-checkbox"
              :class="{ checked: agreed }"
              aria-label="同意用户协议"
              @click="agreed = !agreed"
            >
              <image v-if="agreed" class="agree-check-img" :src="ICON_CHECK_WHITE" mode="aspectFit" />
            </button>
            <view class="agree-text">
              我已阅读并同意
              <text class="agree-link" @click="activeProtocol = 'cmcc'">《中国移动认证服务条款》</text>
              和AI智能医疗辅助系统
              <text class="agree-link" @click="activeProtocol = 'user'">用户协议</text>、
              <text class="agree-link" @click="activeProtocol = 'privacy'">隐私政策</text>
              以及
              <text class="agree-link" @click="activeProtocol = 'children'">儿童个人信息保护政策</text>
            </view>
          </view>
        </view>
      </view>
    </template>

    <!-- 状态 10：收不到验证码 / 更多验证方式 -->
    <template v-else>
      <AppNavBar>
        <template #left>
          <button class="btn-reset auth-nav-icon" aria-label="返回" @click="viewState = '04'">
            <image class="nav-back-img" :src="ICON_NAV_BACK" mode="aspectFit" />
          </button>
        </template>
      </AppNavBar>

      <view class="auth-body">
        <view class="auth-header compact-top">
          <view class="auth-title">更多验证方式</view>
          <view class="auth-info-lines">
            <view>如果您收不到验证码，请用手机号码</view>
            <view>{{ displayHelpPhone }} 发送短信</view>
            <view>
              <text class="sms-code-hl">xxx</text> 至 <text class="sms-target-num">10691209394485789</text>
            </view>
          </view>
        </view>

        <view class="auth-submit-wrap lg-gap">
          <button class="btn btn-primary auth-btn" @click="showSmsHelpConfirm = true">
            发送短信
          </button>
        </view>
      </view>
    </template>

    <!-- 协议阅读弹窗 -->
    <view v-if="protocolDetail" class="dialog-mask" @click="activeProtocol = null">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body protocol-dialog-body">
          <view class="dialog-title">{{ protocolDetail.title }}</view>
          <scroll-view scroll-y class="protocol-scroll">
            <text class="dialog-desc">{{ protocolDetail.content }}</text>
          </scroll-view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="activeProtocol = null">关闭</button>
          <button class="dialog-btn primary" @click="confirmProtocolAgree">
            同意并继续
          </button>
        </view>
      </view>
    </view>

    <!-- 收不到验证码确认弹窗 -->
    <view v-if="showSmsHelpConfirm" class="dialog-mask" @click="showSmsHelpConfirm = false">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">短信发送提示</view>
          <view class="dialog-desc">
            已为您生成验证短信内容 xxx，收件号码 10691209394485789，请确认发送。
          </view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="showSmsHelpConfirm = false">取消</button>
          <button class="dialog-btn primary" @click="confirmHelpSms">确认发送</button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
/* 1:1 复刻 static/css/auth.css */
.login-page {
  min-height: 100vh;
}

.auth-nav-icon {
  width: 28px;
  height: 28px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.nav-close-img {
  width: 20px;
  height: 20px;
}

.nav-back-img {
  width: 20px;
  height: 20px;
}

.auth-nav-register {
  font-size: 15px;
  font-weight: 400;
  color: var(--primary);
  padding: 4px 2px;
  white-space: nowrap;
  flex-shrink: 0;
}

.auth-body {
  flex: 1;
  display: flex;
  flex-direction: column;
  padding: 0 32px;
}

/* ==================== 一键登录页（state=03） ==================== */
.oneclick-hero {
  margin-top: 58px;
  text-align: center;
}

.oneclick-phone {
  font-size: 26px;
  font-weight: 500;
  color: var(--text-1);
  line-height: 36px;
  letter-spacing: 0.4px;
}

.oneclick-carrier {
  margin-top: 8px;
  font-size: 13px;
  color: var(--text-3);
  line-height: 18px;
}

.oneclick-actions {
  margin-top: 52px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.auth-btn {
  height: 46px;
  font-size: 15px;
  font-weight: 500;
  border-radius: var(--radius-pill);
}

.oneclick-tip {
  margin-top: 28px;
  text-align: center;
  font-size: 12px;
  color: #9CA3AF;
  line-height: 18px;
}

/* ==================== 通用标题区（state=04/10） ==================== */
.auth-header {
  margin-top: 42px;
  text-align: center;
}

.auth-header.compact-top {
  margin-top: 46px;
}

.auth-title {
  font-size: 24px;
  font-weight: 500;
  color: var(--text-1);
  line-height: 34px;
}

.auth-subtitle {
  margin-top: 10px;
  font-size: 13px;
  color: var(--text-3);
  line-height: 20px;
}

.auth-info-lines {
  margin-top: 16px;
  text-align: center;
  font-size: 14px;
  color: var(--text-3);
  line-height: 1.85;
}

.sms-code-hl {
  color: var(--primary);
  font-weight: 500;
}

.sms-target-num {
  color: var(--text-2);
}

/* ==================== 胶囊表单输入区 ==================== */
.auth-form {
  margin-top: 32px;
}

.auth-input-pill {
  display: flex;
  align-items: center;
  height: 46px;
  padding: 0 18px;
  background-color: var(--bg-input);
  border-radius: var(--radius-pill);
  border: 1px solid transparent;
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
  line-height: 1;
}

.auth-input {
  flex: 1;
  min-width: 0;
  height: 24px;
  font-size: 15px;
  color: var(--text-1);
  line-height: 22px;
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
  font-weight: 400;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.code-send-btn.counting {
  border-color: #C9CDD4;
  color: var(--text-3);
}

.auth-aux-row {
  margin-top: 12px;
  display: flex;
  justify-content: flex-end;
}

.auth-link-btn {
  color: var(--primary);
  font-size: 13px;
  line-height: 18px;
  padding: 2px 0;
}

.auth-submit-wrap {
  margin-top: 24px;
}

.auth-submit-wrap.lg-gap {
  margin-top: 34px;
}

.auth-switch-wrap {
  margin-top: 22px;
  text-align: center;
}

.switch-link {
  font-size: 14px;
  line-height: 20px;
}

/* ==================== 底部快速登录与用户协议 ==================== */
.auth-footer {
  margin-top: auto;
  padding-top: 20px;
  padding-bottom: 28px;
}

.quick-login-divider {
  display: flex;
  align-items: center;
  gap: 14px;
}

.divider-line {
  flex: 1;
  height: 1px;
  background-color: var(--border-color);
}

.divider-text {
  font-size: 14px;
  color: var(--text-2);
  white-space: nowrap;
}

.quick-login-icons {
  margin-top: 22px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 84px;
}

.quick-icon-btn {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.quick-icon-btn.wechat {
  background-color: #07C160;
}

.quick-icon-btn.apple {
  background-color: #000000;
}

.quick-wechat-img {
  width: 26px;
  height: 22px;
}

.quick-apple-img {
  width: 20px;
  height: 24px;
}

.agreement-row {
  margin-top: 40px;
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 0 4px;
}

.agree-checkbox {
  flex: none;
  width: 16px;
  height: 16px;
  margin-top: 2px;
  border-radius: 50%;
  border: 1.5px solid #C9CDD4;
  background-color: #FFFFFF;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.agree-checkbox.checked {
  border-color: var(--primary);
  background-color: var(--primary);
}

.agree-check-img {
  width: 10px;
  height: 8px;
}

.agree-text {
  flex: 1;
  font-size: 12px;
  line-height: 1.6;
  color: #B5BAC2;
}

.agree-link {
  color: #4E5969;
}

.protocol-dialog-body {
  text-align: left;
}

.protocol-dialog-body .dialog-title {
  text-align: center;
  margin-bottom: 10px;
}

.protocol-scroll {
  max-height: 220px;
}
</style>
