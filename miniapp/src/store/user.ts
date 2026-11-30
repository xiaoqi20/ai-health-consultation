import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import type { UserProfileVO } from '@/types/user'

/**
 * 用户认证与个人资料状态（Setup 语法 + uni.setStorageSync 持久化）
 * 注意：严禁在 .ts 模块顶层调用 useUserStore()
 */
export const useUserStore = defineStore(
  'user',
  () => {
    const token = ref<string>('')
    const userInfo = ref<UserProfileVO | null>(null)

    const isLoggedIn = computed<boolean>(() => Boolean(token.value && userInfo.value))

    /** 写入登录态与用户信息 */
    function setAuth(nextToken: string, profile: UserProfileVO): void {
      token.value = nextToken
      userInfo.value = profile
    }

    /** 局部更新个人资料（如头像、昵称、积分变化） */
    function updateProfile(patch: Partial<UserProfileVO>): void {
      if (!userInfo.value) return
      userInfo.value = {
        ...userInfo.value,
        ...patch,
      }
    }

    /** 退出登录或 Token 失效时清空认证状态 */
    function clearAuth(): void {
      token.value = ''
      userInfo.value = null
    }

    return {
      token,
      userInfo,
      isLoggedIn,
      setAuth,
      updateProfile,
      clearAuth,
    }
  },
  {
    persist: true,
  },
)
