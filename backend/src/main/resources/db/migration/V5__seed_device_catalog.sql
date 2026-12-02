-- ************************************************************
-- AI 健康问诊系统 · MySQL 8.4 LTS 迁移脚本
-- 目标文件: V5__seed_device_catalog.sql — 预置兼容智能监测设备目录（DEV-01, DEV-04）
-- 说明: 使用显式主键配合 INSERT IGNORE 保证幂等执行，不改动历史 V1~V4 脚本。
-- ************************************************************
SET NAMES utf8mb4;

INSERT IGNORE INTO `device_catalog`
(`id`, `category`, `brand`, `model_name`, `icon_url`, `supported_metrics_json`, `connect_guide`, `status`)
VALUES
(
  1,
  'SMART_WATCH',
  'Apple',
  'Apple Watch Series 8',
  '',
  JSON_ARRAY('HEART_RATE', 'BLOOD_OXYGEN'),
  '1. 请确认手机蓝牙已开启，且手表电量充足并已与系统完成基础配对。\n2. 在微信或系统弹窗中允许蓝牙与健康数据授权。\n3. 保持手表在手机 1 米以内即可完成模拟连接与心率、血氧同步。',
  'ENABLED'
),
(
  2,
  'SMART_WATCH',
  'Apple',
  'Apple Watch SE',
  '',
  JSON_ARRAY('HEART_RATE', 'BLOOD_OXYGEN'),
  '1. 请确认手机蓝牙已开启，并将手表放在手机 1 米以内。\n2. 授权蓝牙权限后点击连接，即可在健康中心同步心率与血氧监测数据。',
  'ENABLED'
),
(
  3,
  'SMART_WATCH',
  '华为',
  'HUAWEI WATCH GT 4',
  '',
  JSON_ARRAY('HEART_RATE', 'BLOOD_OXYGEN'),
  '1. 请打开手机蓝牙并确认手表蓝牙广播处于开启状态。\n2. 保持设备与手机距离不超过 1 米，授权蓝牙访问后点击连接即可。',
  'ENABLED'
),
(
  4,
  'SCALE',
  '小米',
  '小米体重秤 2',
  '',
  JSON_ARRAY('WEIGHT'),
  '1. 请将体重秤放置在平坦坚硬的地面上，轻踩秤面唤醒显示屏。\n2. 保持手机蓝牙开启并距离体重秤 1 米以内，点击连接完成绑定。',
  'ENABLED'
),
(
  5,
  'SCALE',
  '华为',
  '华为智能体脂秤 3',
  '',
  JSON_ARRAY('WEIGHT'),
  '1. 轻踩秤面点亮屏幕，确认秤体蓝牙图标开始闪烁。\n2. 授予蓝牙权限后在设备列表点击连接，支持查看最近连接与同步状态。',
  'ENABLED'
),
(
  6,
  'BLOOD_PRESSURE',
  '欧姆龙',
  '欧姆龙 U32',
  '',
  JSON_ARRAY('BLOOD_PRESSURE', 'HEART_RATE'),
  '1. 请将袖带平整绑于上臂并按血压计电源键唤醒蓝牙。\n2. 授予蓝牙权限并保持 1 米以内距离，连接后可将血压与脉率同步至健康趋势。',
  'ENABLED'
),
(
  7,
  'BLOOD_PRESSURE',
  '鱼跃',
  '鱼跃 YE680A 电子血压计',
  '',
  JSON_ARRAY('BLOOD_PRESSURE', 'HEART_RATE'),
  '1. 长按血压计蓝牙按键约 3 秒进入配对等待状态。\n2. 打开手机蓝牙并允许权限后点击连接，测量结果可一键同步至健康档案。',
  'ENABLED'
),
(
  8,
  'GLUCOMETER',
  '鱼跃',
  '鱼跃 580 血糖仪',
  '',
  JSON_ARRAY('BLOOD_GLUCOSE'),
  '1. 开机唤醒血糖仪并确认屏幕蓝牙符号闪烁。\n2. 允许蓝牙权限后点击连接，可同步单次血糖检测记录并参与预警评估。',
  'ENABLED'
),
(
  9,
  'OXIMETER',
  '鱼跃',
  '鱼跃 YX306 指夹式血氧仪',
  '',
  JSON_ARRAY('BLOOD_OXYGEN', 'HEART_RATE'),
  '1. 将手指自然夹入血氧仪指示槽内开机，待蓝牙指示亮起。\n2. 确认手机蓝牙已开启后点击连接，可同步血氧饱和度与脉率数值。',
  'ENABLED'
);
