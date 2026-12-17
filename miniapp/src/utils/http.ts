import { handleMockRequest } from '@/mock/index'
import { useUserStore } from '@/store/user'
import type { ApiResult, RequestOptions, UploadFileOptions } from '@/types/common'

export const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://127.0.0.1:8080'
export const USE_MOCK = import.meta.env.VITE_USE_MOCK === 'true'
/** 是否启用问诊文本流式输出（默认开启，设为 false 时发送前直接回退同步接口） */
export const ENABLE_CONSULT_STREAM = import.meta.env.VITE_ENABLE_CONSULT_STREAM !== 'false'

/** 统一业务与 HTTP 接口错误（保留服务端业务错误码与可选 HTTP 状态码） */
export class ApiError extends Error {
  readonly code: number
  readonly httpStatus?: number

  constructor(code: number, message: string, httpStatus?: number) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.httpStatus = httpStatus
  }
}

/** 组装携带认证令牌的公共请求头 */
export function buildAuthHeaders(extra: Record<string, string> = {}): Record<string, string> {
  const userStore = useUserStore()
  const headers: Record<string, string> = { ...extra }
  if (userStore.token) {
    headers.Authorization = `Bearer ${userStore.token}`
  }
  return headers
}

/** 根据 API 基地址推导 WebSocket 服务端地址 */
export function getWsBaseUrl(): string {
  const customWs = (import.meta.env.VITE_WS_BASE_URL || '').trim()
  if (customWs) {
    return customWs.replace(/\/+$/, '')
  }
  const cleanApi = API_BASE_URL.replace(/\/+$/, '')
  if (cleanApi.startsWith('https://')) {
    return `wss://${cleanApi.slice(8)}`
  }
  if (cleanApi.startsWith('http://')) {
    return `ws://${cleanApi.slice(7)}`
  }
  return cleanApi
}

