-- 为 AI 问诊消息明细表新增单次回复类型与独立紧急风险提示字段，支持分析卡片按条件展示及紧急提醒解耦
ALTER TABLE `consult_message`
  ADD COLUMN `reply_type` VARCHAR(24) NOT NULL DEFAULT '' COMMENT 'AI 回复类型：TEXT / CLARIFICATION / ANALYSIS / URGENT（USER 消息为空）' AFTER `content`,
  ADD COLUMN `urgent_notice` VARCHAR(500) NOT NULL DEFAULT '' COMMENT '独立紧急风险提示文案（仅命中急危重症规则时有值）' AFTER `summary_card_json`;
