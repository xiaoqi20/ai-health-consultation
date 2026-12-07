# `backend/` 开发规范（Java 17 + Spring Boot 4 + MyBatis-Plus + Spring Security 7）

操作 `backend/` 目录下任何代码时，必须同时遵守根目录 [../AGENTS.md](../AGENTS.md) 与本规范。

---

## 1. 精确技术栈与依赖红线

- **运行与构建**：`Java 17`、`Spring Boot 4.0.x`、`Maven 3.9`。
- **持久层（严格防冲突）**：`MyBatis-Plus 3.5.13+`
  - 使用 `mybatis-plus-bom` 管理版本，引入 `mybatis-plus-spring-boot4-starter` 与 `mybatis-plus-jsqlparser`。
  - **绝对禁止**重复引入 `mybatis-spring-boot-starter`、`MyBatis` 或 `mybatis-spring`，防止与 Boot 4 自动配置冲突。
- **Jackson 3 迁移坑（极易写错）**：Spring Boot 4 使用 Jackson 3，包路径已迁移为 `tools.jackson.*`（如 `tools.jackson.databind.ObjectMapper`），编写自定义序列化器或 JSON 处理时**切勿盲目照搬旧版** `com.fasterxml.jackson.*`。
- **数据库迁移**：使用 **Flyway**，所有 DDL 与初始种子数据必须写在 `src/main/resources/db/migration/V{版本号}__{描述}.sql`（如 `V1__init_schema.sql`）。禁止手工改库或绕过 Flyway 建表。
- **Spring Boot 4 测试约定**：Boot 4 采用模块化测试 Starter（如 `spring-boot-starter-webmvc-test`），切片注解迁至 `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest` 等新包名；Mock Bean 统一使用 `@MockitoBean` 替代已废弃的 `@MockBean`。
- **MySQL 8.4 主键约定**：自增主键统一使用有符号 `BIGINT AUTO_INCREMENT`（与实体 `Long` 及 MyBatis-Plus 默认策略对齐）。

---

## 2. 标准目录结构与分层铁律

- **标准目录与按业务域分包（Modular Monolith）**：
  ```text
  backend/
  ├── pom.xml
  ├── uploads/                                  # 本地上传文件目录（已 .gitignore，仅鉴权接口访问）
  └── src/
      ├── main/
      │   ├── java/com/aihealth/
      │   │   ├── AiHealthApplication.java      # 启动类
      │   │   ├── common/                       # Result<T>、BusinessException、全局异常处理、脱敏、分页
      │   │   ├── config/                       # MyBatisPlusConfig、MetaObjectHandler、RestClientConfig、CORS
      │   │   ├── security/                     # SecurityConfig(Lambda DSL)、JwtTokenProvider、JwtFilter、当前用户工具
      │   │   └── module/                       # 按业务域分包（禁止跨模块直调对方 Mapper）
      │   │       ├── auth/                     # 登录、模拟短信验证码、管理端登录（P0）
      │   │       ├── dashboard/                # 管理端工作台汇总统计（Phase 5）
      │   │       ├── profile/                  # 健康档案：基本信息、过敏史、慢病史、家族病史（P0）
      │   │       ├── library/                  # 健康资料库与附件鉴权上传/下载（P0）
      │   │       ├── consult/                  # AI 问诊会话持久化 + RestClient 代理调用 ai-service（P0）
      │   │       ├── knowledge/                # 管理端 RAG 知识库文档管理与索引同步（P0）
      │   │       ├── health/                   # 实时数据、历史记录、健康预警（P1）
      │   │       ├── medication/               # 用药计划与 @Scheduled 提醒（P1）
      │   │       ├── device/                   # 模拟智能监测设备（P1）
      │   │       ├── expert/                   # 在线专家咨询与附近医院（P1）
      │   │       ├── subscription/             # 订阅状态与 300 积分账本（P2）
      │   │       └── feedback/                 # 意见反馈与每日药物小常识（P0/P2）
      │   │           # 每域内部统一子包：
      │   │           # controller/ (AppXxxController -> /api/app/**, AdminXxxController -> /api/admin/**)
      │   │           # service/ (+ impl/) | mapper/ | entity/ | dto/ | vo/
      │   └── resources/
      │       ├── application.yml               # 公共配置 + 读取 .env 变量
      │       ├── db/migration/                 # Flyway 迁移脚本（V1__init_p0.sql ...）
      │       └── mapper/                       # 复杂自定义 SQL XML（按模块存放）
      └── test/java/com/aihealth/               # 单元测试与集成测试
  ```
