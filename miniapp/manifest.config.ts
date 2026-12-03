import { defineManifestConfig } from '@uni-helper/vite-plugin-uni-manifest'

export default defineManifestConfig({
  name: 'AI健康问诊',
  appid: '__UNI__AIHEALTH',
  description: 'AI 健康问诊微信小程序患者端',
  versionName: '1.0.0',
  versionCode: '100',
  transformPx: false,
  'mp-weixin': {
    appid: '',
    setting: {
      urlCheck: false,
      es6: true,
      enhance: true,
      postcss: true,
      minified: true,
    },
    usingComponents: true,
    permission: {
      'scope.userLocation': {
        desc: '用于查询附近医院距离及搜索附近的蓝牙健康监测设备',
      },
    },
    requiredPrivateInfos: ['getLocation'],
  },
  h5: {
    title: 'AI健康问诊',
    router: {
      mode: 'hash',
    },
  },
  uniStatistics: {
    enable: false,
  },
})
