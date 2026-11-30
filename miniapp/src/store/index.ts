import { createPinia } from 'pinia'
import { createPersistedState } from 'pinia-plugin-persistedstate'

const pinia = createPinia()

// 使用 uni-app 原生同步存储替代 localStorage，确保微信小程序与 H5 双端兼容
pinia.use(
  createPersistedState({
    storage: {
      getItem: (key: string): string | null => {
        const value = uni.getStorageSync(key)
        return typeof value === 'string' && value.length > 0 ? value : null
      },
      setItem: (key: string, value: string): void => {
        uni.setStorageSync(key, value)
      },
    },
  }),
)

export default pinia
