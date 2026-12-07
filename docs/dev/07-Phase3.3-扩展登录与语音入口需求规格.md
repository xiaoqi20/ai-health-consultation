# Phase 3.3：扩展登录与语音入口需求规格

> **对应原型**：[05_账号密码登录.png](../../prototype/05_账号密码登录.png)、[06_注册.png](../../prototype/06_注册.png)、[07_找回密码.png](../../prototype/07_找回密码.png)、[08_密码-手机号找回.png](../../prototype/08_密码-手机号找回.png)、[09_修改密码.png](../../prototype/09_修改密码.png)、[13_输入状态.png](../../prototype/13_输入状态.png)  
> **对应 PRD**：`ACC-02`、`ACC-03`、`ACC-07`、`AI-06`  
> **关联契约**：[03-用户端接口契约草案.md](./03-用户端接口契约草案.md)｜[02-用户端路由与原型映射表.md](./02-用户端路由与原型映射表.md)

---

## 1. 需求范围与架构边界

### 1.1 纳入范围
- **账号密码认证体系**（原型 `05`–`09`｜PRD `ACC-02`、`ACC-03`）：手机号 + 密码登录、手机号注册并设置密码、忘记密码找回重置、设置页首次设置密码与修改密码。
- **微信快捷登录与账号绑定**（原型 `03`/`05`｜PRD `ACC-07`）：微信小程序 `wx.login` 全栈闭环（支持真实配置与本地模拟开关）、首次微信登录绑定手机号、设置页查看绑定状态与解绑；Apple 登录在微信小程序端按条件编译隐藏，非小程序端做平台提示。
- **AI 问诊语音输入**（原型 `13`｜PRD `AI-06`）：AI 问一问输入框麦克风能力检测、前置权限说明与被拒引导、录音交互与取消、`backend/` 鉴权代理（音频不落盘）+ `ai-service/` 统一转写（支持 `mock` 离线演示与 OpenAI 兼容真实 ASR）、转写文本回填输入框并保留文字回退。

### 1.2 明确排除项与红线
- **不新增邮箱 / 用户名登录字段**：复用既有用户表预留的密码哈希与微信 OpenID 字段，**零数据库改表（不新增 Flyway 迁移脚本）**。
- **不纳入专家语音 / 视频咨询**：维持现有文字咨询及“待供应商、排班与计费规则确认后开放”的说明。
- **音频流阅后即焚**：语音仅在内存中流式转发至 `ai-service/` 完成转写，用完即释放，**严禁**写入 `backend/uploads/`、本地磁盘或对象存储，且日志禁止打印敏感病症全文与密钥。
- **小程序直连红线**：`miniapp/` 仅调用 Java `backend/` `/api/app/**` 接口，严禁直连 `ai-service/` 或外部第三方语音/微信接口。

---

## 2. 模块一：账号密码认证体系（原型 `05`–`09`）

### 2.1 页面与路由映射

| 原型 | 场景 | 小程序路径 / 视图 | 登录访问控制 |
|---|---|---|---|
| `05` | 账号密码登录 | `/pages/login/index`（`viewState = '05'`） | 登录白名单 |
| `06` | 注册（手机号 + 验证码 + 设置密码） | `/pages/login/index`（`viewState = '06'`） | 登录白名单 |
| `07` / `08` | 找回密码（输入手机号 → 验证码核验 → 重置密码） | `/pages-sub/settings/reset-password` | **登录白名单** |
| `09` | 设置页「设置密码 / 修改密码」 | `/pages-sub/settings/change-password` | 需登录 |

> 注：需同步将 `/pages-sub/settings/reset-password` 纳入 `miniapp/src/interceptors/route.ts` 登录白名单，否则未登录用户从登录页点击“忘记密码”将被路由守卫拦截。

