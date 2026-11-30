-- ************************************************************
-- AI 健康问诊系统 · MySQL 8.4 LTS 建表迁移脚本
-- 目标文件: V3__init_p2.sql — 第三阶段 P2 商业化与扩展（订阅会员、300 积分账本、意见反馈）
-- 规范基线: InnoDB | utf8mb4_0900_ai_ci | 有符号 BIGINT AUTO_INCREMENT
-- 安全策略: 逻辑外键 + user_id 最左前缀索引 + 幂等唯一约束
-- ************************************************************
SET NAMES utf8mb4;
-- ============================================================
-- 表名: subscription_plan (订阅会员方案表) | 阶段: P2 | PRD: SUB-01
-- 说明: 配置会员价格、周期与权益说明；连续包月方案统一强约束为每月赠送 300 积分（严禁旧版 200 积分口径）。
-- ============================================================
CREATE TABLE IF NOT EXISTS `subscription_plan` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '方案主键 ID',
  `plan_code` VARCHAR(32) NOT NULL COMMENT '方案编码（如 MONTHLY_VIP_300）',
  `plan_name` VARCHAR(64) NOT NULL COMMENT '方案名称（如 连续包月会员）',
  `price_amount` DECIMAL(10,2) NOT NULL COMMENT '价格（元，如 19.90）',
  `duration_days` INT NOT NULL DEFAULT 30 COMMENT '有效天数（月度 30 天）',
  `monthly_points_grant` INT NOT NULL DEFAULT 300 COMMENT '每月赠送积分（统一 300 积分）',
  `auto_renew` TINYINT NOT NULL DEFAULT 1 COMMENT '是否连续订阅：1 是 / 0 否',
  `benefits_json` JSON NOT NULL COMMENT '权益列表文案（JSON 数组）',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED / DISABLED',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_plan_code` (`plan_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='订阅会员方案表 - SUB-01';

-- ============================================================
-- 表名: user_subscription (用户订阅订单表) | 阶段: P2 | PRD: SUB-01, SUB-03
-- 说明: 记录用户开通订阅的支付回执、有效期与续费/取消态，支持恢复购买核验，支付成功后同步向 points_ledger 发放 300 积分。
-- ============================================================
CREATE TABLE IF NOT EXISTS `user_subscription` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '订阅记录主键 ID',
  `sub_no` VARCHAR(32) NOT NULL COMMENT '订阅单号',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `plan_id` BIGINT NOT NULL COMMENT '订阅方案 ID',
  `pay_amount` DECIMAL(10,2) NOT NULL COMMENT '实付金额（元）',
  `pay_channel` VARCHAR(24) NOT NULL DEFAULT 'MOCK_PAY' COMMENT '支付渠道：MOCK_PAY / WECHAT_PAY',
  `pay_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '支付态：PENDING / PAID / CANCELLED / REFUNDED',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '权益态：ACTIVE 生效中 / EXPIRED 已过期 / CANCELLED 已取消',
  `start_at` DATETIME NULL DEFAULT NULL COMMENT '权益生效时间',
  `expire_at` DATETIME NULL DEFAULT NULL COMMENT '权益到期时间',
  `paid_at` DATETIME NULL DEFAULT NULL COMMENT '支付确认时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sub_no` (`sub_no`),
  KEY `idx_user_status_expire` (`user_id`, `status`, `expire_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户订阅订单表 - SUB-01, SUB-03';

-- ============================================================
-- 表名: points_ledger (权威积分流水账本表) | 阶段: P2 | PRD: SUB-02, EXP-03
-- 说明: 所有积分发放（每月 300 积分）、专家咨询扣减、退款与过期均由本表作为唯一权威账本，凭 idempotency_key 防重复提交重复扣分。
-- ============================================================
CREATE TABLE IF NOT EXISTS `points_ledger` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '流水主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `change_type` VARCHAR(24) NOT NULL COMMENT '变动类型：SUB_GRANT / EXPERT_CONSUME / EXPERT_REFUND / ADMIN_ADJUST / EXPIRE',
  `points_delta` INT NOT NULL COMMENT '变动积分值（发放为正，如 +300；扣减为负，如 -10）',
  `balance_after` INT NOT NULL COMMENT '本次变动后的结余积分',
  `biz_type` VARCHAR(24) NOT NULL COMMENT '关联业务：SUBSCRIPTION / EXPERT_CONSULT / ADMIN',
  `biz_id` BIGINT NULL DEFAULT NULL COMMENT '关联业务记录 ID（如 user_subscription.id）',
  `idempotency_key` VARCHAR(64) NOT NULL COMMENT '全局幂等键（防重复扣分/重复发分）',
  `remark` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '流水摘要说明',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_idempotency_key` (`idempotency_key`),
  KEY `idx_user_created` (`user_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='权威积分流水账本表 - SUB-02, EXP-03';

-- ============================================================
-- 表名: user_feedback (用户意见反馈表) | 阶段: P2 | PRD: FBK-01
-- 说明: 承接用户提交的文本建议与故障反馈，关联图片通过 health_file（biz_type=FEEDBACK, biz_id=feedback.id）鉴权管理，支持后台处理回复。
-- ============================================================
CREATE TABLE IF NOT EXISTS `user_feedback` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '反馈主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '反馈提交用户 ID',
  `content` TEXT NOT NULL COMMENT '反馈正文内容',
  `contact` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '可选联系方式',
  `status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '处理状态：PENDING 待处理 / PROCESSING 处理中 / RESOLVED 已处理',
  `admin_reply` TEXT NULL DEFAULT NULL COMMENT '管理员处理回复',
  `handled_by` BIGINT NULL DEFAULT NULL COMMENT '处理管理员 ID',
  `handled_at` DATETIME NULL DEFAULT NULL COMMENT '处理完成时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_created` (`user_id`, `created_at`),
  KEY `idx_status_created` (`status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户意见反馈表 - FBK-01';
-- 初始订阅方案种子数据（强制统一每月赠送 300 积分口径）
INSERT INTO `subscription_plan` (`plan_code`, `plan_name`, `price_amount`, `duration_days`, `monthly_points_grant`, `auto_renew`, `benefits_json`, `status`)
VALUES (
  'MONTHLY_VIP_300',
  '连续包月会员',
  19.90,
  30,
  300,
  1,
  JSON_ARRAY('每月赠送 300 积分', '优先 AI 健康问答体验', '健康资料库云端归档管理'),
  'ENABLED'
) ON DUPLICATE KEY UPDATE `monthly_points_grant` = 300;
