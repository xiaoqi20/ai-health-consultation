import { resolve } from 'node:path'
import uniPlugin from '@dcloudio/vite-plugin-uni'
import UniManifest from '@uni-helper/vite-plugin-uni-manifest'
import UniPages from '@uni-helper/vite-plugin-uni-pages'
import { defineConfig } from 'vite'

// 兼容 CJS/ESM 默认导出写法，避免不同打包环境下报错
const Uni =
  typeof (uniPlugin as unknown as { default?: typeof uniPlugin }).default === 'function'
    ? (uniPlugin as unknown as { default: typeof uniPlugin }).default
    : uniPlugin

export default defineConfig({
  plugins: [
    // 按 uni-helper 推荐顺序：UniPages、UniManifest 放在 Uni 之前
    UniPages({
      subPackages: ['src/pages-sub'],
      dts: 'src/types/uni-pages.d.ts',
    }),
    UniManifest(),
    Uni(),
  ],
  resolve: {
    alias: {
      '@': resolve(__dirname, 'src'),
    },
  },
  css: {
    preprocessorOptions: {
      scss: {
        silenceDeprecations: ['legacy-js-api', 'import', 'global-builtin'],
      },
    },
  },
  server: {
    host: '0.0.0.0',
    port: 5173,
  },
})
