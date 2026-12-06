-- ============================================================
-- 每日健康小常识与问一问推荐提问种子数据 | 阶段: Phase 5.3 | PRD: AI-01 + 管理端运营
-- 说明: 严格采用 NOT EXISTS 实现幂等初始化；所有文案仅作为健康参考与就医指引，严禁涉及临床确诊或处方结论。
-- ============================================================
SET NAMES utf8mb4;

INSERT INTO `daily_health_tip` (`tip_type`, `title`, `content`, `source`, `publish_date`, `sort_order`, `status`, `created_by`)
SELECT
  'DAILY_TIP',
  '合理用药小贴士：避免同类退热镇痛药叠加使用',
  '服用复方感冒药或解热镇痛药前请仔细核对成分表，避免重复摄入相同成分增加胃肠或肝肾负担。',
  '科普资料库（健康参考）',
  '2026-12-04',
  1,
  'ENABLED',
  COALESCE((SELECT `id` FROM `sys_admin` ORDER BY `id` ASC LIMIT 1), 1)
WHERE NOT EXISTS (
  SELECT 1 FROM `daily_health_tip`
  WHERE `tip_type` = 'DAILY_TIP' AND `title` = '合理用药小贴士：避免同类退热镇痛药叠加使用'
);

INSERT INTO `daily_health_tip` (`tip_type`, `title`, `content`, `source`, `publish_date`, `sort_order`, `status`, `created_by`)
SELECT
  'DAILY_TIP',
  '居家血压测量前请静坐 5~10 分钟保持平稳心态',
  '测压前 30 分钟内避免饮用浓茶、咖啡或剧烈运动，袖带高度应与心脏齐平，连续两次间隔 1~2 分钟取平均值。',
  '国家基层高血压防治科普指南',
  '2026-12-03',
  2,
  'ENABLED',
  COALESCE((SELECT `id` FROM `sys_admin` ORDER BY `id` ASC LIMIT 1), 1)
WHERE NOT EXISTS (
  SELECT 1 FROM `daily_health_tip`
  WHERE `tip_type` = 'DAILY_TIP' AND `title` = '居家血压测量前请静坐 5~10 分钟保持平稳心态'
);

INSERT INTO `daily_health_tip` (`tip_type`, `title`, `content`, `source`, `publish_date`, `sort_order`, `status`, `created_by`)
SELECT
  'DAILY_TIP',
  '秋冬换季室内通风与呼吸道日常防护提醒',
  '建议每日开窗通风 2 次、每次 15~30 分钟，保持室内湿度 40%~60%；出现持续发热或胸闷请及时线下就医。',
  '社区健康宣教中心',
  '2026-12-02',
  3,
  'DISABLED',
  COALESCE((SELECT `id` FROM `sys_admin` ORDER BY `id` ASC LIMIT 1), 1)
WHERE NOT EXISTS (
  SELECT 1 FROM `daily_health_tip`
  WHERE `tip_type` = 'DAILY_TIP' AND `title` = '秋冬换季室内通风与呼吸道日常防护提醒'
);

INSERT INTO `daily_health_tip` (`tip_type`, `title`, `content`, `source`, `publish_date`, `sort_order`, `status`, `created_by`)
SELECT
  'QUICK_PROMPT',
  '出现咽喉不适时居家护理需要注意什么？',
  '引导用户补充咽痛持续天数、是否伴随发热吞咽困难等信息，提供温和生活护理建议及就医指征提示。',
  '',
  NULL,
  1,
  'ENABLED',
  COALESCE((SELECT `id` FROM `sys_admin` ORDER BY `id` ASC LIMIT 1), 1)
WHERE NOT EXISTS (
  SELECT 1 FROM `daily_health_tip`
  WHERE `tip_type` = 'QUICK_PROMPT' AND `title` = '出现咽喉不适时居家护理需要注意什么？'
);

INSERT INTO `daily_health_tip` (`tip_type`, `title`, `content`, `source`, `publish_date`, `sort_order`, `status`, `created_by`)
SELECT
  'QUICK_PROMPT',
  '如何看懂血常规检查单里的常见指标？',
  '引导结合白细胞、血红蛋白与血小板参考范围做通俗指标解释，提醒异常指标交由就诊医生结合症状判读。',
  '',
  NULL,
  2,
  'ENABLED',
  COALESCE((SELECT `id` FROM `sys_admin` ORDER BY `id` ASC LIMIT 1), 1)
WHERE NOT EXISTS (
  SELECT 1 FROM `daily_health_tip`
  WHERE `tip_type` = 'QUICK_PROMPT' AND `title` = '如何看懂血常规检查单里的常见指标？'
);

INSERT INTO `daily_health_tip` (`tip_type`, `title`, `content`, `source`, `publish_date`, `sort_order`, `status`, `created_by`)
SELECT
  'QUICK_PROMPT',
  '日常测量家庭血压有哪些规范步骤？',
  '汇总测前静息准备、坐姿与袖带佩戴细节，帮助患者获得稳定可靠的血压监测记录。',
  '',
  NULL,
  3,
  'ENABLED',
  COALESCE((SELECT `id` FROM `sys_admin` ORDER BY `id` ASC LIMIT 1), 1)
WHERE NOT EXISTS (
  SELECT 1 FROM `daily_health_tip`
  WHERE `tip_type` = 'QUICK_PROMPT' AND `title` = '日常测量家庭血压有哪些规范步骤？'
);
