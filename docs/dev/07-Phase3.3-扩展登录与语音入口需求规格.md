# Phase 3.3：扩展登录与语音入口需求规格

> **对应原型**：[05_账号密码登录.png](../../prototype/05_账号密码登录.png)、[06_注册.png](../../prototype/06_注册.png)、[07_找回密码.png](../../prototype/07_找回密码.png)、[08_密码-手机号找回.png](../../prototype/08_密码-手机号找回.png)、[09_修改密码.png](../../prototype/09_修改密码.png)、[13_输入状态.png](../../prototype/13_输入状态.png)  
> **对应 PRD**：`ACC-02`、`ACC-03`、`ACC-07`、`AI-06`  
> **关联契约**：[03-用户端接口契约草案.md](./03-用户端接口契约草案.md)｜[02-用户端路由与原型映射表.md](./02-用户端路由与原型映射表.md)  
> **修订（2026-12-07）**：语音输入升级为流式识别（边说边出字、实时纠错）；ASR 配置与 LLM 解耦并改用流式识别服务；补充降级红线、超时预算与合规要求。

---

## 1. 需求范围与架构边界

### 1.1 纳入范围
- **账号密码认证体系**（原型 `05`–`09`｜PRD `ACC-02`、`ACC-03`）：手机号 + 密码登录、手机号注册并设置密码、忘记密码找回重置、设置页首次设置密码与修改密码。
- **微信快捷登录与账号绑定**（原型 `03`/`05`｜PRD `ACC-07`）：微信小程序 `wx.login` 全栈闭环（支持真实配置与本地模拟开关）、首次微信登录绑定手机号、设置页查看绑定状态与解绑；Apple 登录在微信小程序端按条件编译隐藏，非小程序端做平台提示。
- **AI 问诊流式语音输入**（原型 `13`｜PRD `AI-06`）：AI 问一问输入框麦克风能力检测、前置权限说明与被拒引导、录音交互与取消；经 `backend/` 鉴权与流式代理（音频始终不落盘）接入 `ai-service/` 统一流式转写（`mock` 离线演示 / 云实时识别），识别文本在输入框中**边说边持续上屏、实时纠错**；流式不可用时自动回退整段转写，并保留文字输入回退。

### 1.2 明确排除项与红线
- **不新增邮箱 / 用户名登录字段**：复用既有用户表预留的密码哈希与微信 OpenID 字段，**零数据库改表（不新增 Flyway 迁移脚本）**。
- **不纳入专家语音 / 视频咨询**：维持现有文字咨询及“待供应商、排班与计费规则确认后开放”的说明。
- **音频流阅后即焚**：流式音频帧与整段音频仅在内存中转发至 `ai-service/` 完成转写，会话结束即释放，**严禁**写入 `backend/uploads/`、本地磁盘或对象存储，且日志禁止打印音频内容、转写病症全文与密钥。
- **小程序直连红线**：`miniapp/` 仅调用 Java `backend/` 的 `/api/app/**` 接口与 `wss` 语音流通道，严禁直连 `ai-service/` 或外部第三方语音/微信接口。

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

## 4. 模块三：AI 问诊流式语音输入入口（原型 `13`｜PRD `AI-06`）

### 4.1 小程序交互与权限规范（`/pages/ai-chat/index`）

1. **能力检测与环境回退**：
   - 点击输入框右侧麦克风图标时，先检测 `typeof uni.getRecorderManager === 'function'` 与 `typeof uni.connectSocket === 'function'`；
   - 不支持录音的环境（如部分 H5 浏览器）直接提示「当前环境暂不支持语音录入，请使用文字输入」，并自动聚焦文字输入框。
2. **前置用途说明与权限引导**：
   - 首次触发录音或未授予 `scope.record` 权限时，先弹窗向用户说明用途：「需要使用您的麦克风录制健康咨询语音，并实时转换为文字填入提问框；语音仅用于本次转写，不会保存在我方服务器」；
   - 若用户拒绝麦克风权限，弹窗提供「去开启权限」（调用 `uni.openSetting`）与「改用文字输入」两个清晰操作，绝不阻塞主流程文字问答。
