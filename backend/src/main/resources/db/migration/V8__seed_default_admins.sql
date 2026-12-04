-- ============================================================
-- 默认管理员账号种子数据 | 阶段: Phase 5.1 | PRD: 管理端基础支撑
-- 说明: 本地开发与联调用的初始管理员账号，区分超级管理员与内容管理员两类角色；
--       密码仅保存 BCrypt 哈希，明文账号与密码见 docs/dev/04-开发日志与决策记录.md。
--       正式部署前必须通过管理端重置默认密码或删除默认账号。
-- ============================================================
INSERT IGNORE INTO `sys_admin` (`username`, `password_hash`, `real_name`, `role_code`, `status`)
VALUES
  ('admin', '$2a$10$QDBK1ClAWSB6RGwTniZfwuZMcW5XYLS2GrA7GzmELAPaeQTWCfyJe', '超级管理员', 'SUPER_ADMIN', 'ACTIVE'),
  ('content_admin', '$2a$10$R52723dkZFdWCg5ZMHHUZ.hxSOAoQXfq0T5qg4QOGEjB/e.pQshqK', '内容管理员', 'CONTENT_ADMIN', 'ACTIVE');
