/**
 * 自定义导航栏安全区与微信小程序胶囊按钮避让尺寸定义
 */
export interface NavBarMetrics {
  /** 顶部状态栏高度（px） */
  statusBarHeight: number
  /** 导航栏内容区高度（px） */
  navBarHeight: number
  /** 导航栏总高度：状态栏高度 + 导航栏内容区高度（px） */
  totalHeight: number
  /** 导航栏右侧安全内边距（px），用于避让微信右上角胶囊按钮 */
  paddingRight: number
  /** 当前运行端是否存在需要避让的右上角原生胶囊按钮 */
  hasCapsule: boolean
}

let cachedMetrics: NavBarMetrics | null = null

/**
 * 获取当前端自定义导航栏的布局尺寸与安全避让信息
 * - 微信小程序端通过胶囊按钮矩形动态计算导航栏高度与右侧安全边距
 * - 非微信小程序端（如 H5）保持标准 44px 导航高度与 16px 右侧内边距
 */
export function getNavBarMetrics(): NavBarMetrics {
  if (cachedMetrics) {
    return cachedMetrics
  }

  let statusBarHeight = 0
  let windowWidth = 375
  let navBarHeight = 44
  let paddingRight = 16
  let hasCapsule = false

  try {
    const info = uni.getSystemInfoSync()
    statusBarHeight = info.statusBarHeight ?? 0
    windowWidth = info.windowWidth && info.windowWidth > 0 ? info.windowWidth : 375
  } catch {
    statusBarHeight = 0
    windowWidth = 375
  }

  // #ifdef MP-WEIXIN
  hasCapsule = true
  try {
    const rect = uni.getMenuButtonBoundingClientRect()
    if (rect && rect.width > 0 && rect.height > 0 && rect.left > 0 && rect.left < windowWidth) {
      // 胶囊上下留白对称，确保导航栏内容与原生胶囊垂直居中对齐
      const capsuleTopGap = Math.max(0, rect.top - statusBarHeight)
      navBarHeight = Math.max(40, Math.round(rect.height + capsuleTopGap * 2))
      // 右侧留白至胶囊左边缘并额外保留 8px 呼吸间距
      paddingRight = Math.max(16, Math.round(windowWidth - rect.left + 8))
    } else {
      navBarHeight = 44
      paddingRight = 104
    }
  } catch {
    navBarHeight = 44
    paddingRight = 104
  }
  // #endif

  cachedMetrics = {
    statusBarHeight,
    navBarHeight,
    totalHeight: statusBarHeight + navBarHeight,
    paddingRight,
    hasCapsule,
  }

  return cachedMetrics
}
