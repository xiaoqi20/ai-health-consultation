import { handleMockRequest } from '@/mock/index'
import { useUserStore } from '@/store/user'
import type { ApiResult, RequestOptions } from '@/types/common'

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://127.0.0.1:8080'
const USE_MOCK = import.meta.env.VITE_USE_MOCK === 'true'

/** 处理 401 未登录或登录过期 */
function handleUnauthorized(): void {
  const userStore = useUserStore()
  userStore.clearAuth()
  uni.showToast({
    title: '登录状态已失效，请重新登录',
    icon: 'none',
  })
  setTimeout(() => {
    uni.reLaunch({ url: '/pages/login/index' })
  }, 400)
}

/**
 * 统一 HTTP 请求封装（基于 uni.request，严禁使用 fetch/XMLHttpRequest）
 * 支持通过 VITE_USE_MOCK 无缝切换本地 Mock 与真实 Spring Boot 后端
 */
export async function request<T, D = Record<string, unknown>>(
  options: RequestOptions<D>,
): Promise<T> {
  const method = options.method ?? 'GET'
  const userStore = useUserStore()

  if (options.showLoading) {
    uni.showLoading({ title: '加载中...', mask: true })
  }

  try {
    let result: ApiResult<T>

    if (USE_MOCK) {
      result = await handleMockRequest<T, D>(method, options.url, options.data)
    } else {
      const header: Record<string, string> = {
        'Content-Type': 'application/json',
      }
      if (userStore.token) {
        header.Authorization = `Bearer ${userStore.token}`
      }

      const response = await new Promise<UniApp.RequestSuccessCallbackResult>((resolve, reject) => {
        uni.request({
          url: `${API_BASE_URL}${options.url}`,
          method,
          data: (options.data ?? {}) as Record<string, unknown>,
          header,
          timeout: 30000,
          success: resolve,
          fail: reject,
        })
      })

      if (response.statusCode === 401) {
        handleUnauthorized()
        throw new Error('登录状态已失效')
      }

      if (response.statusCode < 200 || response.statusCode >= 300) {
        throw new Error(`请求失败（HTTP ${response.statusCode}）`)
      }

      result = response.data as ApiResult<T>
    }

    if (result.code === 40100) {
      handleUnauthorized()
      throw new Error(result.msg || '未登录')
    }

    if (result.code !== 0) {
      const errMsg = result.msg || '操作失败，请稍后重试'
      if (!options.hideErrorToast) {
        uni.showToast({ title: errMsg, icon: 'none' })
      }
      throw new Error(errMsg)
    }

    return result.data
  } catch (error) {
    if (!options.hideErrorToast && error instanceof Error && !USE_MOCK) {
      uni.showToast({ title: error.message || '网络异常，请检查连接', icon: 'none' })
    }
    throw error
  } finally {
    if (options.showLoading) {
      uni.hideLoading()
    }
  }
}