3. **录音交互细节**：
   - 打开底部语音面板并建立流式转写会话，展示实时录音计时（`00:01` ~ `01:00`）与声波反馈动画；
   - 录音参数：`format: 'PCM'`、`sampleRate: 16000`、`numberOfChannels: 1`、`frameSize: 3`（约 100ms/帧；iOS 实际回调字节可能与设置值不同，实现以 `frameBuffer` 实际长度为准），帧数据以二进制经 `uni.connectSocket` 上行；
   - 录音时长 `< 1` 秒且未产生识别文本：提示「说话时间太短，请重新录入」，不发起转写会话；
   - 达到 `60` 秒上限：自动停止录音并收尾；
   - 支持「完成」（停止并保留本次转写文本）与「取消」（丢弃本次转写并恢复进入语音输入前的文本）两种操作。
4. **流式上屏与实时纠错（核心）**：
   - 输入框渲染由「已定稿文本（正常颜色）」+「当前句候选文本（浅灰/虚下划线，标识“识别中，可能变化”）」两部分组成；
   - 同一句收到新的候选（`partial`）时**整体替换**该句候选文本，形成用户可感知的实时纠错；该句定稿（`final`）到达后以最终文本并入定稿区并清除候选；
   - 句切分与标点由语音识别服务自动完成；用户点击「完成」立即触发尾部定稿；
   - 收尾后 `2s` 内完成文本合并，输入框恢复完全可编辑（支持用户手工改正错别字）；
   - 输入框已有文字时，语音文本追加到末尾并以换行分隔，不覆盖用户已输入内容；
   - 转写全程不自动发送，由用户核对、修改后主动点击发送（医疗安全红线）。
5. **降级与失败处理**：
   - 会话建立失败、首个候选超过 `3s` 或上游异常：提示「流式识别暂不可用，已切换整段识别」，客户端将本地内存缓冲的本次 PCM 帧封装为 WAV 后自动回退调用整段转写接口（见 4.3），期间展示「正在识别语音…」；
   - 整段转写仍失败：Toast 提示「未识别到清晰语音，请重试或改用文字输入」，保留输入框既有内容不丢失；
   - `mock` 模式：按时间节奏模拟 `partial → final` 流式事件，并以 `degraded = true` 明示「当前为模拟语音转写结果，可编辑后发送」。

### 4.2 流式架构与消息协议

链路：`miniapp` --wss→ `backend` `/ws/app/consult/voice/stream` --ws（内部）→ `ai-service` `/internal/ai/transcribe/stream` --wss→ 云实时语音识别服务。

1. **鉴权**：`backend/` 在 WebSocket 握手阶段校验患者端 Bearer JWT（优先 `Authorization` 请求头，环境不支持时以 `token` 查询参数兜底且日志脱敏），鉴权通过后分配 `sessionId`；`ai-service/` 侧强制校验 `X-Internal-Token`。
2. **上行帧协议**（客户端 → 服务端）：
   - 控制帧（JSON 文本）：`start`（`format = pcm`、`sampleRate = 16000`、`channels = 1`、`durationCapSec = 60`）、`stop`、`cancel`；
   - 音频帧（二进制）：PCM 16bit 小端、单声道、16kHz，约 100ms/帧。
3. **下行事件协议**（服务端 → 客户端）：
   - `ready`：会话建立；
   - `partial`：`{ segmentId, text }`，当前句候选文本（同句替换语义）；
   - `final`：`{ segmentId, text }`，句子定稿文本（含标点）；
   - `done`：`{ text }`，收尾后的汇总文本；
   - `error`：`{ code, message, fallback }`，`fallback = "batch"` 表示建议回退整段转写。
4. **超时与保护**：握手 `5s`；上游首个候选 `3s`；空闲 `15s` 自动关闭；单会话硬上限 `75s`；单用户并发 `1` 路、每分钟最多建立 `10` 次会话（Redis + 内存降级限流）。
5. **音频零持久化**：三端全程内存直传，不落盘、不进对象存储、不写日志；会话结束立即释放缓冲。客户端仅在内存中临时缓冲本次 PCM 帧用于兜底封装 WAV，会话结束即清空。

### 4.3 服务端代理与 ASR 分层设计

1. **Java `backend/` 代理**：
   - **流式主链路 `WS /ws/app/consult/voice/stream`**：完成 JWT 鉴权与限流后，仅做二进制帧与事件的双向透明转发，使用 JDK `java.net.http.WebSocket` 连接 `ai-service/`，不引入第三方 WebSocket 客户端库；
   - **整段兜底链路 `POST /api/app/consult/voice/transcribe`**：强校验 Bearer JWT；入参校验音频非空、允许格式 `wav / mp3 / m4a / aac / webm`、文件大小 `≤ 5MB`；**以音频头解析真实时长**，客户端 `durationSec` 仅作提示，超过 `62s` 直接拒收；频控单用户每分钟最多 `10` 次（Redis + 内存降级限流）；内存直转 `ai-service/`，转发超时 `30s`；
   - **上传限制**：`spring.servlet.multipart.max-file-size=5MB`、`max-request-size=6MB`（默认 1MB 会导致 5MB 音频直接拒绝）。
