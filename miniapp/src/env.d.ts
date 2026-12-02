/// <reference types="vite/client" />
/// <reference types="@dcloudio/types" />
/// <reference types="@uni-helper/uni-app-types" />
/// <reference types="@uni-helper/vite-plugin-uni-pages/client" />

interface ImportMetaEnv {
  readonly VITE_API_BASE_URL: string
  readonly VITE_USE_MOCK: string
  readonly VITE_WX_MEDICATION_TEMPLATE_ID?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
