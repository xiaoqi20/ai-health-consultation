/// <reference types="vite/client" />
/// <reference types="@dcloudio/types" />
/// <reference types="@uni-helper/uni-app-types" />
/// <reference types="@uni-helper/vite-plugin-uni-pages/client" />

interface ImportMetaEnv {
  readonly VITE_API_BASE_URL: string
  readonly VITE_USE_MOCK: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
