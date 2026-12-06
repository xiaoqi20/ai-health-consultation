# `admin/` 开发规范（SmartAdmin `smart-admin-web-typescript` 精简二开）

操作 `admin/` 目录下任何代码时，必须同时遵守根目录 [../AGENTS.md](../AGENTS.md) 与本规范。

---

## 1. 选型定位与精简边界

- **基础底座**：源自 `1024-lab/smart-admin` 的 **`smart-admin-web-typescript`**（`Vue 3` + `TypeScript` + `Vite` + `Ant Design Vue 4` + `Pinia` + `Vue Router`）。
- **精简原则（Must Do）**：
  - 删除 SmartAdmin 自带的 OA、进销存、新闻公告、企业组织等与医疗健康无关的演示业务菜单、页面与 API 文件，仅保留登录、首页工作台、系统基础权限/菜单骨架与通用组件（如分页表格、弹窗表单、文件上传组件）。
  - **严禁**引入 SmartAdmin 的 Java 后端（`smart-admin-api`）；本前端必须对接本项目根目录下的 `backend/`（Spring Boot 4 服务）。

---

## 2. 精简后标准目录结构（`system/` 与 `business/` 隔离）

```text
admin/
├── package.json
├── vite.config.ts
└── src/
    ├── main.ts
    ├── lib/axios.ts               # 适配 Authorization: Bearer <token> 与 { code, msg, data }
    ├── router/                    # 路由入口与精简后的后台菜单挂载
    ├── store/modules/system/      # 保留 user.ts / app.ts 登录态与菜单状态
    ├── constants/
    │   ├── system/                # 系统通用常量
    │   └── business/              # 医疗业务枚举（资料类型、预警级别、知识库索引状态）
    ├── api/
    │   ├── system/                # login-api.ts 等精简系统接口（指向 /api/admin/**）
    │   └── business/              # 医疗业务接口（*-api.ts：knowledge、expert、warning-rule、daily-tip、hospital、feedback）
    ├── components/                # 保留 SmartAdmin 通用表格、上传、字典组件
    └── views/
        ├── system/                # 仅保留 login/、home/ 工作台、精简角色/账号管理
        └── business/              # 医疗健康管理页（每域含 index.vue + components/*-form-modal.vue）
```

### 现有核心入口速查索引（按需定位，免全局扫描）

> 当前 `admin/` 已完成 Phase 5.1~5.3 前端改造与后端联调：静态医疗路由菜单 + 管理员账号密码登录 + 工作台概览 + RAG 医学知识库（`knowledge`）+ 健康预警规则（`warning-rule`）+ 每日小常识与推荐提问（`daily-tip`）均已切换真实 `/api/admin/**` 接口。5.4 其余医疗业务页将在 `src/views/business/` 下继续切换真实联调。

| 类别 | 精确路径（相对于 `admin/`） |
|---|---|
| 工程配置 | `package.json`、`vite.config.ts`、`tsconfig.json`、`.env.development` |
| 请求与协议 | `src/lib/axios.ts` |
| 路由与静态菜单 | `src/router/index.ts`、`src/router/routes.ts`、`src/router/menu.ts` |
| 登录态 | `src/store/modules/system/user.ts` |
| 登录与工作台 | `src/views/system/login/index.vue`、`src/views/system/home/index.vue`、`src/views/system/account/{index,password}.vue` |
| 系统接口 | `src/api/system/{login-api,dashboard-api}.ts` |
| 已联调业务页 | `src/views/business/{knowledge,warning-rule,daily-tip}/`（对应 `src/api/business/{knowledge-api,warning-rule-api,daily-tip-api}.ts`） |
| 通用组件 | `src/components/support/{brand-logo,echart-box,file-upload,table-operator,placeholder-page}/index.vue` |
| 布局 | `src/layout/index.vue`、`src/layout/components/{SideMenu,HeaderBar,MultiTabBar}.vue` |
| 业务占位/静态页 | `src/views/business/{expert,hospital,feedback}/index.vue`、`src/views/system/admin-user/index.vue` |

- 后续修改单个医疗业务模块时，直接定位 `src/api/business/<domain>-api.ts`、`src/views/business/<domain>/` 与 `src/constants/business/` 对应文件，不扫描 `node_modules/`、`dist/` 或无关系统菜单代码。

---

## 3. 后端适配与安全通信铁律

- **鉴权与拦截器改造**：
  - 登录接口对接 `backend/` `/api/admin/auth/login`（复用同一套 Spring Security + JWT）。
  - 修改 `src/lib/axios.ts` 请求拦截器，统一通过 `Authorization: Bearer <token>` 传递 JWT（替代原 SmartAdmin 默认的 `x-access-token` 头）。
  - 本地开发阶段**关闭** SmartAdmin 默认的接口国密（SM2/SM4）请求响应加解密与复杂图片验证码拦截，避免与本项目标准 JSON 契约冲突。
  - 响应拦截器对齐 `backend/` 统一返回结构 `{ code, msg, data }`。
- **严禁直连 AI 服务**：所有知识库文档上传、索引同步触发均请求 Java `backend/` 的 `/api/admin/**` 接口，再由 Java 后端转发至 `ai-service/`，**严禁**在管理端前端直接请求 `127.0.0.1:8000` 或 Milvus。

---

## 4. 医疗业务模块与编码规范

- **重点业务菜单范围**：
  1. **医生与专家管理**：专家资料（职称、科室、省市、简介、擅长标签、问诊量/评分）增删改查。
  2. **RAG 医学知识库管理**：上传医学文档（PDF/TXT/MD）、分类标注、触发向量化入库与重建/删除 Milvus 索引、查看入库状态。
  3. **健康内容与预警规则**：每日药物小常识维护、血压等健康预警阈值与风险文案配置、附近医院基础信息维护。
  4. **用户与反馈运营**：用户反馈列表查看与状态处理、基础管理员权限配置。
- **代码风格**：
  - 遵循 SmartAdmin 原生 `<script setup lang="ts">` + `src/api/business/` + `src/views/business/` 目录分层规范。
  - 表单校验使用 Ant Design Vue `Form` 规则，表格统一走分页封装；禁止使用 `any` 掩盖类型错误。
  - **权限与请求复用**：新增 `src/views/business/` 医疗业务页基于 `ROLE_ADMIN` 角色放行，**不要照搬残留的细粒度 `v-privilege` 按钮权限码**（避免增删改按钮被隐藏）；请求与组件统一复用精简后的 `src/lib/axios.ts` 与 SmartAdmin 现有封装，不另建原生 `axios.create` 实例。

---

## 5. Skill 协同与冲突覆盖

- **适用 Skills**：本端协同参考 `ant-design-vue`、`vue-best-practices`、`vue-pinia-best-practices`、`vue-router-best-practices`、`vite`、`pnpm`；**严禁应用** `uni-app` / `uni-helper`。
- **冲突覆盖（本文件优先）**：
  - **严格锁定 SmartAdmin 自带 Vite 与 AntDV 版本**：**禁止照搬 `vite` Skill 中的 Vite 8 Rolldown 配置**，也不引入 Antdv Next 语法。
  - **独立锁文件**：保持 `admin/` 独立 `pnpm-lock.yaml`，不在仓库根目录新建 `pnpm-workspace.yaml`。

---

## 6. 验证命令

- 改动管理端代码后，执行 `pnpm --dir admin build`（含 `vue-tsc` 类型检查与 Vite 打包）确认零报错。
- 当前 `package.json` 已补充 `build` 脚本（`vue-tsc --noEmit && vite build`），可同时完成类型检查与打包；`build:prod` 仅做 Vite 打包，可用于快速验证产物。
