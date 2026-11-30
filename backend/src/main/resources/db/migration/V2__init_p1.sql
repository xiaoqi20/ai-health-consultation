-- ************************************************************
-- AI 健康问诊系统 · MySQL 8.4 LTS 建表迁移脚本
-- 目标文件: V2__init_p1.sql — 第二阶段 P1 数据与日常医疗服务（指标预警、用药提醒、设备、专家、医院）
-- 规范基线: InnoDB | utf8mb4_0900_ai_ci | 有符号 BIGINT AUTO_INCREMENT
-- 安全策略: 逻辑外键 + user_id 最左前缀索引 + 幂等唯一约束
-- ************************************************************
SET NAMES utf8mb4;
-- ============================================================
-- 表名: health_warning_rule (健康预警规则配置表) | 阶段: P1 | PRD: HLT-03, HLT-05
-- 说明: 由后台经医疗内容审核后配置的预警阈值、风险级别与提示文案模板，带版本号与生效时间留档。
-- ============================================================
CREATE TABLE IF NOT EXISTS `health_warning_rule` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '规则主键 ID',
  `rule_code` VARCHAR(64) NOT NULL COMMENT '规则唯一编码（如 BP_HIGH_STAGE1）',
  `metric_type` VARCHAR(32) NOT NULL COMMENT '指标类型：BLOOD_PRESSURE / HEART_RATE / BLOOD_GLUCOSE / BLOOD_OXYGEN',
  `risk_level` VARCHAR(16) NOT NULL COMMENT '风险级别：LOW / MEDIUM / HIGH',
  `condition_expr` JSON NOT NULL COMMENT '阈值条件表达式（JSON）',
  `title_template` VARCHAR(128) NOT NULL COMMENT '预警标题模板',
  `advice_template` TEXT NOT NULL COMMENT '经审核的健康提示与就医建议模板',
  `version` VARCHAR(32) NOT NULL DEFAULT 'v1.0' COMMENT '规则版本号',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED / DISABLED',
  `reviewed_by` BIGINT NULL DEFAULT NULL COMMENT '审核管理员 ID',
  `effective_at` DATETIME NULL DEFAULT NULL COMMENT '生效时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_rule_code` (`rule_code`),
  KEY `idx_metric_status` (`metric_type`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='健康预警规则配置表 - HLT-03, HLT-05';

-- ============================================================
-- 表名: health_metric_record (健康指标测量记录表) | 阶段: P1 | PRD: HLT-01, HLT-02
-- 说明: 保存用户血压（主值收缩压/副值舒张压）、心率、血糖、血氧等时序测量值，支持来源追溯与 uCharts 趋势渲染，不伪造缺失点。
-- ============================================================
CREATE TABLE IF NOT EXISTS `health_metric_record` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '记录主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `device_id` BIGINT NULL DEFAULT NULL COMMENT '来源设备 ID（手动录入可空）',
  `metric_type` VARCHAR(32) NOT NULL COMMENT '指标：BLOOD_PRESSURE / HEART_RATE / BLOOD_GLUCOSE / BLOOD_OXYGEN / WEIGHT',
  `value_primary` DECIMAL(8,2) NOT NULL COMMENT '主测量值（如收缩压 128.00 / 心率 74.00）',
  `value_secondary` DECIMAL(8,2) NULL DEFAULT NULL COMMENT '副测量值（如舒张压 82.00，单值指标可空）',
  `unit` VARCHAR(16) NOT NULL COMMENT '计量单位（mmHg / bpm / mmol/L / %）',
  `source_type` VARCHAR(24) NOT NULL COMMENT '数据来源：DEVICE_SYNC / MANUAL / SIMULATED',
  `measured_at` DATETIME NOT NULL COMMENT '实际测量时间',
  `synced_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '同步入库时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_metric_time` (`user_id`, `metric_type`, `measured_at`),
  KEY `idx_device_time` (`device_id`, `measured_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='健康指标测量记录表 - HLT-01, HLT-02';

-- ============================================================
-- 表名: health_warning_record (用户健康预警记录表) | 阶段: P1 | PRD: HLT-03
-- 说明: 当指标命中启用中的预警规则时生成，完整记录触发指标快照、规则版本、风险等级及用户已读状态。
-- ============================================================
CREATE TABLE IF NOT EXISTS `health_warning_record` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '预警主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `rule_id` BIGINT NOT NULL COMMENT '命中的预警规则 ID',
  `metric_record_id` BIGINT NULL DEFAULT NULL COMMENT '触发本次预警的指标记录 ID',
  `metric_type` VARCHAR(32) NOT NULL COMMENT '指标类型快照',
  `risk_level` VARCHAR(16) NOT NULL COMMENT '风险级别：LOW / MEDIUM / HIGH',
  `title` VARCHAR(128) NOT NULL COMMENT '预警标题',
  `detail_text` TEXT NOT NULL COMMENT '预警详情与建议文案',
  `trigger_value` VARCHAR(64) NOT NULL COMMENT '触发数值展示（如 146/94 mmHg）',
  `read_status` VARCHAR(16) NOT NULL DEFAULT 'UNREAD' COMMENT '阅读态：UNREAD 未读 / READ 已读',
  `triggered_at` DATETIME NOT NULL COMMENT '预警触发时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_triggered` (`user_id`, `triggered_at`),
  KEY `idx_user_read` (`user_id`, `read_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户健康预警记录表 - HLT-03';

-- ============================================================
-- 表名: medication_plan (用户用药计划表) | 阶段: P1 | PRD: MED-01, MED-02, MED-03, MED-04
-- 说明: 维护用户手动录入的药品、剂量、每日/每周/每月/自定义频率、服用时间数组及微信订阅消息授权态（不自动构成处方）。
-- ============================================================
CREATE TABLE IF NOT EXISTS `medication_plan` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '用药计划主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `drug_name` VARCHAR(100) NOT NULL COMMENT '药品名称',
  `dosage` VARCHAR(64) NOT NULL COMMENT '单次剂量（如 1片 / 5mg）',
  `start_date` DATE NOT NULL COMMENT '开始服用日期',
  `end_date` DATE NULL DEFAULT NULL COMMENT '结束日期（空表示长期）',
  `freq_type` VARCHAR(16) NOT NULL COMMENT '频率类型：DAILY / WEEKLY / MONTHLY / CUSTOM',
  `freq_interval` INT NOT NULL DEFAULT 1 COMMENT '周期步长（正整数，如每 2 天）',
  `freq_unit` VARCHAR(16) NOT NULL DEFAULT 'DAY' COMMENT '周期单位：DAY / WEEK / MONTH',
  `remind_times_json` JSON NOT NULL COMMENT '提醒时间列表（如 ["08:00","20:00"]）',
  `remark` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '服药备注（如 饭后半小时）',
  `remind_enabled` TINYINT NOT NULL DEFAULT 1 COMMENT '提醒总开关：1 开启 / 0 关闭',
  `wx_subscribe_status` VARCHAR(20) NOT NULL DEFAULT 'NOT_ASKED' COMMENT '微信订阅授权：NOT_ASKED / ACCEPTED / REJECTED / UNAVAILABLE',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '计划状态：ACTIVE 当前用药 / EXPIRED 已过期 / STOPPED 已停用',
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_status` (`user_id`, `deleted`, `status`, `start_date`),
  KEY `idx_remind_scan` (`deleted`, `status`, `remind_enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户用药计划表 - MED-01, MED-02, MED-03, MED-04';

-- ============================================================
-- 表名: medication_remind_log (用药提醒发送日志表) | 阶段: P1 | PRD: MED-03, NFR-05
-- 说明: 记录每次定时任务触发的用药提醒发送结果，通过 (plan_id, scheduled_date, scheduled_time) 唯一索引保证绝对幂等，不重复骚扰用户。
-- ============================================================
CREATE TABLE IF NOT EXISTS `medication_remind_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '日志主键 ID',
  `plan_id` BIGINT NOT NULL COMMENT '所属用药计划 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `scheduled_date` DATE NOT NULL COMMENT '计划提醒日期',
  `scheduled_time` VARCHAR(8) NOT NULL COMMENT '计划提醒时分（HH:mm）',
  `channel` VARCHAR(24) NOT NULL DEFAULT 'WX_SUBSCRIBE' COMMENT '通道：WX_SUBSCRIBE / IN_APP_MOCK',
  `send_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING / SENT / FAILED / SKIPPED',
  `fail_reason` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '失败或跳过原因',
  `sent_at` DATETIME NULL DEFAULT NULL COMMENT '实际发送时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_plan_slot` (`plan_id`, `scheduled_date`, `scheduled_time`),
  KEY `idx_user_date` (`user_id`, `scheduled_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用药提醒发送日志表 - MED-03, NFR-05';

-- ============================================================
-- 表名: device_catalog (兼容智能设备目录表) | 阶段: P1 | PRD: DEV-01, DEV-04
-- 说明: 维护平台兼容的血压计、血糖仪、血氧仪、智能手表等型号目录与配对指引，供添加设备搜索与分类浏览。
-- ============================================================
CREATE TABLE IF NOT EXISTS `device_catalog` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '目录主键 ID',
  `category` VARCHAR(32) NOT NULL COMMENT '类别：BLOOD_PRESSURE / GLUCOMETER / OXIMETER / SMART_WATCH / SCALE',
  `brand` VARCHAR(64) NOT NULL COMMENT '品牌名称',
  `model_name` VARCHAR(100) NOT NULL COMMENT '设备型号名称',
  `icon_url` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '设备图标地址',
  `supported_metrics_json` JSON NOT NULL COMMENT '支持采集的指标列表（JSON 数组）',
  `connect_guide` TEXT NULL DEFAULT NULL COMMENT '蓝牙配对与连接帮助说明',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED / DISABLED',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_category_status` (`category`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='兼容智能设备目录表 - DEV-01, DEV-04';

-- ============================================================
-- 表名: user_device (用户已绑定设备表) | 阶段: P1 | PRD: DEV-02, DEV-03
-- 说明: 记录用户绑定的监测设备连接状态、自定义别名与最近同步时间；删除设备时采用逻辑删除，保障历史测量数据可按策略追溯。
-- ============================================================
CREATE TABLE IF NOT EXISTS `user_device` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户设备主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `catalog_id` BIGINT NOT NULL COMMENT '关联兼容设备目录 ID',
  `device_sn` VARCHAR(64) NOT NULL COMMENT '设备唯一序列号或模拟蓝牙 MAC',
  `alias_name` VARCHAR(64) NOT NULL COMMENT '用户自定义设备名称',
  `connect_status` VARCHAR(20) NOT NULL DEFAULT 'DISCONNECTED' COMMENT '状态：DISCONNECTED / CONNECTING / CONNECTED / FAILED',
  `last_sync_at` DATETIME NULL DEFAULT NULL COMMENT '最近一次同步成功时间',
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '绑定时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_deleted` (`user_id`, `deleted`, `updated_at`),
  KEY `idx_user_sn` (`user_id`, `device_sn`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户已绑定设备表 - DEV-02, DEV-03';

-- ============================================================
-- 表名: expert_profile (在线专家资料表) | 阶段: P1 | PRD: EXP-01, EXP-02, EXP-03
-- 说明: 后台审核维护的在线专家库，支持省市、科室筛选及综合/评分/问诊量排序；默认开放文字咨询，语音/视频按开关配置。
-- ============================================================
CREATE TABLE IF NOT EXISTS `expert_profile` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '专家主键 ID',
  `name` VARCHAR(64) NOT NULL COMMENT '专家姓名',
  `avatar_url` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '专家头像',
  `title` VARCHAR(64) NOT NULL COMMENT '职称（主任医师/副主任医师等）',
  `department` VARCHAR(64) NOT NULL COMMENT '所属科室',
  `hospital_name` VARCHAR(128) NOT NULL COMMENT '执业医院名称',
  `province` VARCHAR(32) NOT NULL COMMENT '所在省份',
  `city` VARCHAR(32) NOT NULL COMMENT '所在城市',
  `rating` DECIMAL(3,2) NOT NULL DEFAULT 5.00 COMMENT '综合评分（0.00~5.00）',
  `consult_count` INT NOT NULL DEFAULT 0 COMMENT '累计问诊量',
  `specialty_tags_json` JSON NOT NULL COMMENT '擅长领域标签数组',
  `bio` TEXT NULL DEFAULT NULL COMMENT '专家履历与个人简介',
  `text_consult_points` INT NOT NULL DEFAULT 10 COMMENT '文字咨询每次消耗积分',
  `voice_enabled` TINYINT NOT NULL DEFAULT 0 COMMENT '是否开放语音咨询（P2）',
  `video_enabled` TINYINT NOT NULL DEFAULT 0 COMMENT '是否开放视频咨询（P2）',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ONLINE' COMMENT '状态：ONLINE / OFFLINE / DISABLED',
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_filter` (`deleted`, `status`, `province`, `city`, `department`),
  KEY `idx_sort_rating` (`deleted`, `status`, `rating`),
  KEY `idx_sort_count` (`deleted`, `status`, `consult_count`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='在线专家资料表 - EXP-01, EXP-02, EXP-03';

-- ============================================================
-- 表名: expert_consult_order (专家咨询会话订单表) | 阶段: P1 | PRD: EXP-03, EXP-04
-- 说明: 用户确认消耗积分后创建的专家咨询会话订单，通过 ledger_id 与权威积分账本一一绑定，扣分失败绝不创建会话。
-- ============================================================
CREATE TABLE IF NOT EXISTS `expert_consult_order` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '订单主键 ID',
  `order_no` VARCHAR(32) NOT NULL COMMENT '咨询业务单号',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `expert_id` BIGINT NOT NULL COMMENT '咨询专家 ID',
  `consult_type` VARCHAR(16) NOT NULL DEFAULT 'TEXT' COMMENT '形式：TEXT 文字 / VOICE 语音 / VIDEO 视频',
  `points_cost` INT NOT NULL COMMENT '本次消耗积分数',
  `ledger_id` BIGINT NULL DEFAULT NULL COMMENT '关联积分扣减流水 ID',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '会话状态：ACTIVE 进行中 / COMPLETED 已结束 / CANCELLED 已取消',
  `started_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '开始时间',
  `ended_at` DATETIME NULL DEFAULT NULL COMMENT '结束时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_no` (`order_no`),
  KEY `idx_user_created` (`user_id`, `created_at`),
  KEY `idx_expert_status` (`expert_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='专家咨询会话订单表 - EXP-03, EXP-04';

-- ============================================================
-- 表名: expert_consult_message (专家咨询对话消息表) | 阶段: P1 | PRD: EXP-04
-- 说明: 持久化用户与在线专家（含本地模拟专家回复）的文字/图片对话流，支持断网恢复与记录回看。
-- ============================================================
CREATE TABLE IF NOT EXISTS `expert_consult_message` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '消息主键 ID',
  `order_id` BIGINT NOT NULL COMMENT '所属专家咨询订单 ID',
  `sender_role` VARCHAR(16) NOT NULL COMMENT '发送方：USER / EXPERT / SYSTEM',
  `msg_type` VARCHAR(16) NOT NULL DEFAULT 'TEXT' COMMENT '消息类型：TEXT / IMAGE',
  `content` TEXT NOT NULL COMMENT '消息内容或图片文件 ID',
  `send_status` VARCHAR(16) NOT NULL DEFAULT 'SENT' COMMENT '发送状态：SENT / FAILED',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发送时间',
  PRIMARY KEY (`id`),
  KEY `idx_order_id` (`order_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='专家咨询对话消息表 - EXP-04';

-- ============================================================
-- 表名: hospital_info (附近医院信息表) | 阶段: P1 | PRD: EXP-05, EXP-06
-- 说明: 本地预置并由管理端维护的医院基础数据（含经纬度、电话、营业时间与预留挂号链接），支持距离计算与后续无缝替换地图服务。
-- ============================================================
CREATE TABLE IF NOT EXISTS `hospital_info` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '医院主键 ID',
  `name` VARCHAR(128) NOT NULL COMMENT '医院名称',
  `level_tag` VARCHAR(32) NOT NULL DEFAULT '' COMMENT '等级标签（如 三甲）',
  `province` VARCHAR(32) NOT NULL COMMENT '省份',
  `city` VARCHAR(32) NOT NULL COMMENT '城市',
  `address` VARCHAR(255) NOT NULL COMMENT '详细地址',
  `phone` VARCHAR(32) NOT NULL DEFAULT '' COMMENT '联系电话',
  `business_hours` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '门诊/营业时间',
  `latitude` DECIMAL(10,6) NOT NULL COMMENT '纬度（GCJ-02）',
  `longitude` DECIMAL(10,6) NOT NULL COMMENT '经度（GCJ-02）',
  `booking_url` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '第三方挂号跳转链接（P2 预留）',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED / DISABLED',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_city_status` (`city`, `status`),
  KEY `idx_geo` (`latitude`, `longitude`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='附近医院信息表 - EXP-05, EXP-06';
