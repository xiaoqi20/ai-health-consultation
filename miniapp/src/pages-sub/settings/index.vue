<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { logout } from '@/api/auth'
import {
  bindCurrentUserWechat,
  getCurrentUser,
  unbindCurrentUserWechat,
  updateUserProfile,
  uploadUserAvatar,
} from '@/api/user'
import AppNavBar from '@/components/AppNavBar.vue'
import { useUserStore } from '@/store/user'
import { ICON_ARROW_RIGHT_GRAY } from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '设置',
  },
})

const userStore = useUserStore()
const profile = computed(() => userStore.userInfo)

const showNicknameDialog = ref<boolean>(false)
const nicknameDraft = ref<string>('')
const saving = ref<boolean>(false)
const uploadingAvatar = ref<boolean>(false)
const wxOperating = ref<boolean>(false)

const MAX_AVATAR_BYTES = 5 * 1024 * 1024

onShow(async () => {
  try {
    const latest = await getCurrentUser()
    userStore.updateProfile(latest)
  } catch {
    // 刷新失败时保留本地已缓存的用户信息
  }
})

function handleChooseAvatar(): void {
  if (uploadingAvatar.value) return
  uni.showActionSheet({
    itemList: ['拍照', '从手机相册选择'],
    success(res) {
      const sourceType: ('camera' | 'album')[] = res.tapIndex === 0 ? ['camera'] : ['album']
      uni.chooseImage({
        count: 1,
        sourceType,
        sizeType: ['compressed'],
        async success(imgRes) {
          const tempPath = imgRes.tempFilePaths[0]
          if (!tempPath) return
          const pickedFile = Array.isArray(imgRes.tempFiles) ? imgRes.tempFiles[0] : undefined
          if (pickedFile && 'size' in pickedFile && typeof pickedFile.size === 'number' && pickedFile.size > MAX_AVATAR_BYTES) {
            uni.showToast({ title: '头像图片大小不能超过 5MB', icon: 'none' })
            return
          }
          uploadingAvatar.value = true
          try {
            const updated = await uploadUserAvatar(tempPath)
            userStore.updateProfile(updated)
            uni.showToast({ title: '头像已更新', icon: 'success' })
          } catch {
            // 错误已由 http.ts 统一提示
          } finally {
            uploadingAvatar.value = false
          }
        },
        fail() {
          uni.showToast({ title: '已取消选择头像', icon: 'none' })
        },
      })
    },
  })
}

function openNicknameDialog(): void {
  nicknameDraft.value = profile.value?.nickname || ''
  showNicknameDialog.value = true
}

async function saveNickname(): Promise<void> {
  if (saving.value) return
  const nextName = nicknameDraft.value.trim()
  if (!nextName) {
    uni.showToast({ title: '昵称不能为空', icon: 'none' })
    return
  }

  saving.value = true
  try {
    const updated = await updateUserProfile({ nickname: nextName })
    userStore.updateProfile(updated)
    showNicknameDialog.value = false
    uni.showToast({ title: '昵称已更新', icon: 'success' })
  } finally {
    saving.value = false
  }
}

function goChangePassword(): void {
  uni.navigateTo({ url: '/pages-sub/settings/change-password' })
}

async function getWxBindCode(): Promise<string | null> {
  // #ifdef MP-WEIXIN
  return await new Promise<string | null>((resolve) => {
    uni.login({
      provider: 'weixin',
      success(res) {
        if (res.code) {
          resolve(res.code)
        } else {
          uni.showToast({ title: '未获取到微信授权凭证，请重试', icon: 'none' })
          resolve(null)
        }
      },
      fail() {
        uni.showToast({ title: '已取消微信授权', icon: 'none' })
        resolve(null)
      },
    })
  })
  // #endif

  // #ifndef MP-WEIXIN
  return `h5_mock_wx_bind_${profile.value?.userId || 'user'}`
  // #endif
}

function handleWechatBindAction(): void {
  if (wxOperating.value) return
  if (profile.value?.wxBound) {
    uni.showModal({
      title: '解绑微信账号',
      content: '解绑后将无法使用该微信快捷登录，仍可使用手机号登录，确定解绑吗？',
      confirmColor: '#165DFF',
      async success(res) {
        if (!res.confirm) return
        wxOperating.value = true
        try {
          const updated = await unbindCurrentUserWechat()
          userStore.updateProfile(updated)
          uni.showToast({ title: '已解绑微信账号', icon: 'success' })
        } finally {
          wxOperating.value = false
        }
      },
    })
    return
  }

  void (async () => {
    const code = await getWxBindCode()
    if (!code) return
    wxOperating.value = true
    try {
      const updated = await bindCurrentUserWechat({ code })
      userStore.updateProfile(updated)
      uni.showToast({ title: '微信账号绑定成功', icon: 'success' })
    } finally {
      wxOperating.value = false
    }
  })()
}

