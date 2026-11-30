-- ************************************************************
-- AI 健康问诊系统 · MySQL 8.4 LTS 建表迁移脚本
-- 目标文件: V1__init_p0.sql — 第一阶段 P0 核心链路（账号、档案、资料库、AI问诊、RAG知识库）
-- 规范基线: InnoDB | utf8mb4_0900_ai_ci | 有符号 BIGINT AUTO_INCREMENT
-- 安全策略: 逻辑外键 + user_id 最左前缀索引 + 幂等唯一约束
-- ************************************************************
SET NAMES utf8mb4;
-- ============================================================
-- 表名: sys_user (患者用户表) | 阶段: P0 | PRD: ACC-01/02/05/06/07
-- 说明: 患者端核心账户表。首版以手机号验证码登录为主，密码哈希与微信 OpenID 预留 P2 扩展；points_balance 为账本快照余额，须与 points_ledger 同事务更新。
-- ============================================================
CREATE TABLE IF NOT EXISTS `sys_user` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户主键 ID',
  `phone` VARCHAR(20) NOT NULL COMMENT '手机号（唯一登录标识，日志须脱敏）',
  `password_hash` VARCHAR(128) NULL DEFAULT NULL COMMENT 'BCrypt 密码哈希（P2 密码登录预留）',
  `wx_openid` VARCHAR(64) NULL DEFAULT NULL COMMENT '微信小程序 OpenID（P2 快捷登录预留）',
  `nickname` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '用户昵称',
  `avatar_url` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '用户头像地址或文件鉴权路径',
  `member_status` VARCHAR(16) NOT NULL DEFAULT 'FREE' COMMENT '会员状态：FREE 免费 / VIP 会员',
  `member_expire_at` DATETIME NULL DEFAULT NULL COMMENT '当前会员到期时间',
  `points_balance` INT NOT NULL DEFAULT 0 COMMENT '当前可用积分余额（权威账本快照）',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '账号状态：ACTIVE 正常 / DISABLED 禁用',
  `last_login_at` DATETIME NULL DEFAULT NULL COMMENT '最近登录时间',
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删 / 1 已删',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_phone` (`phone`),
  UNIQUE KEY `uk_wx_openid` (`wx_openid`),
  KEY `idx_status_created` (`deleted`, `status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='患者用户表 - ACC-01/02/05/06/07';

-- ============================================================
-- 表名: user_agreement_log (用户协议同意留痕表) | 阶段: P0 | PRD: ACC-04
-- 说明: 记录用户主动勾选同意服务条款、隐私政策及儿童个人信息保护政策的时间与版本号，只增不改，满足合规追溯。
-- ============================================================
CREATE TABLE IF NOT EXISTS `user_agreement_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `agreement_type` VARCHAR(32) NOT NULL COMMENT '协议类型：TERMS / PRIVACY / CHILDREN_PRIVACY',
  `agreement_version` VARCHAR(32) NOT NULL COMMENT '协议版本号（如 v1.0）',
  `agreed_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '同意时间',
  `client_ip` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '客户端 IP',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_type_ver` (`user_id`, `agreement_type`, `agreement_version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户协议同意留痕表 - ACC-04';

-- ============================================================
-- 表名: sys_admin (后台管理员表) | 阶段: P0 | PRD: 管理端基础支撑
-- 说明: SmartAdmin 精简版后台账号表，复用同一套 Spring Security + JWT，鉴权角色 ROLE_ADMIN。
-- ============================================================
CREATE TABLE IF NOT EXISTS `sys_admin` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '管理员主键 ID',
  `username` VARCHAR(64) NOT NULL COMMENT '后台登录账号',
  `password_hash` VARCHAR(128) NOT NULL COMMENT 'BCrypt 密码哈希',
  `real_name` VARCHAR(64) NOT NULL COMMENT '管理员姓名',
  `role_code` VARCHAR(32) NOT NULL DEFAULT 'CONTENT_ADMIN' COMMENT '角色：SUPER_ADMIN / CONTENT_ADMIN',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE 正常 / DISABLED 禁用',
  `last_login_at` DATETIME NULL DEFAULT NULL COMMENT '最近登录时间',
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='后台管理员表 - 管理端基础支撑';

-- ============================================================
-- 表名: health_profile (健康档案基本信息表) | 阶段: P0 | PRD: ARC-01, ARC-02, ARC-05
-- 说明: 与 sys_user 为 1:1 关系，存储用户主动录入的基础生理参数与 AI 读取本人档案的隐私授权开关。严禁预填原型虚假示例数据。
-- ============================================================
CREATE TABLE IF NOT EXISTS `health_profile` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID（1:1 唯一）',
  `real_name` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '姓名（用户主动录入）',
  `gender` VARCHAR(16) NOT NULL DEFAULT 'UNKNOWN' COMMENT '性别：UNKNOWN / MALE / FEMALE',
  `blood_type` VARCHAR(16) NOT NULL DEFAULT 'UNKNOWN' COMMENT '血型：UNKNOWN / A / B / AB / O',
  `height_cm` DECIMAL(5,1) NULL DEFAULT NULL COMMENT '身高（cm）',
  `weight_kg` DECIMAL(5,1) NULL DEFAULT NULL COMMENT '体重（kg）',
  `ai_read_authorized` TINYINT NOT NULL DEFAULT 1 COMMENT '是否授权 AI 问答读取本人档案：1 是 / 0 否',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='健康档案基本信息表 - ARC-01, ARC-02, ARC-05';

-- ============================================================
-- 表名: health_allergy (过敏史标签表) | 阶段: P0 | PRD: ARC-03
-- 说明: 维护用户过敏原标签，联合唯一索引防止同一用户重复添加同一过敏原。
-- ============================================================
CREATE TABLE IF NOT EXISTS `health_allergy` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `allergen_name` VARCHAR(64) NOT NULL COMMENT '过敏原名称（如 青霉素、花粉）',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_allergen` (`user_id`, `allergen_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='过敏史标签表 - ARC-03';

-- ============================================================
-- 表名: health_chronic_disease (慢性病史表) | 阶段: P0 | PRD: ARC-03
-- 说明: 维护用户的慢性病名称与确诊年份，支持新增、编辑、删除二次确认。
-- ============================================================
CREATE TABLE IF NOT EXISTS `health_chronic_disease` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `disease_name` VARCHAR(100) NOT NULL COMMENT '慢性病名称',
  `diagnosed_year` SMALLINT NOT NULL COMMENT '确诊年份（如 2022）',
  `remark` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '补充备注',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_year` (`user_id`, `diagnosed_year`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='慢性病史表 - ARC-03';

-- ============================================================
-- 表名: health_family_history (家族病史表) | 阶段: P0 | PRD: ARC-01, ARC-04
-- 说明: 按家庭成员关系记录遗传或家族病史（仅本人管理，不涉及跨账户共享）。
-- ============================================================
CREATE TABLE IF NOT EXISTS `health_family_history` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `relation` VARCHAR(32) NOT NULL COMMENT '家庭成员关系：FATHER / MOTHER / SIBLING / GRANDPARENT / OTHER',
  `disease_name` VARCHAR(100) NOT NULL COMMENT '家族病史名称',
  `note` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '备注说明',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_relation` (`user_id`, `relation`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='家族病史表 - ARC-01, ARC-04';

-- ============================================================
-- 表名: health_doc (健康资料库记录表) | 阶段: P0 | PRD: DOC-01, DOC-02, DOC-04, DOC-05
-- 说明: 存储用户归档的病历、检查报告、检验单元信息；明确区分元信息与 OCR 解析文本，OCR 结果不作为医疗确认结论。
-- ============================================================
CREATE TABLE IF NOT EXISTS `health_doc` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '资料主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '资料所有者用户 ID',
  `title` VARCHAR(128) NOT NULL COMMENT '资料标题（支持关键词检索）',
  `doc_type` VARCHAR(32) NOT NULL COMMENT '类型：OUTPATIENT / INPATIENT / EXAM_REPORT / LAB_REPORT / PRESCRIPTION / OTHER',
  `visit_date` DATE NOT NULL COMMENT '就诊/检查日期（不可默认原型演示日期）',
  `remark` VARCHAR(500) NOT NULL DEFAULT '' COMMENT '备注说明',
  `ocr_status` VARCHAR(16) NOT NULL DEFAULT 'NONE' COMMENT '解析状态：NONE / PENDING / SUCCESS / FAILED',
  `ocr_text` MEDIUMTEXT NULL DEFAULT NULL COMMENT '可选提取正文（仅辅助参考，非医疗确诊）',
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_type_date` (`user_id`, `deleted`, `doc_type`, `visit_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='健康资料库记录表 - DOC-01, DOC-02, DOC-04, DOC-05';

-- ============================================================
-- 表名: health_file (鉴权附件元数据表) | 阶段: P0 | PRD: DOC-03, DOC-04, AI-04, FBK-01
-- 说明: 统一管理本地 backend/uploads/ 下的 PDF/JPG/PNG（≤10MB）文件元信息。采用 UUID storage_key 防路径穿越，严格通过 JWT 鉴权接口按 user_id 校验下载。
-- ============================================================
CREATE TABLE IF NOT EXISTS `health_file` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '文件主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '文件上传者/归属用户 ID',
  `doc_id` BIGINT NULL DEFAULT NULL COMMENT '所属健康资料 ID（资料库附件时填充）',
  `biz_type` VARCHAR(32) NOT NULL COMMENT '业务归属：HEALTH_DOC / CONSULT_TEMP / FEEDBACK / AVATAR',
  `biz_id` BIGINT NULL DEFAULT NULL COMMENT '通用业务记录 ID（如 feedback.id）',
  `original_name` VARCHAR(255) NOT NULL COMMENT '原始文件名',
  `storage_key` VARCHAR(255) NOT NULL COMMENT '磁盘相对存储路径（UUID 命名，位于 uploads/）',
  `file_ext` VARCHAR(16) NOT NULL COMMENT '白名单扩展名：pdf / jpg / png',
  `mime_type` VARCHAR(64) NOT NULL COMMENT '真实 MIME 类型',
  `file_size` BIGINT NOT NULL COMMENT '文件大小（字节，上限 10485760）',
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_storage_key` (`storage_key`),
  KEY `idx_user_doc` (`user_id`, `doc_id`, `deleted`),
  KEY `idx_biz` (`biz_type`, `biz_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='鉴权附件元数据表 - DOC-03, DOC-04, AI-04, FBK-01';

-- ============================================================
-- 表名: consult_session (AI 问诊会话表) | 阶段: P0 | PRD: AI-01, AI-02, HLT-04
-- 说明: 记录用户每次 AI 健康问答或症状/病历分析会话，同时支撑“历史记录”页面回看。
-- ============================================================
CREATE TABLE IF NOT EXISTS `consult_session` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '会话主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `title` VARCHAR(128) NOT NULL COMMENT '会话标题（首条问题摘要）',
  `session_type` VARCHAR(32) NOT NULL DEFAULT 'GENERAL_QA' COMMENT '类型：GENERAL_QA / SYMPTOM_ANALYSIS / RECORD_ANALYSIS',
  `last_message_preview` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '末条消息摘要',
  `message_count` INT NOT NULL DEFAULT 0 COMMENT '消息条数',
  `last_active_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最近活跃时间',
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_active` (`user_id`, `deleted`, `last_active_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 问诊会话表 - AI-01, AI-02, HLT-04';

-- ============================================================
-- 表名: consult_message (AI 问诊消息明细表) | 阶段: P0 | PRD: AI-02, AI-03, AI-05
-- 说明: 按顺序保存用户提问与 AI 结构化答复。summary_card_json 保存参考要点、引用溯源、就医入口与紧急提示；严格不含伪造确诊概率。
-- ============================================================
CREATE TABLE IF NOT EXISTS `consult_message` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '消息主键 ID',
  `session_id` BIGINT NOT NULL COMMENT '所属问诊会话 ID',
  `user_id` BIGINT NOT NULL COMMENT '冗余用户 ID（强归属隔离）',
  `role` VARCHAR(16) NOT NULL COMMENT '角色：USER 用户 / ASSISTANT AI 助手',
  `content` TEXT NOT NULL COMMENT '文本消息正文',
  `summary_card_json` JSON NULL DEFAULT NULL COMMENT '结构化参考卡片（focusPoints/references/nextStepActions/urgentNotice）',
  `disclaimer` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '医疗免责声明文案快照',
  `status` VARCHAR(16) NOT NULL DEFAULT 'SUCCESS' COMMENT '状态：PENDING / SUCCESS / FAILED / TIMEOUT',
  `ai_provider` VARCHAR(32) NOT NULL DEFAULT '' COMMENT '模型提供方：mock / openai 等（内部追溯）',
  `latency_ms` INT NULL DEFAULT NULL COMMENT 'AI 响应耗时（毫秒）',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发送/生成时间',
  PRIMARY KEY (`id`),
  KEY `idx_session_id` (`session_id`, `id`),
  KEY `idx_user_created` (`user_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 问诊消息明细表 - AI-02, AI-03, AI-05';

-- ============================================================
-- 表名: consult_message_attachment (AI 提问引用资料映射表) | 阶段: P0 | PRD: AI-03, AI-04
-- 说明: N:M 桥接表，精确记录单次 AI 提问引用了哪些健康资料库记录或临时上传附件，确保“输入可确认、结果可溯源”。
-- ============================================================
CREATE TABLE IF NOT EXISTS `consult_message_attachment` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
  `message_id` BIGINT NOT NULL COMMENT '关联的用户提问消息 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `attach_type` VARCHAR(24) NOT NULL COMMENT '来源：LIBRARY_DOC 资料库 / UPLOAD_FILE 临时附件',
  `doc_id` BIGINT NULL DEFAULT NULL COMMENT '关联健康资料 ID',
  `file_id` BIGINT NULL DEFAULT NULL COMMENT '关联上传文件 ID',
  `snapshot_title` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '引用时的资料/文件名称快照',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_message_id` (`message_id`),
  KEY `idx_doc_id` (`doc_id`),
  KEY `idx_file_id` (`file_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 提问引用资料映射表 - AI-03, AI-04';

-- ============================================================
-- 表名: rag_knowledge_doc (RAG 医学知识库文档表) | 阶段: P0 | PRD: 6.1 内容审校 + RAG
-- 说明: 管理端上传的医学科普/指南/药品文档元数据、审核版本号及 Milvus 向量入库状态。其主键 id 直接作为 Milvus Chunk 的 doc_id。
-- ============================================================
CREATE TABLE IF NOT EXISTS `rag_knowledge_doc` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '知识文档主键 ID（映射 Milvus doc_id）',
  `title` VARCHAR(200) NOT NULL COMMENT '文档标题',
  `category` VARCHAR(64) NOT NULL COMMENT '医学分类（内科/慢病/用药安全/急诊提示）',
  `source` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '权威出处/参考指南',
  `version` VARCHAR(32) NOT NULL DEFAULT 'v1.0' COMMENT '内容版本号',
  `file_name` VARCHAR(255) NOT NULL COMMENT '原始文档名',
  `storage_key` VARCHAR(255) NOT NULL COMMENT '本地存储路径（pdf/txt/md）',
  `file_ext` VARCHAR(16) NOT NULL COMMENT '文件格式：pdf / txt / md',
  `chunk_count` INT NOT NULL DEFAULT 0 COMMENT 'Milvus 切片总数',
  `index_status` VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT '向量状态：PENDING / INDEXING / INDEXED / FAILED',
  `error_msg` VARCHAR(500) NOT NULL DEFAULT '' COMMENT '入库失败原因',
  `review_status` VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT '审校状态：DRAFT / APPROVED / ARCHIVED',
  `reviewer_id` BIGINT NULL DEFAULT NULL COMMENT '内容审核人 ID',
  `effective_at` DATETIME NULL DEFAULT NULL COMMENT '生效时间',
  `created_by` BIGINT NOT NULL COMMENT '上传管理员 ID',
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_storage_key` (`storage_key`),
  KEY `idx_cat_status` (`deleted`, `category`, `index_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='RAG 医学知识库文档表 - 6.1 内容审校 + RAG';

-- ============================================================
-- 表名: daily_health_tip (每日小常识与推荐提问表) | 阶段: P0 | PRD: AI-01 + 管理端运营
-- 说明: 承载问一问首页的“每日药物小常识”卡片与“常见推荐提问”列表，由后台统一审核上架，过期或禁用项不下发。
-- ============================================================
CREATE TABLE IF NOT EXISTS `daily_health_tip` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
  `tip_type` VARCHAR(24) NOT NULL COMMENT '类型：DAILY_TIP 每日小常识 / QUICK_PROMPT 推荐提问',
  `title` VARCHAR(128) NOT NULL COMMENT '标题或推荐提问文案',
  `content` TEXT NOT NULL COMMENT '常识正文内容',
  `source` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '内容出处',
  `publish_date` DATE NULL DEFAULT NULL COMMENT '指定展示日期（每日小常识用）',
  `sort_order` INT NOT NULL DEFAULT 0 COMMENT '展示排序（越小越靠前）',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED 启用 / DISABLED 停用',
  `created_by` BIGINT NOT NULL COMMENT '维护管理员 ID',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_type_status_date` (`tip_type`, `status`, `publish_date`, `sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='每日小常识与推荐提问表 - AI-01 + 管理端运营';
