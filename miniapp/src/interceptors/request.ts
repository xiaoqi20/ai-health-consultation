/**
 * 全局请求补充拦截器（目前 Bearer Token 与 401 处理已在 utils/http.ts 统一实现）
 * 保留扩展钩子以对齐标准 unibest 结构
 */
export function setupRequestInterceptor(): void {
  // 当前无需额外拦截 uni.request 原生调用
}