- **强制约定**：
  1. **构造器注入**：所有 Service / Controller 一律使用构造器注入（推荐配合 Lombok `@RequiredArgsConstructor`），禁止字段 `@Autowired`。
  2. **Entity 与 DTO/VO 严格隔离**：`Controller` 接收参数必须用 `DTO` 并加 `@Valid`（Jakarta Validation）；返回值必须封装为 `Result<VO>`，**严禁直接将 `@TableName` Entity 暴露给接口**。
  3. **Controller 保持薄层**：Controller 只做参数校验、读取当前登录用户 ID、调用 Service 和封装响应，严禁写业务逻辑或跨模块直调 Mapper。
  4. **中文文档与代码注释规范**：
     - 类顶部统一带中文 Javadoc（含 `@author xiaoqi`、`@date YYYY-MM-DD`）；
     - `Controller`、`Service`、`ServiceImpl`（含所有公开与私有辅助方法）、定时任务、`Entity` 静态工厂及 `Enum` 辅助方法均需补全中文 Javadoc（功能摘要 + `@param` + `@return` + `@author` + `@date`）；
     - 所有 Java `record` VO 必须在类 Javadoc 中用 `@param <字段名> <中文业务说明>` 逐项写清全部字段注释，静态 `from(...)` 方法同步补全 Javadoc；`DTO`、`Entity` 及类常量需配 `/** ... */` 中文注释；
     - `ServiceImpl` 中多步骤核心流程使用 `// 1、...`、`// 2、...` 分步中文注释；所有注释仅写业务作用，不出现数据库表名与字段名。

### 现有核心入口速查索引（按需定位，免全局扫描）

> 修改单业务域接口时，只定位并读取目标 `module/<domain>/` 下相关类及必要公共基类，不扫描其他业务域与 `target/` 目录；新增业务域或核心基础设施后同步补充此表。
>
> 管理端默认管理员由 `V8__seed_default_admins.sql` 初始化（`SUPER_ADMIN` / `CONTENT_ADMIN`），本地联调账号密码见 [docs/dev/04-开发日志与决策记录.md](../docs/dev/04-开发日志与决策记录.md)，正式部署前必须重置默认密码。

| 类别 | 精确路径（相对于 `backend/`，Java 类位于 `src/main/java/com/aihealth/`） |
|---|---|
| 启动与配置 | `AiHealthApplication.java`、`src/main/resources/application.yml`、`config/{AppProperties,AsyncTaskConfig,MyBatisPlusConfig,RedisCacheConfig,CorsConfig,OpenApiConfig,RestClientConfig}.java` |
| 统一响应与异常 | `common/result/{Result,ErrorCode,PageVO}.java`、`common/exception/{BusinessException,GlobalExceptionHandler}.java` |
| 热点缓存基础设施 | `common/cache/{HotspotCacheEvictHandler,HotspotRedisClient,HotspotCacheEvictSubscriber}.java` |
| 安全与鉴权 | `security/{SecurityConfig,JwtTokenProvider,JwtAuthenticationFilter,SecurityUserContext,TokenBlacklistStore}.java` |
| 文件与工具 | `module/library/service/LocalFileStorageService.java`、`common/oss/AliyunOssService.java`、`common/util/{PhoneMaskUtil,BeanCopyUtil,DateTimeUtil}.java` |
| 业务域 `auth` | `module/auth/controller/{AppAuthController,AppUserController,AdminAuthController,AdminAccountController}.java`（含 `service/{AuthService,UserService,AdminAuthService,AdminAccountService}`、`entity/{SysUser,SysAdmin}`、`enums/{AdminRoleCode,AdminAccountStatus}`、`mapper/`、`dto/{AdminLoginDTO,UpdateAdminProfileDTO,ChangeAdminPasswordDTO,CreateAdminAccountDTO,UpdateAdminAccountDTO,ResetAdminPasswordDTO}.java`、`vo/{LoginVO,AdminLoginVO,AdminProfileVO,AdminAccountVO}.java` 等） |
| 业务域 `profile` | `module/profile/controller/AppHealthProfileController.java`（含对应 `service/`、`mapper/`、`entity/`、`dto/`、`vo/`） |
| 业务域 `library` | `module/library/controller/AppHealthLibraryController.java`（含对应 `service/`、`mapper/`、`entity/`、`dto/`、`vo/`） |
| 业务域 `consult` | `module/consult/controller/{AppConsultController,AdminDailyTipController}.java`（含 `client/AiConsultGatewayClient.java`、`service/DailyHealthTipCache.java` 及对应 `service/`、`mapper/`、`entity/`、`enums/`、`dto/`、`vo/`） |
| 业务域 `knowledge` | `module/knowledge/controller/AdminKnowledgeDocController.java`（含 `client/AiKnowledgeGatewayClient.java`、`service/{KnowledgeDocService,KnowledgeFileStorageService}`、`mapper/`、`entity/`、`enums/`、`dto/`、`vo/`） |
| 业务域 `health` | `module/health/controller/{AppHealthController,AdminWarningRuleController}.java`（含 `service/{WarningRuleCache,ParsedWarningCondition}.java`、`enums/` 及对应 `service/`、`mapper/`、`entity/`、`dto/`、`vo/`） |
| 业务域 `medication` | `module/medication/controller/AppMedicationController.java`（含 `enums/`、`MedicationReminderScheduler.java` 及对应 `service/`、`mapper/`、`entity/`、`dto/`、`vo/`） |
| 业务域 `device` | `module/device/controller/AppDeviceController.java`（含 `enums/` 及对应 `service/`、`mapper/`、`entity/`、`dto/`、`vo/`） |
| 业务域 `expert` | `module/expert/controller/{AppExpertController,AppHospitalController,AdminExpertController,AdminHospitalController}.java`（含 `enums/{ExpertStatus,HospitalStatus,...}` 及对应 `service/`、`mapper/`、`entity/`、`dto/`、`vo/`） |
| 业务域 `subscription` | `module/subscription/controller/{AppSubscriptionController,AppPointsController}.java`（含对应 `service/`、`mapper/`、`entity/`、`dto/`、`vo/`） |
| 业务域 `feedback` | `module/feedback/controller/{AppFeedbackController,AdminFeedbackController}.java`（含 `enums/FeedbackStatus`、`service/{FeedbackService,AdminFeedbackService}`、`mapper/UserFeedbackMapper`、`entity/UserFeedback`、`dto/{CreateFeedbackDTO,HandleFeedbackDTO}`、`vo/{FeedbackFileVO,UserFeedbackVO,AdminFeedbackVO}`） |
| 业务域 `dashboard` | `module/dashboard/controller/AdminDashboardController.java`、`service/{DashboardService,impl/DashboardServiceImpl}.java`、`mapper/DashboardStatMapper.java`、`vo/DashboardOverviewVO.java` |
| Flyway 迁移脚本 | `src/main/resources/db/migration/{V1__init_p0,V2__init_p1,V3__init_p2,V4__seed_health_warning_rules,V5__seed_device_catalog,V6__seed_xiaomi_band_9_pro,V7__seed_experts_and_hospitals,V8__seed_default_admins,V9__seed_daily_health_tips,V10__update_expert_avatars,V11__default_ai_read_authorized_false}.sql` |