2. **Python `ai-service/` 转写服务**：
   - **流式接口 `WS /internal/ai/transcribe/stream`**：桥接云实时识别会话（默认 DashScope `fun-asr-realtime`，可切换 `qwen-audio-3.1-asr-flash-streaming`），将上游中间结果映射为 `partial / final` 事件；全局并发上限 `ASR_MAX_CONCURRENCY`，超限返回 `error` 触发端侧降级；
   - **整段接口 `POST /internal/ai/transcribe`**：将整段音频一次性喂入同一流式识别通道并汇总 `final` 返回，**不依赖** `/audio/transcriptions` 兼容端点；
   - **医疗热词**：内置药名、症状、检查项热词表随会话下发（如「二甲双胍」不被误识为「二甲双瓜」），提升医学名词准确率，支持后续由管理端维护扩展；
   - **`mock` 模式**：按时间节奏模拟 `partial → final` 事件与整段文本，保证离线开发、测试与演示可复现，标记 `provider = "mock", degraded = true`；
   - **配置解耦（修复项）**：ASR 连接参数独立于 LLM 配置，**禁止**默认复用 `LLM_BASE_URL` / `LLM_API_KEY`；未配置真实 ASR 时一律按 `mock` 处理并在响应与端侧明示降级。

### 4.4 合规、隐私与降级红线

- 小程序「用户隐私保护指引」必须声明麦克风用途及第三方语音识别处理方，文案包含「语音仅用于转换为文字，不保存于我方服务器」；
- 转写文本属健康敏感信息，日志禁止打印转写全文；接口错误信息不得回显音频内容；
- **严禁静默降级**：`degraded = true` 必须在端侧明示；生产环境上游异常时不得以 mock 文本顶替真实转写结果，mock 仅用于离线开发与演示环境。

### 4.5 方案选型说明（为何不用现成插件与 SDK）

| 候选方案 | 结论 | 原因 |
|---|---|---|
| 微信同声传译插件（WechatSI） | 不采用 | 仅企业/政府/媒体/组织主体小程序可添加，个人主体不可用；识别数据经微信通道，健康语音的隐私披露与可控性不满足本项目要求 |
| 阿里云 NLS 小程序 SDK 直连 | 不采用 | 小程序需直连 `nls-gateway` 外部域名，违反「小程序只连 backend」红线 |
| 自建流式链路（本方案） | 采用 | 全链路自有可控、统一鉴权与限流、音频不落盘；默认使用与既有百炼账号一致的实时识别服务，并保留 `mock` 离线演示 |

### 4.6 演进预留

后续如开放「AI 语音播报 / 语音对话」：优先评估一体化 Realtime 方案（如百炼 `Qwen-Omni-Realtime`、豆包端到端实时语音，内置语音轮次检测与打断能力），**不自行拼接** ASR + LLM + TTS 三件套；本期不包含 TTS 与语音对话。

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
| AI 问诊语音流式转写（主链路） | `WS /ws/app/consult/voice/stream` | 需登录（握手 JWT） | 控制帧 `start/stop/cancel` + PCM 音频二进制帧 | 事件 `ready/partial/final/done/error` |
| AI 问诊语音整段转写（兜底） | `POST /api/app/consult/voice/transcribe` | 需登录 | `multipart/form-data`: `file`（≤5MB，含 WAV）, `durationSec?`（仅作提示） | `{ text, durationSec, provider, degraded }` |

### 5.2 AI 内部服务接口（`ai-service/`）

| 能力 | 方法与路径 | 鉴权 | 请求体 | 响应体 |
|---|---|---|---|---|
| 流式语音转写 | `WS /internal/ai/transcribe/stream` | `X-Internal-Token` | 同外部控制帧 + PCM 音频帧 | `partial / final / done / error` 事件 |
| 整段语音转写（兜底） | `POST /internal/ai/transcribe` | `X-Internal-Token` | `multipart/form-data`: `file`, `language="zh"` | `{ text, language, provider, degraded }` |

