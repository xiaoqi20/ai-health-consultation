# `miniapp/` 开发规范（unibest + uni-app + Vue 3 + TypeScript + wot-design-uni）

操作 `miniapp/` 目录下任何代码时，必须同时遵守根目录 [../AGENTS.md](../AGENTS.md) 与本规范。

---

## 1. 技术栈与视觉基线

- **脚手架与框架**：`unibest` + `uni-app`（Vue 3 `<script setup lang="ts">` + Composition API）+ `TypeScript` + `Pinia`（持久化状态）。
- **UI 与图表**：
  - 组件库：`wot-design-uni`（通过 CSS 变量覆盖主题主色 `--wot-color-theme: #165DFF`，高度贴合原型 Arco Design Mobile 风格）。
  - 图表库：`uCharts`（用于健康趋势、第 16 页收缩压/舒张压双折线图）。
- **1:1 原型参考**：页面布局、圆角、色值、状态流转严格对照根目录 [../prototype/](../prototype/) 及 [../static/](../static/)。

---

## 2. 标准目录与小程序分包结构（`unibest`）

```text
miniapp/
├── package.json
├── vite.config.ts               # 配置 UniPages({ subPackages: ['src/pages-sub'] })
├── pages.config.ts              # 全局导航与 Tab 配置
├── manifest.config.ts           # 微信小程序配置
└── src/
    ├── main.ts                  # 挂载 Pinia 与 setupInterceptors()
    ├── App.vue
    ├── pages/                   # 主包（仅放高频核心页：login、ai-chat、mine；严禁在 pages 内嵌套分包）
    ├── pages-sub/               # 独立分包目录（profile、library、warning、medication、devices、experts、hospitals、settings）
    ├── api/                     # 按业务域拆分的 TS 请求模块（auth.ts、profile.ts、consult.ts...）
    ├── components/              # 通用业务组件（免责声明条、问诊卡片、uCharts 血压图）
    ├── interceptors/            # request.ts(注入 Bearer Token)、route.ts(登录白名单守卫)、index.ts
    ├── store/                   # Pinia Setup 语法 + persist: true（user.ts、app.ts；严禁在 .ts 顶层作用域直接调用 useUserStore()）
    ├── types/                   # 与 backend DTO/VO 对齐的 TS 接口类型
    ├── utils/                   # http.ts（uni.request 封装）、format.ts
    ├── styles/                  # theme.scss（覆盖 --wot-color-theme: #165DFF）
    └── static/                  # 小程序本地图标与静态图
```

- **路由与配置生成（`uni-helper`）**：页面路径、导航栏标题与分包通过 `pages.config.ts` 及页面内 `<route lang="json5">` / `definePage` 声明，**严禁直接手改自动生成的 `src/pages.json`**。

### 现有核心入口速查索引（按需定位，免全局扫描）

> 修改单页时，优先只读目标 `.vue` 及其对应的 `src/api/<domain>.ts`、`src/types/<domain>.ts`，禁止扫描 `node_modules/`、`dist/` 或无关页面；新增业务页面/接口后同步更新此表。

| 类别 | 精确路径（相对于 `miniapp/`） |
|---|---|
| 入口与配置 | `src/main.ts`、`src/App.vue`、`pages.config.ts`、`manifest.config.ts`、`vite.config.ts`（勿手改 `src/pages.json`） |
| 网络与拦截器 | `src/utils/http.ts`、`src/utils/stream.ts`、`src/utils/streamParser.ts`、`src/interceptors/{index,request,route}.ts` |
| 状态与样式 | `src/store/{index,user,app}.ts`、`src/styles/{theme,common}.scss`、`src/utils/{icons,bluetooth,navBar,password,pcmWav}.ts`、`src/composables/useVoiceInput.ts`、`src/utils/ble/{types,heartRateParser,webBluetoothAdapter,wxBleAdapter,bleHeartRateManager}.ts` |
| 通用组件 | `src/components/{AppNavBar,DisclaimerBar,PageState,ConsultMarkdownText,ConsultSummaryCard,ConsultLibraryPicker,ConsultSessionDrawer,BpTrendChart,HeartRateLiveChart,SubscriptionModal,VoiceInputPanel}.vue` |
| 接口与类型 | `src/api/{auth,user,profile,library,consult,health,medication,device,expert,hospital,subscription,feedback}.ts`、`src/types/{common,auth,user,profile,library,consult,health,medication,device,expert,hospital,subscription,feedback,ucharts.d}.ts` |
| 主包页面 | `src/pages/{login,ai-chat,mine}/index.vue` |
| 分包页面 | `src/pages-sub/profile/{index,basic,allergy,chronic,family}.vue`、`src/pages-sub/library/{index,create}.vue`、`src/pages-sub/warning/{index,detail,realtime,history}.vue`、`src/pages-sub/medication/{index,edit,reminder}.vue`、`src/pages-sub/devices/{index,add}.vue`、`src/pages-sub/experts/{index,detail,consult}.vue`、`src/pages-sub/hospitals/index.vue`、`src/pages-sub/subscription/{index,points}.vue`、`src/pages-sub/settings/{index,about,feedback,reset-password,change-password}.vue` |