---

## 3. Spring Security 7 + JWT 规范

- 必须使用 Lambda DSL 配置 `SecurityFilterChain`（`SessionCreationPolicy.STATELESS`、`csrf.disable()`）及 `@EnableMethodSecurity`；**禁止**使用已移除的 `WebSecurityConfigurerAdapter` 或旧版 `@EnableGlobalMethodSecurity`。
- **双端角色隔离**：
  - 小程序端接口统一前缀 `/api/app/**`（鉴权角色 `ROLE_USER`）。
  - SmartAdmin 管理端接口统一前缀 `/api/admin/**`（鉴权角色 `ROLE_ADMIN`），响应体保持 `{ code, msg, data }` 统一结构，不启用 SmartAdmin 默认国密加解密。
- **数据越权防护**：凡涉及健康档案、资料库、用药、设备、AI 对话历史的读写接口，Service 层必须以 JWT 解析出的 `currentUserId` 作为强制条件（禁止仅凭前端传入的 `userId` 或记录 `id` 直接查删）。
- **本地模拟验证码**：手机号短信验证码优先存于 Redis（通过 Lua 原子脚本保障 **5 分钟 TTL**、**60 秒发送冷却** 与 **错误次数限制**），Redis 不可用或未开启时自动降级本机内存（`ConcurrentHashMap`）；不得写死万能验证码且不得把验证码或明文手机号打入生产级持久化日志。

---

## 4. 文件上传、定时任务与跨服务调用

- **文件存储**：本地存于 `backend/uploads/`（已在 `.gitignore` 中忽略）；限制单文件 `<= 10MB`，校验真实扩展名与 MIME 白名单（仅允许 `PDF`、`JPG`、`PNG`），生成 UUID 存储名防止路径穿越；通过受 JWT 保护的下载接口按归属权读取，禁止开放静态目录裸访问。
- **AI 服务调用**：使用 Spring Boot `RestClient` 调用 `AI_SERVICE_URL`（默认 `http://127.0.0.1:8000`），请求头固定携带 `X-Internal-Token: ${AI_INTERNAL_TOKEN}`，配置合理连接与读取超时（如 30s）及失败降级提示。**严禁**在 Java 层编写向量检索、文档切片或大模型直连逻辑。
- **定时任务**：使用 `@Scheduled` 执行用药提醒扫描等单机任务，保持幂等性。

---

## 5. Skill 协同与冲突覆盖

- **适用 Skills**：本端协同参考 `java-springboot`、`spring-boot-testing`、`mysql`。
- **冲突覆盖（本文件优先）**：
  - 统一响应体使用项目 `Result<T>`（`{ code, msg, data }`），**忽略** `java-springboot` 中的 RFC 7807 `ProblemDetail` 建议。
  - 持久层统一使用 **MyBatis-Plus 3.5.x + Flyway + 本地 MySQL 8.4**，**忽略** Skill 中的 Spring Data JPA（`JpaRepository`、`@DataJpaTest`）、PostgreSQL、Kafka/AMQP 及 PlanetScale 云托管建议。

---

## 6. 验证命令

- 每次改动 Java 代码或 SQL 迁移后，在根目录执行：`mvn -f backend/pom.xml test`（或至少 `mvn -f backend/pom.xml compile`）。
