/** 统一响应结构体（与 Java 后端 Result<T> 对齐） */
export interface ApiResult<T> {
  code: number
  msg: string
  data: T
}

/** 通用分页结果（与 Java 后端 PageVO<T> 对齐） */
export interface PageResult<T> {
  list: T[]
  total: number
  pageNum: number
  pageSize: number
}

/** HTTP 请求方法 */
export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'DELETE'

/** 请求配置项 */
export interface RequestOptions<D = Record<string, unknown>> {
  url: string
  method?: HttpMethod
  data?: D
  showLoading?: boolean
  hideErrorToast?: boolean
  /** 单次请求超时时间（毫秒），默认 30000 */
  timeout?: number
}

/** 文件上传配置项 */
export interface UploadFileOptions {
  url: string
  filePath: string
  name?: string
  formData?: Record<string, string>
  showLoading?: boolean
  hideErrorToast?: boolean
  /** 单次请求超时时间（毫秒），默认 30000 */
  timeout?: number
}