### 2.2 密码与验证码通用规则
1. **密码复杂度校验（前后端一致）**：
   - 长度 `8~20` 位；
   - 必须同时包含英文字母与数字；
   - 不允许包含空白字符；
   - 密码输入框均提供明文/密文切换图标；后端统一使用 BCrypt 加密存储，严禁明文落库或返回。
2. **协议合规留痕（`ACC-04`）**：
   - 账号密码登录（`05`）、注册（`06`）提交前均强校验用户已主动勾选《服务条款》《隐私政策》《儿童个人信息保护政策》；
   - 登录或注册成功后写入协议同意留痕记录。
3. **短信验证码场景隔离**：
   - `POST /api/app/auth/sms/send` 扩展可选字段 `scene`（默认 `LOGIN`，向下兼容现有登录调用），支持枚举值：
     - `LOGIN`：短信验证码登录
     - `REGISTER`：新用户注册
     - `RESET_PASSWORD`：找回重置密码
     - `CHANGE_PASSWORD`：登录后设置/修改密码
     - `WECHAT_BIND`：微信首次登录绑定手机号
   - Redis 缓存 Key 按 `scene + phone` 隔离（防止不同场景验证码串用），保留 60 秒冷却、5 分钟有效期、单次验证即消费销毁及防爆破机制（Redis 异常自动降级本机内存）。
   - `REGISTER` 发码前可提前校验手机号是否已注册；`RESET_PASSWORD` 对未注册手机号返回友好提示，避免暴露多余敏感信息。

### 2.3 注册流程（原型 `06`）
1. **表单项**：11 位手机号、6 位短信验证码（60 秒倒计时 + “收不到验证码”帮助入口）、设置密码（8~20 位字母数字）、确认密码、协议勾选。
2. **冲突处理**：若该手机号已存在账号，明确拦截并提示「该手机号已注册，请直接登录或找回密码」，提供一键跳转登录视图。
3. **注册成功**：BCrypt 加密写入密码哈希、记录协议留痕，直接签发 JWT 并进入 `/pages/ai-chat/index`。

### 2.4 密码登录与防爆破（原型 `05`）
1. **视图切换**：登录页支持在 `03`（一键登录演示）、`04`（验证码登录）、`05`（账号密码登录）、`06`（快速注册）之间切换；`05` 页面提供「注册」与「忘记密码」入口。
2. **状态校验**：
   - 禁用账号拒绝登录并提示联系管理员；
   - 若该手机号曾通过短信验证码注册但**尚未设置密码**，返回明确引导：「该账号尚未设置密码，请使用短信验证码登录或点击“忘记密码”设置」。
3. **连续输错锁定**：
   - 同一手机号密码连续输错 **5 次**，锁定 **15 分钟**（基于 Redis 计数 + 异常自动降级本机内存），错误提示告知剩余锁定分钟数；
   - 密码登录成功或找回密码重置成功后立即清零错误计数。

### 2.5 忘记密码 / 找回密码（原型 `07`–`08` → 重置）
1. **步骤 1（输入手机号）**：用户输入 11 位手机号，点击“下一步”触发 `RESET_PASSWORD` 场景验证码发送并进入步骤 2。
2. **步骤 2（短信核验）**：展示脱敏手机号与验证码倒计时（含“收不到验证码”帮助弹窗），输入验证码提交 `POST /api/app/auth/password/reset/verify`；校验通过后后端签发一次性短时 `resetTicket`（5 分钟有效，存 Redis 并支持内存降级）。
3. **步骤 3（设置新密码）**：用户输入新密码与确认密码，携带 `resetTicket` 提交 `POST /api/app/auth/password/reset`；后端核验并销毁 `resetTicket`、更新 BCrypt 密码哈希并清除登录失败锁定计数。
4. **完成跳转**：提示密码重置成功，引导返回账号密码登录页（可自动回填手机号）。

