/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** 管理端接口基础路径，本地为 /api，由 Vite 代理转发到 Java 后端 */
  readonly VITE_APP_API_URL: string;
  /** 浏览器页签标题 */
  readonly VITE_APP_TITLE: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
