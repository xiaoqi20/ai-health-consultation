/**
 * 蓝牙权限检测与原生 SDK 预留适配层（当前阶段对接模拟设备后端，微信端预留真实蓝牙鉴权校验）
 */

export interface BluetoothAccessResult {
  /** 系统及微信蓝牙授权是否均已就绪 */
  granted: boolean
  /** 是否需要引导用户前往系统或小程序设置页开启授权 */
  needSetting: boolean
  /** 面向用户展示的中文提示 */
  message: string
}

/**
 * 检查当前运行环境的蓝牙授权与适配器可用性
 * 在微信小程序端真实检测 scope.bluetooth 与蓝牙适配器，H5/开发模拟端直接返回模拟通道就绪。
 */
export function checkBluetoothAccess(): Promise<BluetoothAccessResult> {
  // #ifdef MP-WEIXIN
  return new Promise((resolve) => {
    uni.getSetting({
      success: (settingRes) => {
        const currentAuth = settingRes.authSetting
          ? (Reflect.get(settingRes.authSetting, 'scope.bluetooth') as boolean | undefined)
          : undefined
        if (currentAuth === false) {
          resolve({
            granted: false,
            needSetting: true,
            message: '蓝牙权限已被关闭，请在小程序设置中开启“蓝牙”授权后再试',
          })
          return
        }

        const tryOpenAdapter = () => {
          uni.openBluetoothAdapter({
            success: () => {
              // 模拟连接阶段仅做蓝牙能力握手验证，验证完毕即释放适配器资源
              uni.closeBluetoothAdapter({
                complete: () => {
                  resolve({
                    granted: true,
                    needSetting: false,
                    message: '蓝牙权限与系统蓝牙状态已就绪',
                  })
                },
              })
            },
            fail: () => {
              resolve({
                granted: false,
                needSetting: false,
                message: '请先在手机控制中心开启系统蓝牙后再尝试连接设备',
              })
            },
          })
        }

        if (currentAuth === true) {
          tryOpenAdapter()
          return
        }

        uni.authorize({
          scope: 'scope.bluetooth',
          success: tryOpenAdapter,
          fail: () => {
            resolve({
              granted: false,
              needSetting: true,
              message: '您拒绝了蓝牙授权，系统不会建立设备连接',
            })
          },
        })
      },
      fail: () => {
        resolve({
          granted: false,
          needSetting: false,
          message: '暂无法读取蓝牙授权状态，请稍后重试',
        })
      },
    })
  })
  // #endif

  // #ifndef MP-WEIXIN
  return Promise.resolve({
    granted: true,
    needSetting: false,
    message: '模拟蓝牙通道已就绪',
  })
  // #endif
}

/**
 * 引导用户打开小程序权限设置页（非微信端给出系统设置引导提示）
 */
export function openSystemBluetoothSetting(): Promise<boolean> {
  // #ifdef MP-WEIXIN
  return new Promise((resolve) => {
    uni.openSetting({
      success: (res) => {
        const granted = res.authSetting
          ? Reflect.get(res.authSetting, 'scope.bluetooth') === true
          : false
        resolve(granted)
      },
      fail: () => resolve(false),
    })
  })
  // #endif

  // #ifndef MP-WEIXIN
  uni.showToast({
    title: '请在手机系统设置中确认已开启蓝牙权限',
    icon: 'none',
  })
  return Promise.resolve(false)
  // #endif
}

/**
 * 将后端返回的 yyyy-MM-dd HH:mm:ss 同步时间格式化为原型样式的相对时间文案
 */
export function formatRelativeSyncTime(dateTimeText: string): string {
  if (!dateTimeText || !dateTimeText.trim()) {
    return '暂未同步'
  }
  const normalized = dateTimeText.trim().replace(/-/g, '/')
  const parsedMs = Date.parse(normalized)
  if (Number.isNaN(parsedMs)) {
    return `同步于 ${dateTimeText}`
  }

  const diffSeconds = Math.max(0, Math.floor((Date.now() - parsedMs) / 1000))
  if (diffSeconds < 60) {
    return '同步于刚刚'
  }
  const diffMinutes = Math.floor(diffSeconds / 60)
  if (diffMinutes < 60) {
    return `同步于${diffMinutes}分钟前`
  }
  const diffHours = Math.floor(diffMinutes / 60)
  if (diffHours < 24) {
    return `同步于${diffHours}小时前`
  }
  return `同步于 ${dateTimeText.slice(5, 16)}`
}
