/**
 * 管理端统一请求封装
 *
 * - 请求头统一携带 Authorization: Bearer <token>
 * - 响应统一解包后端 { code, msg, data }，code === 0 视为成功并直接返回 data
 * - 401/40100 清空登录态并跳转登录页，40300 提示无权限
 */
import axios, { type AxiosError, type AxiosRequestConfig, type AxiosResponse } from 'axios';
import { message } from 'ant-design-vue';
import LocalStorageKeyConst from '/@/constants/local-storage-key-const';
import { PAGE_PATH_LOGIN } from '/@/constants/common-const';
import { localRead } from '/@/utils/local-util';
import { useUserStore } from '/@/store/modules/system/user';

/** 后端统一返回结构 */
interface ApiResult<T> {
  /** 业务状态码：0 表示成功 */
  code: number;
  /** 提示信息 */
  msg: string;
  /** 业务数据 */
  data: T;
}

/** 统一的请求实例，基础路径优先取环境变量，缺省回退 /api */
const service = axios.create({
  baseURL: import.meta.env.VITE_APP_API_URL || '/api',
  timeout: 30000,
});

service.interceptors.request.use((config) => {
  // 每次请求前从本地存储取最新令牌放入请求头
  const token = localRead(LocalStorageKeyConst.USER_TOKEN);
  if (token) {
    config.headers.set('Authorization', 'Bearer ' + token);
  }
  return config;
});

/**
 * 处理登录失效：清空登录态和本地令牌并回到登录页
 */
function handleUnauthorized(): void {
  message.destroy();
  message.error('登录状态已失效，请重新登录');
  useUserStore().logout();
  if (window.location.hash !== '#' + PAGE_PATH_LOGIN) {
    window.location.hash = '#' + PAGE_PATH_LOGIN;
  }
}

/**
 * 把网络层异常转换为可读错误并给出统一提示
 *
 * @param error axios 抛出的异常
 * @returns 统一错误对象
 */
function normalizeNetworkError(error: unknown): Error {
  if (axios.isAxiosError(error)) {
    const axiosError = error as AxiosError;
    if (axiosError.response?.status === 401) {
      handleUnauthorized();
      return new Error('登录状态已失效，请重新登录');
    }
    if (axiosError.response?.status === 403) {
      message.error('无权执行该操作');
      return new Error('无权执行该操作');
    }
    if (axiosError.code === 'ECONNABORTED') {
      message.error('请求超时，请稍后重试');
      return new Error('请求超时');
    }
    if (!axiosError.response) {
      message.error('网络异常，请确认后端服务已启动');
      return new Error('网络异常');
    }
    message.error('服务暂时不可用，请稍后重试');
    return new Error('服务暂时不可用');
  }
  message.error('请求处理失败，请稍后重试');
  return error instanceof Error ? error : new Error('请求处理失败');
}

/**
 * 通用请求方法，成功时直接返回解包后的业务数据
 *
 * @param config axios 请求配置
 * @returns 业务数据
 */
export async function request<T>(config: AxiosRequestConfig): Promise<T> {
  let response: AxiosResponse<ApiResult<T> | Blob>;
  try {
    response = await service.request<ApiResult<T> | Blob>(config);
  } catch (error) {
    throw normalizeNetworkError(error);
  }
  // 文件流等非 JSON 响应原样返回
  if (config.responseType === 'blob') {
    return response.data as unknown as T;
  }
  const res = response.data as ApiResult<T>;
  if (res.code === 0) {
    return res.data;
  }
  if (res.code === 40100) {
    handleUnauthorized();
    throw new Error(res.msg || '登录状态已失效');
  }
  if (res.code === 40300) {
    message.error(res.msg || '无权执行该操作');
    throw new Error(res.msg || '无权执行该操作');
  }
  message.error(res.msg || '操作失败，请稍后重试');
  throw new Error(res.msg || '操作失败');
}

/**
 * GET 请求
 *
 * @param url 接口路径（不含 /api 前缀）
 * @param params 查询参数
 * @returns 业务数据
 */
export function getRequest<T>(url: string, params?: Record<string, unknown>): Promise<T> {
  return request<T>({ url, method: 'get', params });
}

/**
 * POST 请求
 *
 * @param url 接口路径（不含 /api 前缀）
 * @param data 请求体
 * @returns 业务数据
 */
export function postRequest<T>(url: string, data?: unknown): Promise<T> {
  return request<T>({ url, method: 'post', data });
}

/**
 * PUT 请求
 *
 * @param url 接口路径（不含 /api 前缀）
 * @param data 请求体
 * @returns 业务数据
 */
export function putRequest<T>(url: string, data?: unknown): Promise<T> {
  return request<T>({ url, method: 'put', data });
}

/**
 * DELETE 请求
 *
 * @param url 接口路径（不含 /api 前缀）
 * @param params 查询参数
 * @returns 业务数据
 */
export function deleteRequest<T>(url: string, params?: Record<string, unknown>): Promise<T> {
  return request<T>({ url, method: 'delete', params });
}

/**
 * 获取受 JWT 保护的二进制流（用于反馈附图等需鉴权的图片预览）
 *
 * @param url 接口路径（不含 /api 前缀）
 * @param params 查询参数
 * @returns 二进制文件流对象
 */
export function getBlobRequest(url: string, params?: Record<string, unknown>): Promise<Blob> {
  return request<Blob>({ url, method: 'get', params, responseType: 'blob' });
}

/**
 * 文件下载（保留通用下载能力，后续反馈图片预览等场景复用）
 *
 * @param url 接口路径（不含 /api 前缀）
 * @param params 查询参数
 */
export async function getDownload(url: string, params?: Record<string, unknown>): Promise<void> {
  const blob = await request<Blob>({ url, method: 'get', params, responseType: 'blob' });
  const objectUrl = window.URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.style.display = 'none';
  link.href = objectUrl;
  link.setAttribute('download', 'download');
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  window.URL.revokeObjectURL(objectUrl);
}

export default service;
