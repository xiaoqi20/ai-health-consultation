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

export default defineConfig(async () => ({
  plugins: [
    // 在 Uni() 的 config 阶段读取 pages.json 前先完成生成，避免干净构建时 __UNI_FEATURE_PAGES__ 误判为 false 导致路由被裁剪
    await UniPages({
      subPackages: ['src/pages-sub'],
      dts: 'src/types/uni-pages.d.ts',
    }).prepare({ platformSuffix: false }),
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
}))
