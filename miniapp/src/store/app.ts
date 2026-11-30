import { defineStore } from 'pinia'
import { ref } from 'vue'

/** 全局界面与交互状态 */
export const useAppStore = defineStore(
  'app',
  () => {
    const hasUnreadWarning = ref<boolean>(true)
    const agreedTermsVersion = ref<string>('')

    function setWarningRead(): void {
      hasUnreadWarning.value = false
    }

    function setAgreedTermsVersion(version: string): void {
      agreedTermsVersion.value = version
    }

    return {
      hasUnreadWarning,
      agreedTermsVersion,
      setWarningRead,
      setAgreedTermsVersion,
    }
  },
  {
    persist: true,
  },
)
