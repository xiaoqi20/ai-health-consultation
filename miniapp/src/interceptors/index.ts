import { setupRequestInterceptor } from './request'
import { setupRouteInterceptor } from './route'

/** 统一注册全局拦截器 */
export function setupInterceptors(): void {
  setupRequestInterceptor()
  setupRouteInterceptor()
}
