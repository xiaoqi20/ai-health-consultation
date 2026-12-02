-- ************************************************************
-- AI 健康问诊系统 · MySQL 8.4 LTS 迁移脚本
-- 目标文件: V4__seed_health_warning_rules.sql — 预置经审核的 P1 默认健康预警规则（v1.0）
-- 说明: 仅做幂等规则初始化，严禁修改历史 V1/V2/V3 迁移脚本；文案定位为健康监测提醒与就医指引。
-- ************************************************************
SET NAMES utf8mb4;

INSERT IGNORE INTO `health_warning_rule`
(`rule_code`, `metric_type`, `risk_level`, `condition_expr`, `title_template`, `advice_template`, `version`, `status`, `effective_at`)
VALUES
(
  'BP_HIGH_HIGH',
  'BLOOD_PRESSURE',
  'HIGH',
  JSON_OBJECT('primaryGte', 160, 'secondaryGte', 100, 'logic', 'OR'),
  '血压明显升高提示',
  '本次测得血压显著高于常规参考区间，建议静坐休息 10 分钟后复测；如持续偏高或伴有头痛、胸闷等不适，请及时前往医疗机构由执业医师评估。',
  'v1.0',
  'ENABLED',
  '2026-12-01 00:00:00'
),
(
  'BP_HIGH_MEDIUM',
  'BLOOD_PRESSURE',
  'MEDIUM',
  JSON_OBJECT('primaryGte', 140, 'secondaryGte', 90, 'logic', 'OR'),
  '血压偏高关注提示',
  '本次测得血压高于常规参考范围，建议保持规律作息与连续监测，避免情绪波动或剧烈运动后立即测量，必要时线下咨询医生。',
  'v1.0',
  'ENABLED',
  '2026-12-01 00:00:00'
),
(
  'HR_HIGH_MEDIUM',
  'HEART_RATE',
  'MEDIUM',
  JSON_OBJECT('primaryGt', 100),
  '静息心率偏快提示',
  '本次测得心率高于常见静息参考区间（60~100 次/分），建议在安静状态下休息片刻后复测；若静息状态持续偏快或感心悸不适，请及时就医。',
  'v1.0',
  'ENABLED',
  '2026-12-01 00:00:00'
),
(
  'HR_LOW_MEDIUM',
  'HEART_RATE',
  'MEDIUM',
  JSON_OBJECT('primaryLt', 50),
  '心率偏慢关注提示',
  '本次测得心率低于常见参考区间，如您非长期耐力运动人群或伴有头晕、乏力等症状，建议及时前往医院完善心电图等相关检查。',
  'v1.0',
  'ENABLED',
  '2026-12-01 00:00:00'
),
(
  'BG_HIGH_MEDIUM',
  'BLOOD_GLUCOSE',
  'MEDIUM',
  JSON_OBJECT('primaryGte', 7.0),
  '血糖偏高关注提示',
  '本次血糖测量值偏高，建议结合空腹或餐后状态持续记录变化趋势，均衡饮食并遵循医生建议开展日常监测与复查。',
  'v1.0',
  'ENABLED',
  '2026-12-01 00:00:00'
),
(
  'SPO2_LOW_HIGH',
  'BLOOD_OXYGEN',
  'HIGH',
  JSON_OBJECT('primaryLt', 94),
  '血氧饱和度偏低提示',
  '本次血氧饱和度低于 94%，建议检查测量手指温暖与贴合情况后重新规范测量；若确认偏低或伴有胸闷、呼吸不畅，请立即就医。',
  'v1.0',
  'ENABLED',
  '2026-12-01 00:00:00'
);
