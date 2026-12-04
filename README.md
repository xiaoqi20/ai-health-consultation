# AI 健康问诊

[![Maven：106 项单元测试](https://img.shields.io/badge/Maven-106%20%E9%A1%B9%E5%8D%95%E5%85%83%E6%B5%8B%E8%AF%95-53647d)](backend/src/test/)
[![原型：57 页移动端设计](https://img.shields.io/badge/%E5%8E%9F%E5%9E%8B-57%20%E9%A1%B5%E7%A7%BB%E5%8A%A8%E7%AB%AF%E8%AE%BE%E8%AE%A1-2e8b57)](#页面预览)
[![Java 17](https://img.shields.io/badge/Java-17-3776ab?logo=openjdk&logoColor=white)](backend/pom.xml)
[![Spring Boot 4.0.8](https://img.shields.io/badge/Spring%20Boot-4.0.8-6db33f?logo=springboot&logoColor=white)](backend/pom.xml)
[![Vue 3.5.46](https://img.shields.io/badge/Vue-3.5.46-238b67?logo=vuedotjs&logoColor=white)](miniapp/pnpm-lock.yaml)
[![MySQL 8.4](https://img.shields.io/badge/MySQL-8.4-4479a1?logo=mysql&logoColor=white)](compose.yaml)
[![GitHub Stars](https://img.shields.io/badge/GitHub-Stars-24292f?logo=github&logoColor=white)](https://github.com/xiaoqi20/ai-health-consultation/stargazers)

AI 健康问诊是一款面向个人及慢病关注用户的智能健康档案管理与问诊辅助工具。你可以在「问一问」中发起症状与健康咨询、关联个人健康档案与检查资料，也可以集中管理体征监测、健康预警、用药提醒、智能设备与在线专家咨询。项目以微信小程序为首发目标，同时提供移动端 H5 预览。

[页面预览](#页面预览) · [业务流程](#业务流程) · [本地体验](#本地体验) · [后端联调](#后端联调) · [产品需求](docs/PRD.md)

## 页面预览

以下预览取自移动端 UI 设计原图（57 页设计稿），界面中的患者信息、健康指标与评估数值均为示意数据。真实运行时 AI 输出仅供健康参考，不能替代专业医师面诊、诊断或处方。点击图片可查看原图。

| AI 健康问一问 | 症状分析 | 健康预警详情 |
| :---: | :---: | :---: |
| <a href="prototype/11_AI健康问一问.png"><img src="prototype/11_AI健康问一问.png" width="205" alt="AI 健康问一问首页，展示健康预警横幅、每日药物小常识、快捷提问与输入入口" /></a> | <a href="prototype/14_症状分析.png"><img src="prototype/14_症状分析.png" width="205" alt="症状分析页，展示多轮问诊对话、结构化健康建议与就医咨询入口" /></a> | <a href="prototype/16_预警详情.png"><img src="prototype/16_预警详情.png" width="205" alt="健康预警详情页，展示收缩压与舒张压双折线趋势图及风险提示" /></a> |
| **健康档案** | **我的用药** | **在线专家** |
| <a href="prototype/22_健康档案.png"><img src="prototype/22_健康档案.png" width="205" alt="健康档案总览页，展示基本信息、过敏史、慢性病史与家族病史" /></a> | <a href="prototype/40_我的用药.png"><img src="prototype/40_我的用药.png" width="205" alt="我的用药页，展示用药计划列表、新建入口与提醒设置菜单" /></a> | <a href="prototype/49_在线专家.png"><img src="prototype/49_在线专家.png" width="205" alt="在线专家页，展示地区、科室、综合排序筛选与专家咨询列表" /></a> |

下载仓库后，可直接用浏览器打开 [1:1 交互原型](static/index.html) 和 [设计稿画廊](prototype/index.html)。

## 核心功能

- 在**健康档案与资料库**模块维护基本信息、过敏史、慢性病史与家族病史，按门诊病历、住院病历、检查报告等分类上传和检索附件（支持 PDF / JPG / PNG，受 JWT 鉴权保护）。
- 使用**AI 健康问一问**发起多轮健康咨询，按需授权读取个人健康档案并关联资料库或临时附件提问，返回重点关注事项、参考来源与急诊就医提醒。
- 通过**健康数据、用药与设备**模块记录并分析体征趋势、查看健康预警详情，配置多时间点用药计划与定时提醒，支持模拟设备与小米手环 9 Pro BLE 实时心率同步。
- 在**在线专家与会员积分**模块按省市、科室和评分筛选专家发起文字咨询、查看附近医院信息，并支持订阅开通与每月 300 积分权威账本管理。

## 业务流程

用户通过手机号验证码登录后，可以直接在「问一问」发起健康问答并按需关联个人档案与检查资料，也可以在档案资料、体征预警、用药提醒、智能设备、在线专家与附近医院等模块间按需使用，不要求固定顺序。

```mermaid
flowchart LR
    Login["手机号验证码登录"] --> Chat["问一问（AI 健康咨询）"]
    Login --> Profile["健康档案与资料库"]
    Profile -.->|"授权读取档案 / 关联资料"| Chat
    Chat --> Advice["健康参考建议与资料引用"]
    Advice --> FollowUp["健康预警 / 用药提醒 / 专家咨询 / 附近医院"]
    Device["智能设备 / BLE 心率同步"] --> Warning["实时体征与健康预警"]
    Warning --> Chat
```

## 本地体验

前端使用 Node.js `22.20.0` 和 pnpm。开启 Mock 模式可直接体验主要页面，无需启动后端或数据库。

```powershell
cd miniapp
pnpm install --frozen-lockfile
$env:VITE_USE_MOCK="true"; pnpm dev:h5
```

> 若使用 macOS / Linux Shell，请将最后一行替换为 `VITE_USE_MOCK=true pnpm dev:h5`。

浏览器打开 `http://localhost:5173`，输入 11 位手机号并点击获取验证码（Mock 模式会自动回填并提示演示验证码），勾选服务条款与隐私政策后点击「登录」即可进入首页。建议在浏览器的移动设备模式下预览页面。

### 微信开发者工具预览

在 `miniapp/` 中运行以下命令，然后在微信开发者工具中导入 `miniapp/dist/dev/mp-weixin/`。

```powershell
$env:VITE_USE_MOCK="true"; pnpm dev:mp-weixin
```

正式联调时，微信订阅消息授权、BLE 蓝牙连接与文件传输需在目标设备上验收。

## 后端联调

业务后端使用 `Java 17`、`Spring Boot 4.0.8`、`MyBatis-Plus 3.5.17`、`Flyway` 和 `MySQL 8.4`。以下步骤用于本地开发与全栈联调：

1. 将根目录的 `.env.example` 复制为 `.env`，按需修改 `MYSQL_ROOT_PASSWORD`、`MYSQL_PASSWORD` 等本地环境变量。从仓库根目录运行 `docker compose up -d mysql` 启动 MySQL 8.4（宿主机端口 `127.0.0.1:3307`，如后续启动 Milvus 向量库可追加 `--profile ai`）。
2. 从仓库根目录运行 `mvn -f backend/pom.xml spring-boot:run` 启动业务后端（默认监听 `http://127.0.0.1:8080`）。启动时 Flyway 会自动执行 `V1`–`V7` 建表与初始化种子数据脚本。
3. 后端默认开启本地模拟短信验证码回显（`SMS_EXPOSE_MOCK_CODE=true`），登录页发送验证码后会自动提示演示验证码；如需开启头像阿里云 OSS 上传或切换大模型服务，可在 `.env` 中配置 `OSS_*` 及 `AI_PROVIDER=openai` 相关参数。
4. 确认 `miniapp/.env.development` 中 `VITE_API_BASE_URL=http://127.0.0.1:8080` 且 `VITE_USE_MOCK=false`，在 `miniapp/` 下运行 `pnpm dev:h5`（或 `pnpm dev:mp-weixin`）即可联调。API 在线交互文档位于 `http://127.0.0.1:8080/swagger-ui.html`。

## 仓库导航

| 位置 | 内容 |
| --- | --- |
| [miniapp/](miniapp/) | unibest、uni-app、Vue 3、TypeScript 与 Pinia，包含 H5 与微信小程序患者端页面 |
| [backend/](backend/) | Java 17 + Spring Boot 4.0 业务后端、Spring Security 7 JWT 鉴权、MyBatis-Plus 与 Flyway 迁移 |
| [ai-service/](ai-service/) | AI 问诊与医疗 RAG 微服务规划规范（Python 3.13 + FastAPI + LangGraph + Milvus，待实现） |
| [admin/](admin/) | 基于 SmartAdmin 的 Web 管理端规划规范（Vue 3 + Ant Design Vue 4，待实现） |
| [docs/](docs/) | PRD、技术栈决策、接口契约草案与阶段开发日志 |
| [static/](static/) | 55 页核心原型 1:1 静态 HTML/CSS/JS 交互还原 |
| [prototype/](prototype/) | 57 页原始移动端设计稿与页面总览画廊 |

前端验证命令为 `pnpm --dir miniapp type-check`、`pnpm --dir miniapp build:h5` 和 `pnpm --dir miniapp build:mp-weixin`；后端验证命令为 `mvn -f backend/pom.xml test`。详见 [仓库开发指南](AGENTS.md) 与 [后端开发规范](backend/AGENTS.md)。