### 2.6 设置页「账号安全」（原型 `09`）
1. **用户信息字段扩展**：`GET /api/app/user/me` 与登录返回的用户信息新增布尔字段 `hasPassword`（是否已设置密码）与 `wxBound`（是否已绑定微信）。
2. **设置页入口**：在 `/pages-sub/settings/index` 新增「账号安全」区块，包含：
   - **设置密码 / 修改密码**（`/pages-sub/settings/change-password`）：文案根据 `hasPassword` 动态展示；
   - **微信账号绑定**：展示「已绑定 / 未绑定」，支持点击绑定或二次确认解绑（详见第 3 节）。
3. **设置 / 修改密码交互**：
   - `hasPassword = false`（首次设置）：当前账号手机号只读脱敏展示 + `CHANGE_PASSWORD` 短信验证码 + 新密码 + 确认密码（`mode = SET_BY_SMS`）。
   - `hasPassword = true`（修改密码）：支持两个验证 Tab 切换：
     - **原密码验证**（`mode = CHANGE_BY_OLD`）：原密码 + 新密码 + 确认密码（新密码不能与原密码相同）；
     - **短信验证码验证**（`mode = CHANGE_BY_SMS`）：当前绑定手机号短信验证码 + 新密码 + 确认密码。
   - **会话失效**：设置或修改密码成功后，后端立即将当前请求携带的 Bearer Token 加入黑名单使其失效，前端清除本地登录态并引导至 `/pages/login/index` 重新登录。

---

## 3. 模块二：微信 / Apple 快捷登录与绑定管理（PRD `ACC-07`）

### 3.1 微信小程序快捷登录闭环
1. **前置条款校验**：点击微信登录图标前，必须已勾选同意用户协议与隐私政策，否则提示并阻止触发授权。
2. **端侧凭证获取**：
   - **微信小程序端（`#ifdef MP-WEIXIN`）**：调用 `uni.login({ provider: 'weixin' })` 获取临时登录凭证 `code`；若用户取消或系统授权失败，给出友好提示并留在登录页。
   - **非小程序端（如 H5 本地调试）**：若后端开启 `app.wechat.mock-enabled=true`，允许传约定模拟 `code` 体验完整登录与绑定流程；否则提示「请在微信小程序中使用微信快捷登录」。
3. **后端 `code2session` 适配**：
   - 生产 / 真实调试模式（`WX_MOCK_ENABLED=false` 且配置 `WX_APP_ID`、`WX_APP_SECRET`）：后端通过 HTTP 客户端调用微信官方 `jscode2session` 接口换取 `openid`；
   - 本地模拟模式（默认 `WX_MOCK_ENABLED=true`）：基于传入 `code` 生成稳定可复现的本地模拟 `wx_openid`（例如 `mock_openid_<sha256前16位>`），确保离线与自动化测试全链路可用。
4. **登录结果两分支**：
   - **分支 A（已绑定微信）**：查出绑定该 `wx_openid` 的有效账号（禁用状态直接拦截），记录协议同意留痕，直接签发 JWT 登录进入首页。
   - **分支 B（首次微信登录，未绑定账号）**：
     - 后端不创建空壳账号，生成一个一次性 `bindTicket`（UUID，存 Redis 5 分钟有效，绑定成功后立即销毁，关联本次 `wx_openid`），返回 `{ needBindPhone: true, bindTicket }`；
     - 登录页切换至「绑定手机号」引导态：用户输入 11 位手机号 + `WECHAT_BIND` 短信验证码提交 `POST /api/app/auth/login/wechat/bind`；
     - 后端绑定处理三条子规则：
       1. 手机号**未注册** → 自动创建账号并绑定该 `wx_openid`，记录协议留痕，签发 JWT；
       2. 手机号**已注册且未绑定微信** → 将该 `wx_openid` 绑定至已有账号（完整继承既有健康档案、资料库、积分与订阅状态），记录协议留痕，签发 JWT；
       3. 手机号**已注册且已绑定其他微信账号** → **拒绝覆盖**，返回业务错误 `40000` 并提示：「该手机号已绑定其他微信账号，请使用手机号验证码登录后在“设置-账号安全”中解绑原微信」。

