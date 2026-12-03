/**
 * 跨端 BLE 心率通信公共类型与标准 GATT UUID 常量
 */

/** 蓝牙标准 GATT 服务与特征值 UUID */
export const BLE_GATT_UUID = {
  /** 心率服务 (Heart Rate Service) */
  HEART_RATE_SERVICE: '0000180d-0000-1000-8000-00805f9b34fb',
  /** 心率测量特征值 (Heart Rate Measurement) */
  HEART_RATE_MEASUREMENT: '00002a37-0000-1000-8000-00805f9b34fb',
  /** 电池服务 (Battery Service) */
  BATTERY_SERVICE: '0000180f-0000-1000-8000-00805f9b34fb',
  /** 电池电量特征值 (Battery Level) */
  BATTERY_LEVEL: '00002a19-0000-1000-8000-00805f9b34fb',
  /** 设备信息服务 (Device Information Service) */
  DEVICE_INFORMATION: '0000180a-0000-1000-8000-00805f9b34fb',
} as const

/** 单次解析出的心率数据包 */
export interface HeartRatePacket {
  /** 实测心率值（bpm） */
  bpm: number
  /** 是否检测到手环皮肤佩戴接触 */
  contactDetected: boolean
  /** 本地采样时间戳（毫秒） */
  sampledAt: number
}

/** 实时心率曲线展示采样点 */
export interface HeartRateChartPoint {
  /** 横轴时间文本（HH:mm:ss） */
  timeLabel: string
  /** 心率数值（bpm） */
  bpm: number
  /** 采样时间戳（毫秒） */
  sampledAt: number
}

/** 微信小程序扫描发现的蓝牙外设摘要 */
export interface BleDiscoveredDevice {
  /** 平台设备标识（Android MAC / iOS UUID） */
  deviceId: string
  /** 设备广播名称 */
  name: string
  /** 信号强度（dBm，部分已连接设备可能为空） */
  rssi?: number
}

/** 真实蓝牙连接建立后的设备摘要 */
export interface BleConnectedDeviceInfo {
  /** 平台侧设备识别码（H5 Base64 ID / Android MAC / iOS UUID） */
  deviceSn: string
  /** 设备名称 */
  deviceName: string
  /** 可选初始读取到的电池电量百分比（0~100） */
  batteryLevel: number | null
}

/** 运行环境蓝牙能力检测结果 */
export interface BleSupportCheckResult {
  /** 是否支持真实 BLE 连接 */
  supported: boolean
  /** 当前运行平台 */
  platform: 'H5' | 'MP_WEIXIN' | 'UNSUPPORTED'
  /** 不支持或就绪的中文说明 */
  reason: string
}

/** 蓝牙适配器回调集合 */
export interface BleAdapterCallbacks {
  /** 收到实时心率包 */
  onHeartRate: (packet: HeartRatePacket) => void
  /** 读取到电量变化 */
  onBatteryLevel?: (level: number) => void
  /** 发生意外断线 */
  onDisconnected?: (reason: string) => void
}
