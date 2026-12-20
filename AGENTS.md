# AI 健康问诊项目 · AI Agent 开发总规范

本文件为所有 AI Coding Agent 的最高优先级总纲。**任何端的代码设计与实现均以以下唯一事实来源（SSOT）为准：**
- 需求与验收基线：[docs/PRD.md](docs/PRD.md)
- 技术选型与边界：[docs/技术栈决策.md](docs/技术栈决策.md)
- UI 视觉与交互参考：[prototype/](prototype/)（57 张设计原图）及 [static/](static/)（1:1 静态交互还原）

---

## 1. Monorepo 目录与服务边界

| 目录 | 定位与技术栈 | 调用与职责红线 |
|---|---|---|
| `backend/` | Java 17 + Spring Boot 4.0 + MyBatis-Plus + Spring Security 7 + JWT + Flyway | 唯一对外业务入口，负责鉴权、个人健康数据隔离、业务落库及代理调用 `ai-service/` |
| `ai-service/` | Python 3.13 (`uv`) + FastAPI + LangChain + LangGraph + Milvus (RAG) | 仅监听 `127.0.0.1:8000`，仅通过 `X-Internal-Token` 接受 `backend/` 内部调用 |
| `miniapp/` | `unibest` + `uni-app` + Vue 3 + TS + `wot-design-uni` + Pinia + uCharts | 患者微信小程序端，只请求 `backend/api/app/**`，**严禁直连 `ai-service/` 或数据库** |
| `admin/` | `1024-lab/smart-admin` (`smart-admin-web-typescript`) 精简版 | 管理后台，只请求 `backend/api/admin/**`，**严禁直连 `ai-service/`** |
| `docs/` / `prototype/` / `static/` | 文档、设计原图、1:1 静态预览 | 只读参考基线；非明确要求不得改动原型原图与静态预览壳 |

---

## 2. 精确环境与验证命令（Windows / PowerShell）

| 动作 | 精确命令 |
|---|---|
| 启本地 MySQL / Redis | `docker compose up -d mysql redis`（MySQL `127.0.0.1:3307`，Redis `127.0.0.1:6379`，`Asia/Shanghai`） |
| 启全部含 Milvus | `docker compose --profile ai up -d`（含 MySQL + Redis + Milvus `127.0.0.1:19530`） |
| 停容器（保留卷） | `docker compose --profile ai down` |
| 后端编译/单测 | `mvn -f backend/pom.xml test` |
| AI 服务同步/检查 | `uv --directory ai-service sync` / `uv --directory ai-service run pytest` |
| AI 服务本地启动 | `uv --directory ai-service run uvicorn app.main:app --host 127.0.0.1 --port 8000 --reload` |
| 小程序/管理端检查 | `pnpm --dir miniapp type-check` / `pnpm --dir admin build` |

---

## 3. 工程纪律与三层安全边界

### 工程纪律
- **最小改动与先对齐**：按需定位并读取对应模块代码与 [docs/PRD.md](docs/PRD.md) 对应章节，只改任务明确范围，不顺手重构无关代码。
- **编码前强制启用 Ponytail（默认 `full` 模式）**：执行任何编码、新增、重构、修 Bug 或依赖选型任务前，必须先按 `ponytail` 技能原则决策（仅在用户明确说 `stop ponytail` / `normal mode` 时暂停，支持按指令切换 `lite` / `full` / `ultra`）：
  - **先读透，再按阶梯止步**：先通读并追踪真实调用链，再依次判断并停在第一个成立的台阶：① 真需要做吗（YAGNI）→ ② 本仓库已有可复用实现 → ③ 语言标准库 → ④ 框架/平台原生能力（Spring Boot / FastAPI / uni-app / DB 约束）→ ⑤ 已有依赖 → ⑥ 一行解决 → ⑦ 最小可工作代码。
  - **根因修复与极简约束**：修 Bug 先搜全量调用方，在共享根因处一次修完；不建未要求的接口/工厂/空壳包装；删优于增、最少文件与最短有效 diff 优先；刻意简化处写 `ponytail:` 注释注明局限与升级路径。
  - **绝不偷懒的底线**：不得省去对问题的完整理解、各端约定的架构分层（如 `DTO/VO` 隔离）、信任边界输入校验、`user_id` 归属鉴权、防数据丢失错误处理、用户明确要求的完整方案，以及非平凡逻辑的最小可运行校验。
