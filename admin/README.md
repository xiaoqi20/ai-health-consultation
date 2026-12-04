# admin/ · AI 健康问诊管理后台（精简版 SmartAdmin）

本目录是 AI 健康问诊项目的 Web 管理端，基于 `1024-lab/smart-admin` 的 `smart-admin-web-typescript` 精简二开，技术栈为 Vue 3 + TypeScript + Vite + Ant Design Vue 4 + Pinia + Vue Router。

## 本地启动

```powershell
# 1、先启动 Java 后端（8080 端口）
# 2、安装依赖并启动管理端（8081 端口，/api 代理到 127.0.0.1:8080）
pnpm --dir admin install
pnpm --dir admin dev
```

## 构建校验

```powershell
# 含 vue-tsc 类型检查与 Vite 打包，必须零报错
pnpm --dir admin build
```

## 接口与鉴权

- 所有请求统一指向 Java 后端 `/api/admin/**`，本地开发经 Vite 代理转发到 `127.0.0.1:8080`，严禁直连 `ai-service/`、Milvus 或数据库。
- 请求头统一使用 `Authorization: Bearer <token>`，响应统一按 `{ code, msg, data }` 解包（`code === 0` 为成功）。
- 本地默认管理员账号由后端 Flyway 种子脚本初始化，首次部署前必须重置密码。

## 目录速查

- 登录与工作台：`src/views/system/{login,home}/`
- 静态医疗路由菜单：`src/router/{index,routes,menu}.ts`、`src/layout/index.vue`
- 管理端接口封装：`src/api/system/{login-api,dashboard-api}.ts`、`src/lib/axios.ts`
- 医疗业务占位页：`src/views/business/{knowledge,warning-rule,daily-tip,expert,hospital,feedback}/`
