import { defineUniPages } from '@uni-helper/vite-plugin-uni-pages'

export default defineUniPages({
  // 关闭原生导航栏，统一使用 1:1 复刻原型样式的自定义导航组件
  globalStyle: {
    navigationStyle: 'custom',
    navigationBarTextStyle: 'black',
    navigationBarTitleText: 'AI健康问诊',
    backgroundColor: '#F7F8FA',
  },
  // 配置 wot-design-uni 组件自动引入规则
  easycom: {
    autoscan: true,
    custom: {
      '^wd-(.*)': 'wot-design-uni/components/wd-$1/wd-$1.vue',
    },
  },
})
