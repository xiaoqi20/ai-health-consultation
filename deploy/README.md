# 单台云服务器零停机热更新与运维手册

本目录提供 **单台 Linux 云服务器（宿主机 systemd + Nginx 蓝绿部署）** 的完整配置与发布脚本，可在不中断在线用户请求的前提下完成后端、AI 服务、管理后台及患者端 H5 的平滑发布和秒级回滚。

---

## 1. 架构拓扑

```mermaid
flowchart LR
  User["小程序 / 患者端 H5 / 管理后台"] -->|"HTTP/HTTPS + WS (80/443)"| Nginx["宿主机 Nginx"]
  Nginx -->|"/ & /assets/ & /static/"| H5Current["/opt/ai-health/h5/current<br/>(患者端 H5 原子软链)"]
  Nginx -->|"/admin/"| AdminCurrent["/opt/ai-health/admin/current<br/>(管理后台原子软链)"]
  Nginx -->|"/api/ & /ws/"| BackendUpstream["Backend 蓝绿槽位<br/>8080 <-> 8081"]
  BackendUpstream -->|"AI_SERVICE_URL=http://127.0.0.1:8009"| NginxInternal["Nginx 内部入口<br/>127.0.0.1:8009"]
  NginxInternal --> AiUpstream["AI 服务蓝绿槽位<br/>8000 <-> 8001"]
  BackendUpstream --> SharedUploads["共享上传目录<br/>/opt/ai-health/shared/uploads"]
  AiUpstream --> SharedUploads
  BackendUpstream --> Infra["MySQL 8.4 / Redis 7.4"]
  AiUpstream --> Zilliz["Zilliz Cloud 托管版"]
```

---

## 2. 服务器首次初始化

以下操作仅需在首次搭建服务器时执行一次（请使用 `root` 或具备 `sudo` 权限的账号）。

### 2.1 创建部署目录与运行用户

```bash
# 创建专用运行用户（如使用当前运维用户，请同步修改 deploy/systemd/*.service 中的 User/Group）
sudo useradd -r -m -s /sbin/nologin aihealth || true

sudo mkdir -p /opt/ai-health/{backend/releases,ai-service/releases,admin/releases,h5/releases,shared/uploads}
sudo chown -R aihealth:aihealth /opt/ai-health
```

### 2.2 准备生产环境变量 `/opt/ai-health/.env`

将仓库根目录 `.env.example` 复制到 `/opt/ai-health/.env` 并填入真实配置（仅在服务器本地保存，`chmod 600`）：

```bash
sudo cp .env.example /opt/ai-health/.env
sudo chown aihealth:aihealth /opt/ai-health/.env
sudo chmod 600 /opt/ai-health/.env
```

**生产环境必改关键项：**

| 变量名 | 建议值 | 说明 |
|---|---|---|
| `JWT_SECRET` | 32 字节以上随机串 | 缺失时后端启动直接失败 |
| `AI_INTERNAL_TOKEN` | 高强度随机串 | 后端与 AI 服务内部鉴权密钥 |
| `AI_SERVICE_URL` | `http://127.0.0.1:8009` | 指向 Nginx 内部蓝绿入口，切勿固定写死 8000 |
| `UPLOAD_DIR` | `/opt/ai-health/shared/uploads` | 蓝绿双槽位共享文件上传目录 |
| `ALLOWED_UPLOAD_ROOT` | `/opt/ai-health/shared/uploads` | AI 服务解析上传病历/文档的根目录白名单 |
| `MYSQL_HOST` / `MYSQL_PORT` | 实际 MySQL 地址与端口 | 若直接在宿主机或云数据库运行，按实际填写（默认 `127.0.0.1:3307`） |
| `MILVUS_ENABLED` / `MILVUS_URI` / `MILVUS_TOKEN` | Zilliz Cloud 参数 | 托管向量库，天然支持双槽位共享 |
| `SWAGGER_ENABLED` | `false` | 生产环境关闭 Swagger 文档暴露 |

> **提示**：systemd 模板会自动注入 `SERVER_PORT=%i` 覆盖默认端口，因此 `/opt/ai-health/.env` 中**不要写死 `SERVER_PORT`**。

### 2.3 安装 Nginx 配置与初始 upstream 文件

