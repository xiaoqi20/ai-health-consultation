import { createSSRApp } from 'vue'
import App from './App.vue'
import { setupInterceptors } from './interceptors'
import pinia from './store'

export function createApp() {
  const app = createSSRApp(App)
  app.use(pinia)
  // 注册路由守卫拦截器
  setupInterceptors()
  return {
    app,
  }
}