- **阶段优先级**：按 P0（登录、健康档案、健康资料库、AI 问答及后台支撑）→ P1（健康数据/预警、用药提醒、模拟设备、专家咨询、附近医院）→ P2（订阅、300 积分账本、反馈）推进。
- **中文注释**：所有新增或修改的类、方法、字段（含前端 TS 类型与后端 `record` VO 的 `@param` 字段注释）及核心逻辑注释一律使用清晰易懂的简体中文；仅描述业务含义，严禁在注释中出现数据库表名和字段名。
- **Git 提交信息规范**：提交采用「简明中文标题（如 `feat: ...` / `fix: ...` / `docs: ...`）+ 空行 + `-` 分点正文」格式；正文需按本次实际改动清晰交代改动范围、核心实现内容与验证情况，灵活组织、避免只写单行标题或僵化照搬固定模板。任务完成并验证通过后，不再默认执行本地 `git commit`；仅在用户明确指令提交时，按上述规范精准暂存本次改动并提交（严禁未经用户明确指令主动 `git push`）。

### 上下文最小化与按需阅读纪律
- **先搜后读（Search before Read）**：改动代码前必须先用关键字/符号搜索定位目标文件与行号，禁止盲目浏览无关目录或整目录通读。
- **大文件切片读取**：源码或文档超过 150 行时，按行号范围分段读取（文件头部导入/类型定义 + 目标函数/类前后约 40 行），非必要不整文件读入。
- **长文档按章节检索**：查阅 `docs/PRD.md`、`docs/技术栈决策.md`、`docs/dev/` 等文档时，先检索功能名或章节标题定位行号，仅读取本次任务对应段落，禁止每次任务通读全文。
- **按端隔离阅读**：单端改动默认只读本端代码及本端 `AGENTS.md`；仅在核对跨端契约时，精准读取目标 `DTO`/`VO`、前端 `types/` 或接口契约草案对应片段。严禁扫描 `node_modules/`、`target/`、`dist/`、`.venv/`、自动生成文件等无关目录。
- **先查入口索引**：进入某端开发前，先查阅该端 `AGENTS.md` 中的“现有核心入口速查索引”，直达目标文件。
- **复杂排查隔离上下文**：需要跨多文件追踪调用链或大范围检索时，优先使用只读调研子智能体（`research` subagent）收集信息，仅向主上下文返回“目标文件路径 + 行号 + 核心签名 + 修改边界”。

### Always（始终执行）
- 改动代码后，必须运行对应模块的编译、类型检查或测试命令验证通过再交付。
- 涉及用户个人健康档案、病历、用药、对话数据的接口，必须校验当前登录用户的 `user_id` 归属。
- 接口返回统一使用项目约定结构，保留加载、空态、错误提示与安全降级路径。

### Ask First（执行前必须询问用户）
- 修改已提交过的 Flyway 历史迁移脚本（`V*__*.sql`）。
- 新增 Redis、消息队列、对象存储等未在 [docs/技术栈决策.md](docs/技术栈决策.md) 批准的中间件。
- 调整 JWT 密钥策略、删除现有公开 API 或跨模块大范围改表。

### Never（绝对禁止）
- **严禁**把 `.env`、真实 API Key、数据库密码、用户手机号或病历正文写入代码、日志或提交到 Git。
- **严禁**将 `backend/uploads/` 暴露为无鉴权的公开静态资源路径。
- **严禁**在 AI 输出或业务接口中将原型示例数据（如“普通感冒 90%”）包装为真实临床诊断、确诊结论或处方。
- **统一积分口径**：连续包月订阅每月赠送积分一律为 **300 积分**（禁止写回旧的 200 口径）。