/** 处理 401 未登录或登录过期 */
export function handleUnauthorized(): void {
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
 * 统一 HTTP 请求封装
 * 支持通过 VITE_USE_MOCK 无缝切换本地 Mock 与真实 Spring Boot 后端
 */
export async function request<T, D = Record<string, unknown>>(
  options: RequestOptions<D>,
): Promise<T> {
  const method = options.method ?? 'GET'

  if (options.showLoading) {
    uni.showLoading({ title: '加载中...', mask: true })
  }

  try {
    let result: ApiResult<T>

    if (USE_MOCK) {
      result = await handleMockRequest<T, D>(method, options.url, options.data)
    } else {
      const header = buildAuthHeaders({
        'Content-Type': 'application/json',
      })

      const response = await new Promise<UniApp.RequestSuccessCallbackResult>((resolve, reject) => {
        uni.request({
          url: `${API_BASE_URL}${options.url}`,
          method,
          data: (options.data ?? {}) as Record<string, unknown>,
          header,
          timeout: options.timeout ?? 30000,
          success: resolve,
          fail: reject,
        })
      })

      if (response.statusCode === 401) {
        handleUnauthorized()
        throw new ApiError(40100, '登录状态已失效', 401)
      }

      if (response.statusCode < 200 || response.statusCode >= 300) {
        throw new ApiError(
          50000,
          `请求失败（HTTP ${response.statusCode}）`,
          response.statusCode,
        )
      }

      result = response.data as ApiResult<T>
    }

    if (result.code === 40100) {
      handleUnauthorized()
      throw new ApiError(40100, result.msg || '未登录', 401)
    }

    if (result.code !== 0) {
      const errMsg = result.msg || '操作失败，请稍后重试'
      if (!options.hideErrorToast) {
        uni.showToast({ title: errMsg, icon: 'none' })
      }
      throw new ApiError(result.code, errMsg, 200)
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

/**
 * 解析并校验服务端统一返回结构
 */
function parseResultData<T>(rawData: string | Record<string, unknown>): ApiResult<T> {
  if (typeof rawData === 'string') {
    try {
      return JSON.parse(rawData) as ApiResult<T>
    } catch {
      throw new Error('服务器响应格式异常')
    }
  }
  return rawData as unknown as ApiResult<T>
}

/**
 * 统一文件上传封装（基于 uni.uploadFile，支持本地 Mock 与后端 multipart 上传）
 */
export async function uploadFile<T>(options: UploadFileOptions): Promise<T> {
  const userStore = useUserStore()
  let handledAuthError = false

  if (options.showLoading) {
    uni.showLoading({ title: '上传中...', mask: true })
  }

  try {
    let result: ApiResult<T>

    if (USE_MOCK) {
      result = await handleMockRequest<T, Record<string, unknown>>('POST', options.url, {
        filePath: options.filePath,
        ...(options.formData ?? {}),
      })
    } else {
      const header: Record<string, string> = {}
      if (userStore.token) {
        header.Authorization = `Bearer ${userStore.token}`
      }

      const response = await new Promise<UniApp.UploadFileSuccessCallbackResult>((resolve, reject) => {
        uni.uploadFile({
          url: `${API_BASE_URL}${options.url}`,
          filePath: options.filePath,
          name: options.name ?? 'file',
          formData: options.formData,
          header,
          timeout: options.timeout ?? 30000,
          success: resolve,
          fail: reject,
        })
      })

      if (response.statusCode === 401) {
        handledAuthError = true
        handleUnauthorized()
        throw new Error('登录状态已失效')
      }

      if (response.statusCode < 200 || response.statusCode >= 300) {
        throw new Error(`上传失败（HTTP ${response.statusCode}）`)
      }

      result = parseResultData<T>(response.data)
    }

    if (result.code === 40100) {
      handledAuthError = true
      handleUnauthorized()
      throw new Error(result.msg || '未登录')
    }

    if (result.code !== 0) {
      throw new Error(result.msg || '上传失败，请稍后重试')
    }

    return result.data
  } catch (error) {
    if (!handledAuthError && !options.hideErrorToast && error instanceof Error) {
      uni.showToast({ title: error.message || '上传异常，请稍后重试', icon: 'none' })
    }
    throw error
  } finally {
    if (options.showLoading) {
      uni.hideLoading()
    }
  }
}

/**
 * 鉴权文件下载封装（用于预览/打开受 JWT 保护的资料附件）
 */
export async function downloadAuthorizedFile(url: string, showLoading = true): Promise<string> {
  const userStore = useUserStore()
  let handledAuthError = false

  if (showLoading) {
    uni.showLoading({ title: '正在加载附件...', mask: true })
  }

  try {
    if (USE_MOCK) {
      // Mock 模式下直接返回本地临时路径或校验占位路径
      if (!url || url.startsWith('/api/')) {
        throw new Error('当前为本地 Mock 模式，请切换真实后端后再下载附件')
      }
      return url
    }

    const header: Record<string, string> = {}
    if (userStore.token) {
      header.Authorization = `Bearer ${userStore.token}`
    }

    const fullUrl = url.startsWith('http://') || url.startsWith('https://')
      ? url
      : `${API_BASE_URL}${url}`

    const response = await new Promise<UniApp.DownloadSuccessData>((resolve, reject) => {
      uni.downloadFile({
        url: fullUrl,
        header,
        timeout: 30000,
        success: resolve,
        fail: reject,
      })
    })

    if (response.statusCode === 401) {
      handledAuthError = true
      handleUnauthorized()
      throw new Error('登录状态已失效')
    }

    if (response.statusCode === 403) {
      throw new Error('无权访问该附件')
    }

    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw new Error(`附件下载失败（HTTP ${response.statusCode}）`)
    }

    return response.tempFilePath
  } catch (error) {
    if (!handledAuthError && error instanceof Error) {
      uni.showToast({ title: error.message || '附件加载失败，请重试', icon: 'none' })
    }
    throw error
  } finally {
    if (showLoading) {
      uni.hideLoading()
    }
  }
}