### 5.3 新增环境变量清单（仅写入 `.env.example` 与配置类，严禁提交真实密钥）

| 所在服务 | 变量名 | 默认值（本地开发） | 说明 |
|---|---|---|---|
| `backend/` | `WX_MOCK_ENABLED` | `true` | 是否开启微信登录本地模拟模式 |
| `backend/` | `WX_APP_ID` | 空 | 微信小程序 AppID（关闭模拟模式时必填） |
| `backend/` | `WX_APP_SECRET` | 空 | 微信小程序 AppSecret（关闭模拟模式时必填） |
| `backend/` | `APP_AI_VOICE_STREAM_ENABLED` | `true` | 是否启用流式语音链路（关闭时语音直接走整段兜底） |
| `ai-service/` | `ASR_PROVIDER` | `mock` | 语音识别模式：`mock` / `dashscope_realtime`；独立于 `AI_PROVIDER`，禁止联动 LLM 地址 |
| `ai-service/` | `ASR_API_KEY` | 空 | 云语音识别密钥（真实模式必填，可与百炼 LLM 密钥相同） |
| `ai-service/` | `ASR_MODEL` | `fun-asr-realtime` | 流式识别模型（可切换 `qwen-audio-3.1-asr-flash-streaming`） |
| `ai-service/` | `ASR_WS_URL` | 空 | 云语音识别实时端点（留空使用官方默认，支持私有化替换） |
| `ai-service/` | `ASR_MAX_CONCURRENCY` | `8` | 单实例并行流式识别会话上限 |
| `ai-service/` | `ASR_SESSION_MAX_SECONDS` | `60` | 单次流式识别会话最长秒数 |

> 补充（非环境变量）：`backend/` 需配置 `spring.servlet.multipart.max-file-size=5MB` / `max-request-size=6MB`；小程序后台需将后端域名加入 **socket 合法域名** 才能建立 `wss` 连接。

---

## 6. 验收标准（AC）

1. **账号密码闭环**：
   - 未注册手机号通过 `06` 注册（验证码 + 8~20 位字母数字密码 + 协议勾选）成功登录，并可用该密码在 `05` 登录；已注册手机号在 `06` 注册被明确拦截。
   - 仅短信登录过的无密码账号在 `05` 密码登录收到清晰引导提示；设置页展示「设置密码」且能通过验证码设密；已设密码账号支持原密码或验证码改密，改密后旧 Token 立即失效。
   - 密码连续错误 5 次触发 15 分钟锁定；走 `07 → 08 → 09` 忘记密码流程重置后解除锁定并可用新密码登录；不同 `scene` 的验证码不可跨场景混用。
2. **微信快捷登录闭环**：
   - 微信小程序端隐藏 Apple 图标；微信登录支持模拟模式与真实 `wx.login` 模式；未绑定微信通过 `bindTicket` 绑定手机号（未注册自动建号、已注册未绑微信保留历史数据、已绑他号拒绝覆盖并引导解绑）；二次微信登录直进首页。
   - 设置页展示微信绑定状态，支持登录态下绑定与二次确认解绑。
3. **流式语音输入闭环**：
   - 首次触发麦克风展示用途说明；拒绝权限提供「去开启权限」与「改用文字输入」回退；不支持录音的环境直接提示并聚焦文字输入框。
   - 说话过程中输入框 `≤1.5s` 出现候选文本；同一句候选随识别持续被整体替换（可感知的实时纠错），句定稿后候选转为正常文本并保持可编辑；全程不自动发送。
   - 「完成」收尾 `2s` 内合并文本；「取消」丢弃本次转写并恢复进入前文本；录音 `<1s` 拦截、最长 `60s` 自动停止；输入框既有内容不被覆盖。
   - 医疗热词样例（如「二甲双胍」）不被误识；流式链路失败自动回退整段转写，再失败则 Toast 引导文字输入且内容不丢失；`mock` 离线稳定演示且 `degraded=true` 端侧明示；三端磁盘/对象存储零音频残留、日志无转写全文。
   - 小程序后台 socket 合法域名配置完成，微信真机可建立 `wss` 连接并完成一次完整流式转写。
4. **全栈构建与测试验证**：
   - `mvn -f backend/pom.xml test`、`uv --directory ai-service run pytest`、`pnpm --dir miniapp type-check` 与 `pnpm --dir miniapp build:mp-weixin` 均零报错通过，并覆盖上述核心分支的自动化单测。
