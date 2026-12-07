import { useUserStore } from '@/store/user'

/** 登录白名单路径（无需登录即可访问） */
const WHITE_LIST = ['/pages/login/index', '/pages-sub/settings/reset-password']

function extractPath(url: string): string {
  const queryIdx = url.indexOf('?')
  return queryIdx >= 0 ? url.slice(0, queryIdx) : url
}

/** 校验目标路由是否允许未登录访问 */
function checkRoutePermission(url: string): boolean {
  const cleanPath = extractPath(url)
  if (WHITE_LIST.includes(cleanPath)) {
    return true
  }
  // 必须在拦截回调执行时动态读取 Store，禁止在模块顶层调用 useUserStore()
  const userStore = useUserStore()
  if (userStore.isLoggedIn) {
    return true
  }
  uni.showToast({ title: '请先登录', icon: 'none' })
  setTimeout(() => {
    uni.reLaunch({ url: '/pages/login/index' })
  }, 200)
  return false
}

/** 注册 uni-app 路由守卫拦截器 */
export function setupRouteInterceptor(): void {
  const methods = ['navigateTo', 'redirectTo', 'reLaunch'] as const
  methods.forEach((method) => {
    uni.addInterceptor(method, {
      invoke(args: { url?: string }) {
        if (!args.url) return true
        return checkRoutePermission(args.url)
      },
    })
  })
}
