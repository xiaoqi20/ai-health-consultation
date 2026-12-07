-- 将健康档案表 AI 读取授权开关的列默认值由 1 调整为 0（遵循最小收集与分权授权原则，需用户显式开启）
ALTER TABLE `health_profile`
  MODIFY COLUMN `ai_read_authorized` TINYINT NOT NULL DEFAULT 0 COMMENT '是否授权 AI 问答读取本人档案：1 是 / 0 否';