---

## 3. 微信小程序跨端兼容性铁律（防踩坑）

1. **严禁使用浏览器 DOM/BOM API**：
   - **禁止**在业务页面或通用逻辑中直接出现 `window`、`document`、`localStorage`、`sessionStorage`、`EventSource`、`fetch`、`XMLHttpRequest`（例外：流式问答 H5 传输所需 `fetch` / `ReadableStream` / `TextDecoder` / `AbortController` 仅允许严格隔离在 `src/utils/stream.ts` 的 `// #ifdef H5 ... // #endif` 条件编译块内）。
   - 一律使用 uni-app 标准 API：`uni.request`、`uni.uploadFile`、`uni.setStorageSync` / `uni.getStorageSync`、`uni.chooseMedia`、`uni.chooseMessageFile`、`uni.getLocation`、`uni.openLocation`。
2. **条件编译规范**：平台专属逻辑（如微信订阅消息 `wx.requestSubscribeMessage`、微信登录授权）必须用标准注释块包裹：
   ```ts
   // #ifdef MP-WEIXIN
   // 微信小程序专属调用
   // #endif
   ```
3. **TypeScript 严格约束**：禁止使用 `any`；所有接口入参/出参定义在 `src/types/` 下并与后端 `DTO`/`VO` 一一对应。

---

## 4. 网络请求、AI 问诊与交互规范

- **统一请求封装**：基于 `src/utils/http.ts`（`uni.request` 封装），自动注入 `Authorization: Bearer <token>` 请求头（指向 Java `backend/` `/api/app/**`），统一处理 `401` 跳转登录与业务异常 Toast。**严禁**直连 Python `ai-service/`。
- **AI 问答交互**：首版采用普通 HTTP 同步返回（配合加载动画与“思考中”占位气泡）；清晰展示引用参考来源与“仅供健康参考，不能替代面诊”免责声明。
- **全状态闭环**：每个业务页面必须具备 **加载中 / 空状态 / 失败重试** 反馈；删除、退出登录、扣减积分等风险操作前必须有二次确认弹窗；未获系统定位/相册/蓝牙授权时给出清晰提示与回退，不可伪造成功状态。
- **本地模拟模块边界**：蓝牙设备搜索连接（45~48 页）、附近医院导航（57 页）、支付确认（21 页）在本地阶段对接后端模拟接口，代码保留清晰的服务封装以便后续替换真实原生/微信 SDK。

---

## 5. Skill 协同与冲突覆盖

- **适用 Skills**：本端协同参考 `uni-app`、`uni-helper`、`vue-best-practices`、`vue-pinia-best-practices`、`vite`、`pnpm`；**严禁应用** `vue-router-best-practices` 与 `ant-design-vue`。
- **冲突覆盖（本文件优先）**：
  - **严格锁定脚手架自带 Vite 版本**：`unibest` / `@dcloudio/vite-plugin-uni` 依赖特定 Vite 大版本，**禁止照搬 `vite` Skill 中的 Vite 8 Rolldown 配置或跨大版本升级**。
  - **独立锁文件**：保持 `miniapp/` 独立 `pnpm-lock.yaml`，不在仓库根目录新建 `pnpm-workspace.yaml`。

---

## 6. 验证命令

- 改动后在仓库根目录执行：`pnpm --dir miniapp type-check` 与对应微信小程序编译命令 `pnpm --dir miniapp build:mp-weixin` 确认零报错。
