-- ************************************************************
-- AI 健康问诊系统 · MySQL 8.4 LTS 迁移脚本
-- 目标文件: V6__seed_xiaomi_band_9_pro.sql — 预置小米手环 9 Pro 兼容设备目录与 BLE 心率广播指引
-- 说明: 使用显式主键配合 INSERT IGNORE 保证幂等执行，不改动历史 V1~V5 脚本。
-- ************************************************************
SET NAMES utf8mb4;

INSERT IGNORE INTO `device_catalog`
(`id`, `category`, `brand`, `model_name`, `icon_url`, `supported_metrics_json`, `connect_guide`, `status`)
VALUES
(
  10,
  'SMART_WATCH',
  '小米',
  'Xiaomi Smart Band 9 Pro',
  '',
  JSON_ARRAY('HEART_RATE'),
  '1. 请将小米手环 9 Pro 佩戴于手腕，在手环本机「设置 -> 心率广播/分享心率」或小米运动健康 App 中开启心率广播。\n2. 连接前请确认手机与电脑未处于其他工具占用状态（如调试页或手机端专属连接占用通道，必要时先临时关闭手机蓝牙）。\n3. H5 端实测请使用桌面端或 Android 的 Chrome / Edge 浏览器访问 localhost 或 HTTPS 地址；微信小程序端请使用真机蓝牙授权连接。',
  'ENABLED'
);