function handleLogout(): void {
  uni.showModal({
    title: '提示',
    content: '确定要退出当前登录账号吗？',
    confirmColor: '#165DFF',
    async success(res) {
      if (!res.confirm) return
      try {
        await logout()
      } catch {
        // 即使网络异常也继续清除本地凭证
      }
      userStore.clearAuth()
      uni.reLaunch({ url: '/pages/login/index' })
    },
  })
}
</script>

<template>
  <view class="page-shell settings-page">
    <AppNavBar title="设置" :show-back="true" />

    <view class="settings-body">
      <view>
        <view class="settings-card">
          <button class="btn-reset settings-row" @click="handleChooseAvatar">
            <text class="settings-row-label">头像</text>
            <view class="settings-row-right">
              <image
                class="settings-avatar"
                :src="profile?.avatarUrl || '/static/avatar.png'"
                mode="aspectFill"
              />
              <image class="settings-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
            </view>
          </button>

          <button class="btn-reset settings-row has-divider" @click="openNicknameDialog">
            <text class="settings-row-label">昵称</text>
            <view class="settings-row-right">
              <text class="settings-row-val">{{ profile?.nickname || '未设置昵称' }}</text>
              <image class="settings-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
            </view>
          </button>
        </view>

        <view class="settings-section-title">账号安全</view>
        <view class="settings-card">
          <button class="btn-reset settings-row" @click="goChangePassword">
            <text class="settings-row-label">{{ profile?.hasPassword ? '修改密码' : '设置密码' }}</text>
            <view class="settings-row-right">
              <text class="settings-row-val">{{ profile?.hasPassword ? '已设置' : '未设置' }}</text>
              <image class="settings-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
            </view>
          </button>

          <button class="btn-reset settings-row has-divider" @click="handleWechatBindAction">
            <text class="settings-row-label">微信账号</text>
            <view class="settings-row-right">
              <text class="settings-row-val" :class="{ bound: profile?.wxBound }">
                {{ wxOperating ? '处理中...' : profile?.wxBound ? '已绑定' : '未绑定' }}
              </text>
              <image class="settings-arrow" :src="ICON_ARROW_RIGHT_GRAY" mode="aspectFit" />
            </view>
          </button>
        </view>
      </view>

      <view class="settings-logout-wrap">
        <button class="btn-reset settings-logout-btn" @click="handleLogout">
          退出登录
        </button>
      </view>
    </view>

    <!-- 修改昵称居中弹窗 -->
    <view v-if="showNicknameDialog" class="dialog-mask" @click="showNicknameDialog = false">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">修改昵称</view>
          <input
            v-model="nicknameDraft"
            class="nickname-input"
            type="text"
            :maxlength="16"
            placeholder="请输入昵称"
          />
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="showNicknameDialog = false">取消</button>
          <button class="dialog-btn primary" :disabled="saving" @click="saveNickname">
            {{ saving ? '保存中...' : '保存' }}
          </button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
/* 1:1 复刻 static/css/mine.css 设置页 */
.settings-page {
  height: 100vh;
  background-color: var(--bg-page);
}

.settings-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 14px 16px 32px;
}

.settings-section-title {
  margin: 18px 4px 8px;
  font-size: 13px;
  color: var(--text-3);
}

.settings-row-val.bound {
  color: var(--primary);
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

.settings-row-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.settings-avatar {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background-color: #9BB648;
}

.settings-arrow {
  width: 16px;
  height: 16px;
}

.settings-row-val {
  font-size: 15px;
  color: var(--text-3);
}

.settings-logout-wrap {
  display: flex;
  justify-content: center;
  padding-bottom: 6px;
}

.settings-logout-btn {
  padding: 10px 24px;
  font-size: 16px;
  color: var(--danger);
}

.nickname-input {
  width: 100%;
  height: 40px;
  margin-top: 12px;
  padding: 0 12px;
  border: 1px solid var(--border-color);
  border-radius: var(--radius-xs);
  font-size: 14px;
  color: var(--text-1);
  text-align: left;
}
</style>
