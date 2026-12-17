-- 新增 AI 文本问诊幂等请求记录表，支撑同一提问只保存一份有效结果、重试与取消终态
CREATE TABLE IF NOT EXISTS `consult_ask_request` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '请求记录主键 ID',
  `user_id` BIGINT NOT NULL COMMENT '患者用户 ID',
  `client_request_id` VARCHAR(48) NOT NULL COMMENT '客户端本次提问唯一标识',
  `payload_hash` CHAR(64) NOT NULL COMMENT '提问载荷指纹（问题、会话与附件标识的摘要）',
  `status` VARCHAR(16) NOT NULL DEFAULT 'PROCESSING' COMMENT '状态：PROCESSING / COMPLETED / FAILED / CANCELLED',
  `attempt_no` INT NOT NULL DEFAULT 1 COMMENT '内部生成尝试编号',
  `session_id` BIGINT NULL DEFAULT NULL COMMENT '所属问诊会话 ID',
  `user_message_id` BIGINT NULL DEFAULT NULL COMMENT '用户提问消息 ID',
  `assistant_message_id` BIGINT NULL DEFAULT NULL COMMENT 'AI 回复消息 ID（成功终态后写入）',
  `lease_expire_at` DATETIME NOT NULL COMMENT '处理租约到期时间（进程异常退出后超时标记失败）',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_request` (`user_id`, `client_request_id`),
  KEY `idx_status_lease` (`status`, `lease_expire_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 文本问诊幂等请求记录表 - Phase 6.2';
