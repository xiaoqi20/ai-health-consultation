<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getAgreements } from '@/api/auth'
import AppNavBar from '@/components/AppNavBar.vue'
import type { AgreementInfoVO } from '@/types/auth'
import { ICON_ARROW_RIGHT_GRAY } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '关于我们',
  },
})

interface PolicyDoc {
  title: string
  version: string
  content: string
}

const policyMap = ref<Record<'TERMS' | 'PRIVACY' | 'CHILDREN_PRIVACY', PolicyDoc>>({
  TERMS: {
    title: '服务条款',
    version: 'v1.0',
    content:
      '本应用（AI 健康问诊）提供的智能健康问答、症状参考、档案记录与资料库管理功能仅用于日常健康管理与健康信息参考，不构成医疗诊断、处方或急救服务。如出现剧烈疼痛、持续高热、呼吸困难等急危症状，请立即前往医院就诊。',
  },
  PRIVACY: {
    title: '隐私政策',
    version: 'v1.0',
    content:
      '我们严格遵循最小必要原则收集和存储您的手机号、个人健康档案与上传的资料文件。所有个人健康数据均采用受鉴权的隔离访问机制，未经您的明确授权不会对外共享或用于无关用途。',
  },
  CHILDREN_PRIVACY: {
    title: '儿童个人信息保护政策',
    version: 'v1.0',
    content:
      '若涉及未满十四周岁未成年人的健康信息录入，须由监护人阅读并同意本保护政策后在监护下使用。我们将严格遵循最小必要与数据隔离原则保护未成年人信息安全。',
  },
})

const activePolicy = ref<PolicyDoc | null>(null)

onMounted(async () => {
  try {
    const list = await getAgreements()
    list.forEach((item: AgreementInfoVO) => {
      if (item.type === 'TERMS' || item.type === 'PRIVACY' || item.type === 'CHILDREN_PRIVACY') {
        policyMap.value[item.type] = {
          title: item.title,
          version: item.version,
          content: item.summary,
        }
      }
    })
  } catch {
    // 静默使用本地兜底文案，不打断查看
  }
})

function openPolicy(type: 'TERMS' | 'PRIVACY' | 'CHILDREN_PRIVACY'): void {
  activePolicy.value = policyMap.value[type]
}
</script>

<template>
  <view class="page-shell about-page">
    <AppNavBar title="关于我们" :show-back="true" />

    <view class="about-body">
      <view class="about-brand">
        <view class="about-app-name">健康问诊APP</view>
        <view class="about-design-note">Arco Design移动端组件库设计</view>
        <view class="about-version">V.1.0.0</view>
      </view>

      <view class="settings-card">
        <button class="btn-reset settings-row" @click="openPolicy('TERMS')">
          <text class="settings-row-label">服务条款</text>
          <image class="settings-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
        </button>

        <button class="btn-reset settings-row has-divider" @click="openPolicy('PRIVACY')">
          <text class="settings-row-label">隐私政策</text>
          <image class="settings-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
        </button>

        <button class="btn-reset settings-row has-divider" @click="openPolicy('CHILDREN_PRIVACY')">
          <text class="settings-row-label">儿童个人信息保护政策</text>
          <image class="settings-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
        </button>
      </view>
    </view>

    <!-- 条款与政策弹窗 -->
    <view v-if="activePolicy" class="dialog-mask" @click="activePolicy = null">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">{{ activePolicy.title }}（{{ activePolicy.version }}）</view>
          <scroll-view scroll-y class="policy-modal-desc">
            <text>{{ activePolicy.content }}</text>
          </scroll-view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn primary" @click="activePolicy = null">
            我知道了
          </button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
/* 1:1 复刻 static/css/mine.css 关于我们 */
.about-page {
  height: 100vh;
  background-color: var(--bg-page);
}

.about-body {
  flex: 1;
  min-height: 0;
  padding: 0 16px;
}

.about-brand {
  padding-top: 44px;
  padding-bottom: 36px;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
}

.about-app-name {
  font-size: 24px;
  font-weight: 500;
  color: var(--primary);
  line-height: 32px;
}

.about-design-note {
  margin-top: 12px;
  font-size: 14px;
  color: var(--text-3);
  line-height: 20px;
}

.about-version {
  margin-top: 14px;
  font-size: 15px;
  color: var(--text-3);
  line-height: 20px;
}

.settings-card {
  background-color: var(--bg-card);
  border-radius: 12px;
  overflow: hidden;
}

.settings-row {
  width: 100%;
  padding: 14px 16px;
  min-height: 54px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  background-color: var(--bg-card);
  position: relative;
}

.settings-row.has-divider::before {
  content: '';
  position: absolute;
  top: 0;
  left: 16px;
  right: 16px;
  height: 1px;
  background-color: var(--divider-color);
}

.settings-row-label {
  font-size: 16px;
  color: var(--text-1);
}

.settings-arrow {
  width: 16px;
  height: 16px;
}

.policy-modal-desc {
  max-height: 220px;
  text-align: left;
  font-size: 13px;
  color: var(--text-2);
  line-height: 1.65;
}
</style>