### 3.2 设置页微信绑定与解绑
- **状态展示**：设置页「账号安全」展示微信绑定状态（`wxBound ? '已绑定' : '未绑定'`）。
- **已登录状态下绑定**：未绑定时，在微信小程序端点击可调用 `uni.login` 提交 `POST /api/app/user/wechat/bind`；后端同样校验该 `wx_openid` 未被其他账号占用后写入绑定。
- **二次确认解绑**：已绑定时点击弹出二次确认弹窗「解绑后将无法使用该微信快捷登录，仍可使用手机号登录」，确认后调用 `DELETE /api/app/user/wechat/bind` 清空 `wx_openid` 并刷新本地用户资料（因手机号始终非空，解绑不会造成账号无法找回）。

### 3.3 Apple 登录平台策略
- **微信小程序端**：使用条件编译 `#ifndef MP-WEIXIN` **隐藏 Apple 登录图标**，仅展示微信快捷登录，避免小程序提审因出现无关第三方平台登录入口产生审核风险。
- **非小程序端（如 H5）**：保留 Apple 图标维持原页面视觉对称，点击时提示「Apple 登录仅支持 iOS 客户端，当前请使用微信或手机号登录」。

---

## 4. 模块三：AI 问诊语音输入入口（原型 `13`｜PRD `AI-06`）

### 4.1 小程序交互与权限规范（`/pages/ai-chat/index`）
1. **能力检测与环境回退**：
   - 点击输入框右侧麦克风图标时，先检测 `typeof uni.getRecorderManager === 'function'`；
   - 不支持录音的环境（如部分 H5 浏览器）直接提示「当前环境暂不支持语音录入，请使用文字输入」，并自动聚焦文字输入框。
2. **前置用途说明与权限引导**：
   - 首次触发录音或未授予 `scope.record` 权限时，先弹窗向用户说明用途：「需要使用您的麦克风录制健康咨询语音，并转换为文字填入提问框，录音不会永久保存」；
   - 若用户拒绝麦克风权限，弹窗提供「去开启权限」（调用 `uni.openSetting`）与「改用文字输入」两个清晰操作，绝不阻塞主流程文字问答。
3. **录音交互细节**：
   - 打开底部语音录制面板（支持点击「开始录音 / 完成转写」与「取消」操作）：
     - 展示实时录音计时（`00:01` ~ `01:00`）与声波反馈动画；
     - 录音参数：`format: 'mp3'`、`sampleRate: 16000`、`numberOfChannels: 1`、`encodeBitRate: 48000`；
     - 录音时长 `< 1` 秒：提示「说话时间太短，请重新录入」，不发起上传；
     - 达到 `60` 秒上限：自动停止录音并触发上传转写。
4. **转写回填与可编辑原则**：
   - 上传期间展示「正在识别语音…」状态，支持取消等待；
   - 转写成功后，将识别文本**追加回填至提问输入框**（不直接自动发送给 AI，允许用户核对、修改或补充病历附件后主动点击发送）；
   - 若服务端返回 `degraded: true`（如本地 `mock` 演示模式），给出轻量提示「当前为模拟语音转写结果，可编辑后发送」；
   - 若识别失败或内容为空，Toast 提示「未识别到清晰语音，请重试或改用文字输入」，保留输入框既有内容不丢失。