```bash
# 1. 初始化默认活跃槽位（必须在加载 ai-health.conf 前创建）
echo 'server 127.0.0.1:8080 max_fails=3 fail_timeout=10s;' | sudo tee /etc/nginx/conf.d/ai-health-backend-upstream.inc >/dev/null
echo 'server 127.0.0.1:8000 max_fails=3 fail_timeout=10s;' | sudo tee /etc/nginx/conf.d/ai-health-ai-upstream.inc >/dev/null

# 2. 部署主配置并校验重载
sudo cp deploy/nginx/ai-health.conf /etc/nginx/conf.d/ai-health.conf
sudo nginx -t && sudo systemctl reload nginx
```

### 2.4 注册 systemd 模板单元与发布脚本

```bash
sudo cp deploy/systemd/ai-health-backend@.service /etc/systemd/system/
sudo cp deploy/systemd/ai-health-ai@.service /etc/systemd/system/
sudo systemctl daemon-reload

sudo cp deploy/release.sh /opt/ai-health/release.sh
sudo chmod +x /opt/ai-health/release.sh
```

> 首次上线后，若希望开机自动拉起当前活跃端口（例如 `8080` 与 `8000`），可按需执行：
> `sudo systemctl enable ai-health-backend@8080 ai-health-ai@8000`（蓝绿切换后可同步调整开机启用槽位）。

---

## 3. 日常零停机发布与秒级回滚

在本地或 CI 打包后上传至服务器临时目录（如 `/tmp/`），然后执行 `/opt/ai-health/release.sh`：

### 3.1 发布 Java 后端（8080 ↔ 8081）

```bash
# 本地构建可执行 JAR
mvn -f backend/pom.xml -DskipTests package

# 上传到服务器后执行零停机蓝绿切换
sudo /opt/ai-health/release.sh backend /tmp/ai-health-backend.jar
```

脚本执行流程：自动识别空闲端口 → 部署新版本并启动 → 轮询 `/api/health/ping` 就绪 → 原子更新 Nginx upstream 并 `reload` → 5 秒后向旧端口发送 `SIGTERM`（触发 Spring Boot `graceful` 30 秒优雅停机）。

### 3.2 发布 Python AI 服务（8000 ↔ 8001）

```bash
# 将 ai-service 目录同步到服务器 /tmp/ai-service 后执行
sudo /opt/ai-health/release.sh ai /tmp/ai-service
```

脚本执行流程：自动识别空闲端口 → 复制源码并在新版本目录执行 `uv sync --frozen --no-dev` → 启动并轮询 `/health` 就绪 → 原子切换 `127.0.0.1:8009` 内部 Nginx upstream → 优雅停止旧端口。

### 3.3 发布管理后台与患者端 H5（原子软链切换）

```bash
# 本地构建并发布管理后台
pnpm --dir admin build
sudo /opt/ai-health/release.sh admin /tmp/admin-dist

# 本地构建并发布患者端 H5（生产地址按实际域名或 IP 传入）
VITE_API_BASE_URL=http://<SERVER_HOST> VITE_USE_MOCK=false VITE_ENABLE_CONSULT_STREAM=true pnpm --dir miniapp build:h5
sudo /opt/ai-health/release.sh h5 /tmp/h5-dist
```

### 3.4 更新 Nginx 反代配置

```bash
# 自动备份至 /opt/ai-health/shared/ 后写入并执行 nginx -t 校验，失败自动回退
sudo /opt/ai-health/release.sh nginx /tmp/ai-health.conf
```

### 3.5 查看状态与一键回滚

```bash
# 查看各端当前在线端口与版本软链
sudo /opt/ai-health/release.sh status

# 秒级回滚（拉起上一槽位探活通过后切回流量）
sudo /opt/ai-health/release.sh rollback backend
sudo /opt/ai-health/release.sh rollback ai
sudo /opt/ai-health/release.sh rollback admin
sudo /opt/ai-health/release.sh rollback h5
```

---

## 4. 生产运维避坑清单

