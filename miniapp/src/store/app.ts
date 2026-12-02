import { defineStore } from 'pinia'
import { ref } from 'vue'

/** 全局界面与交互状态 */
export const useAppStore = defineStore(
  'app',
  () => {
    const hasUnreadWarning = ref<boolean>(false)
    const agreedTermsVersion = ref<string>('')
    const pendingConsultSessionId = ref<number | null>(null)

    function setHasUnreadWarning(value: boolean): void {
      hasUnreadWarning.value = value
    }

    function setWarningRead(): void {
      hasUnreadWarning.value = false
    }

    function setAgreedTermsVersion(version: string): void {
      agreedTermsVersion.value = version
    }

    function setPendingConsultSessionId(sessionId: number | null): void {
      pendingConsultSessionId.value = sessionId
    }

    function consumePendingConsultSessionId(): number | null {
      const targetId = pendingConsultSessionId.value
      pendingConsultSessionId.value = null
      return targetId
    }

    return {
      hasUnreadWarning,
      agreedTermsVersion,
      pendingConsultSessionId,
      setHasUnreadWarning,
      setWarningRead,
      setAgreedTermsVersion,
      setPendingConsultSessionId,
      consumePendingConsultSessionId,
    }
  },
  {
    persist: true,
  },
)