### 4.2 服务端代理与 ASR 分层设计
1. **Java `backend/` 代理接口（`POST /api/app/consult/voice/transcribe`）**：
   - 强校验患者端 Bearer JWT，记录脱敏请求日志（不记录音频内容与转写病症全文）；
   - 入参校验：音频文件非空、允许格式 `mp3 / wav / m4a / aac / webm`、文件大小 `≤ 5MB`、可选 `durationSec` 在 `1~60` 之间；
   - 频控保护：单用户每分钟最多发起 **10 次** 语音转写请求（Redis + 内存降级限流）；
   - 内存直转：直接将内存中的音频字节流通过 `RestClient` 转发至 Python `ai-service/` `/internal/ai/transcribe`，**不落盘**；
   - 异常降级：当 `ai-service/` 超时或不可用时，按 `app.ai.fallback-enabled` 策略安全降级或返回可理解错误码引导文字输入。
2. **Python `ai-service/` 转写接口（`POST /internal/ai/transcribe`）**：
   - 强制校验 `X-Internal-Token` 请求头；
   - 在 `ai-service/app/core/config.py` 新增 ASR 配置项：
     - `ASR_PROVIDER`（默认跟随 `AI_PROVIDER`，支持 `mock` / `openai_compatible`）
     - `ASR_BASE_URL`（未单独设置时复用 `LLM_BASE_URL`）
     - `ASR_API_KEY`（未单独设置时复用 `LLM_API_KEY`）
     - `ASR_MODEL`（默认 `whisper-1`）
   - **`mock` 模式**：校验上传音频非空后，稳定返回常见健康咨询演示文本（结合音频时长/字节摘要挑选，标记 `provider="mock", degraded=true`），保障离线开发、测试与演示可复现；
   - **真实模式（`openai_compatible`）**：使用异步 `httpx` 调用 `{ASR_BASE_URL}/audio/transcriptions`（`multipart/form-data`，`language="zh"`），解析返回文本并过滤空白内容；上游异常时记录脱敏日志并回退或返回降级提示。

---

## 5. 全栈接口契约与配置汇总

### 5.1 患者端接口（`/api/app/**`）

| 能力 | 方法与路径 | 鉴权 | 请求核心字段 | 响应核心字段 |
|---|---|---|---|---|
| 发送短信验证码（扩展） | `POST /api/app/auth/sms/send` | 白名单 | `phone`, `scene?`（默认 `LOGIN`，可选 `REGISTER`/`RESET_PASSWORD`/`CHANGE_PASSWORD`/`WECHAT_BIND`） | `{ expireSeconds, cooldownSeconds, mockCode? }` |
| 手机号注册（带密码） | `POST /api/app/auth/register` | 白名单 | `phone`, `code`, `password`, `agreedTerms`, `termsVersion` | `LoginVO` |
| 手机号密码登录 | `POST /api/app/auth/login/password` | 白名单 | `phone`, `password`, `agreedTerms`, `termsVersion` | `LoginVO` |
| 忘记密码-校验验证码 | `POST /api/app/auth/password/reset/verify` | 白名单 | `phone`, `code` | `{ resetTicket, expiresIn }` |
| 忘记密码-重置密码 | `POST /api/app/auth/password/reset` | 白名单 | `phone`, `resetTicket`, `newPassword` | `null` |
| 微信小程序快捷登录 | `POST /api/app/auth/login/wechat` | 白名单 | `code`, `agreedTerms`, `termsVersion` | `{ needBindPhone, bindTicket?, loginData?: LoginVO }` |
| 微信首次登录绑定手机号 | `POST /api/app/auth/login/wechat/bind` | 白名单 | `bindTicket`, `phone`, `code`, `agreedTerms`, `termsVersion` | `LoginVO` |
| 获取当前用户信息（扩展） | `GET /api/app/user/me` | 需登录 | — | 既有 `UserProfileVO` + `hasPassword`, `wxBound` |
| 设置/修改登录密码 | `PUT /api/app/user/password` | 需登录 | `mode`（`SET_BY_SMS`/`CHANGE_BY_OLD`/`CHANGE_BY_SMS`）, `oldPassword?`, `smsCode?`, `newPassword` | `null` |
| 已登录账号绑定微信 | `POST /api/app/user/wechat/bind` | 需登录 | `code` | `UserProfileVO` |
| 已登录账号解绑微信 | `DELETE /api/app/user/wechat/bind` | 需登录 | — | `UserProfileVO` |
| AI 问诊语音转文字 | `POST /api/app/consult/voice/transcribe` | 需登录 | `multipart/form-data`: `file`（≤5MB）, `durationSec?` | `{ text, durationSec, provider, degraded }` |