1. **Flyway 数据库迁移兼容（先扩后缩）**：蓝绿切换期间新旧两个版本的 Java 后端会短暂同时连同一个 MySQL。新增表或新增可空/带默认值列是安全的；**禁止**在单次发版中直接删除列、重命名列或修改不兼容字段类型，应拆成「加新列兼容双读写 → 下线旧版后再发一次删旧列」两步完成。
2. **2C4G 轻量服务器内存控制**：蓝绿切换的几秒到几十秒内新旧实例会短暂共存。`ai-health-backend@.service` 已通过 `-Xms256m -Xmx768m` 限制单槽位 JVM 堆内存，建议服务器开启 `2GB ~ 4GB` Swap 作为极端峰值的安全兜底，且每次尽量按 **先后端、再 AI（或先 AI 再后端）** 的顺序分步发布，避免多端同时双开实例。
3. **微信小程序“热更新”合规机制**：微信端不支持动态下发代码包，请在 `miniapp/` 中接入 `uni.getUpdateManager()` 自动提示用户重启更新；上线新版本配合微信公众平台「分阶段发布」灰度放量；文案、推荐提问与业务开关尽量通过管理端配置走接口动态下发。
4. **无需发布代码的实时变更**：医学知识库文档上传/重建索引会实时写入 Zilliz Cloud；热点配置与预警规则依托后端 L1 本地缓存 + Redis Pub/Sub 广播，管理端修改后多槽位会自动同步刷新。

---

## 5. GitHub Actions 自动检测与零停机热更新（CI/CD）

仓库已在 `.github/workflows/` 中配齐两条自动化流水线：

- **`ci.yml`（四端质量门禁）**：PR 与 `main` 分支每次提交自动按改动目录执行检测（`backend` Maven 单测、`ai-service` Pytest、`admin` 构建、`miniapp` TS 类型检查、`deploy/release.sh` 语法检查），未配置服务器密钥也可直接运行。
- **`deploy.yml`（单机零停机发布）**：当 `main` 分支合入 `backend/`、`ai-service/`、`admin/`、`miniapp/` 或 `deploy/nginx/ai-health.conf` 代码（或在 GitHub Actions 页面手动触发 `workflow_dispatch`）时，在 GitHub Runner 完成测试与打包，然后通过 SSH 上传至服务器并按 `nginx -> admin -> h5 -> backend -> ai` 串行调用 `/opt/ai-health/release.sh` 完成热更新。

> **患者端 H5 API 基地址**：`deploy.yml` 默认将 `VITE_API_BASE_URL` 设为 `http://${{ secrets.SERVER_HOST }}`；若线上已绑定 HTTPS 域名，可在 GitHub 仓库 `Settings -> Secrets and variables -> Actions -> Variables` 新增 `H5_API_BASE_URL`（如 `https://your-domain.com`）自动覆盖。

### 5.1 配置 GitHub Repository Secrets

进入 GitHub 仓库 `Settings -> Secrets and variables -> Actions -> New repository secret`，按需添加：

| Secret 名称 | 是否必填 | 说明 |
|---|---|---|
| `SERVER_HOST` | 必填 | 云服务器公网 IP 或域名 |
| `SERVER_USER` | 必填 | SSH 登录部署用户名（建议专用非 root 账号，如 `deploy`） |
| `SERVER_SSH_KEY` | 必填 | 用于免密登录服务器的 SSH 私钥全文 |
| `SERVER_PORT` | 可选 | SSH 端口，留空默认 `22` |
| `SERVER_SSH_KNOWN_HOSTS` | 推荐 | 服务器主机指纹，防中间人攻击；可用 `ssh-keyscan -p <端口> <服务器IP>` 生成 |

> 未配置 `SERVER_HOST` / `SERVER_USER` / `SERVER_SSH_KEY` 时，`push` 到 `main` 会自动跳过发布步骤而不报错；手动点击 `workflow_dispatch` 则会明确提示缺少密钥。

### 5.2 服务器配置最小权限免密 sudo

假设 GitHub 使用的 SSH 用户为 `deploy`，仅授予其免密执行 `/opt/ai-health/release.sh` 的权限（绝不给全量 `NOPASSWD: ALL`）：

```bash
echo 'deploy ALL=(root) NOPASSWD: /opt/ai-health/release.sh' | sudo tee /etc/sudoers.d/ai-health-deploy >/dev/null
sudo chmod 440 /etc/sudoers.d/ai-health-deploy
sudo visudo -cf /etc/sudoers.d/ai-health-deploy
```

### 5.3 手动点选发布

在 GitHub 仓库 **Actions -> CD - 单机零停机热更新 -> Run workflow** 中，可独立勾选 `deploy_backend`、`deploy_ai`、`deploy_admin`、`deploy_h5`、`deploy_nginx` 按需发布指定模块。

