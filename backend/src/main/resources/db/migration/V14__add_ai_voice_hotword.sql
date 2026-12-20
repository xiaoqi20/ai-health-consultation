-- ============================================================
-- 语音识别医疗热词库迁移脚本 | 版本: V14
-- 说明: 新增语音热词库并迁移原硬编码同音纠错词典为初始种子数据；
--       仅新增表与幂等种子，不修改历史迁移脚本。
-- ============================================================
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `ai_voice_hotword` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '热词主键 ID',
  `term` VARCHAR(64) NOT NULL COMMENT '标准医学术语',
  `aliases_json` JSON NOT NULL COMMENT '常见误识变体词组数组（JSON 数组）',
  `category` VARCHAR(32) NOT NULL DEFAULT 'SYMPTOM' COMMENT '分类：DRUG 药品 / SYMPTOM 症状 / EXAM 检查 / DEPARTMENT 科室',
  `weight` TINYINT NOT NULL DEFAULT 4 COMMENT '云端热词权重（1~5）',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT '启停状态：ENABLED 启用 / DISABLED 停用',
  `updated_by` BIGINT NULL DEFAULT NULL COMMENT '最近维护管理员 ID',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_term` (`term`),
  KEY `idx_status_category` (`status`, `category`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='语音识别医疗热词库表 - Phase 6.3';

INSERT IGNORE INTO `ai_voice_hotword`
(`term`, `aliases_json`, `category`, `weight`, `status`, `updated_by`, `created_at`, `updated_at`)
VALUES
('二甲双胍', JSON_ARRAY('二甲双瓜', '二甲双刮'), 'DRUG', 5, 'ENABLED', NULL, NOW(), NOW()),
('阿司匹林', JSON_ARRAY('阿斯匹林'), 'DRUG', 5, 'ENABLED', NULL, NOW(), NOW()),
('硝苯地平', JSON_ARRAY('硝笨地平'), 'DRUG', 5, 'ENABLED', NULL, NOW(), NOW()),
('氨氯地平', JSON_ARRAY('安氯地平'), 'DRUG', 5, 'ENABLED', NULL, NOW(), NOW()),
('奥美拉唑', JSON_ARRAY('奥美拉座'), 'DRUG', 5, 'ENABLED', NULL, NOW(), NOW()),
('胰岛素', JSON_ARRAY('胰岛数'), 'DRUG', 4, 'ENABLED', NULL, NOW(), NOW()),
('头孢克肟', JSON_ARRAY(), 'DRUG', 4, 'ENABLED', NULL, NOW(), NOW()),
('糖化血红蛋白', JSON_ARRAY('糖化雪红蛋白', '唐化血红蛋白'), 'EXAM', 5, 'ENABLED', NULL, NOW(), NOW()),
('高血压', JSON_ARRAY('高雪压'), 'SYMPTOM', 4, 'ENABLED', NULL, NOW(), NOW()),
('收缩压', JSON_ARRAY('收宿压'), 'EXAM', 4, 'ENABLED', NULL, NOW(), NOW()),
('舒张压', JSON_ARRAY('舒章压'), 'EXAM', 4, 'ENABLED', NULL, NOW(), NOW());