### 5.2 AI 内部服务接口（`ai-service/`）

| 能力 | 方法与路径 | 鉴权 | 请求体 | 响应体 |
|---|---|---|---|---|
| 语音转文字 | `POST /internal/ai/transcribe` | `X-Internal-Token` | `multipart/form-data`: `file`, `language="zh"`, `duration_sec?` | `{ text, language, provider, degraded }` |

### 5.3 新增环境变量清单（仅写入 `.env.example` 与配置类，严禁提交真实密钥）

| 所在服务 | 变量名 | 默认值（本地开发） | 说明 |
|---|---|---|---|
| `backend/` | `WX_MOCK_ENABLED` | `true` | 是否开启微信登录本地模拟模式 |
| `backend/` | `WX_APP_ID` | 空 | 微信小程序 AppID（关闭模拟模式时必填） |
| `backend/` | `WX_APP_SECRET` | 空 | 微信小程序 AppSecret（关闭模拟模式时必填） |
| `ai-service/` | `ASR_PROVIDER` | 跟随 `AI_PROVIDER` | 语音识别模式：`mock` / `openai_compatible` |
| `ai-service/` | `ASR_BASE_URL` | 跟随 `LLM_BASE_URL` | OpenAI 兼容 ASR 服务地址 |
| `ai-service/` | `ASR_API_KEY` | 跟随 `LLM_API_KEY` | ASR 服务密钥 |
| `ai-service/` | `ASR_MODEL` | `whisper-1` | 语音识别模型名称 |

---

## 6. 验收标准（AC）

1. **账号密码闭环**：
   - 未注册手机号通过 `06` 注册（验证码 + 8~20 位字母数字密码 + 协议勾选）成功登录，并可用该密码在 `05` 登录；已注册手机号在 `06` 注册被明确拦截。
   - 仅短信登录过的无密码账号在 `05` 密码登录收到清晰引导提示；设置页展示「设置密码」且能通过验证码设密；已设密码账号支持原密码或验证码改密，改密后旧 Token 立即失效。
   - 密码连续错误 5 次触发 15 分钟锁定；走 `07 → 08 → 09` 忘记密码流程重置后解除锁定并可用新密码登录；不同 `scene` 的验证码不可跨场景混用。
2. **微信快捷登录闭环**：
   - 微信小程序端隐藏 Apple 图标；微信登录支持模拟模式与真实 `wx.login` 模式；未绑定微信通过 `bindTicket` 绑定手机号（未注册自动建号、已注册未绑微信保留历史数据、已绑他号拒绝覆盖并引导解绑）；二次微信登录直进首页。
   - 设置页展示微信绑定状态，支持登录态下绑定与二次确认解绑。
3. **语音输入闭环**：
   - 首次触发麦克风展示用途说明；拒绝权限提供「去开启权限」与「改用文字输入」回退；不支持录音的环境直接提示并聚焦文字输入框。
   - 录音 `<1s` 拦截、最长 `60s` 自动停止、支持取消；转写结果回填输入框可编辑后再发；`AI_PROVIDER=mock` 离线稳定演示，`ai-service` 异常时平滑降级不阻塞文字提问；磁盘零音频残留。
4. **全栈构建与测试验证**：
   - `mvn -f backend/pom.xml test`、`uv --directory ai-service run pytest`、`pnpm --dir miniapp type-check` 与 `pnpm --dir miniapp build:mp-weixin` 均零报错通过，并覆盖上述核心分支的自动化单测。
