import { parseBatteryLevel, parseHeartRatePacket } from '@/utils/ble/heartRateParser'
import {
  BLE_GATT_UUID,
  type BleAdapterCallbacks,
  type BleConnectedDeviceInfo,
  type BleSupportCheckResult,
} from '@/utils/ble/types'

// #ifdef H5
interface WebBluetoothCharacteristicEventTarget {
  value?: DataView | null
}

interface WebBluetoothCharacteristicEvent {
  target: WebBluetoothCharacteristicEventTarget | null
}

interface WebBluetoothRemoteGATTCharacteristic {
  value?: DataView | null
  startNotifications: () => Promise<WebBluetoothRemoteGATTCharacteristic>
  stopNotifications: () => Promise<WebBluetoothRemoteGATTCharacteristic>
  readValue: () => Promise<DataView>
  addEventListener: (
    type: 'characteristicvaluechanged',
    listener: (event: WebBluetoothCharacteristicEvent) => void,
  ) => void
  removeEventListener: (
    type: 'characteristicvaluechanged',
    listener: (event: WebBluetoothCharacteristicEvent) => void,
  ) => void
}

interface WebBluetoothRemoteGATTService {
  getCharacteristic: (characteristic: string) => Promise<WebBluetoothRemoteGATTCharacteristic>
}

interface WebBluetoothRemoteGATTServer {
  connected: boolean
  connect: () => Promise<WebBluetoothRemoteGATTServer>
  disconnect: () => void
  getPrimaryService: (service: string) => Promise<WebBluetoothRemoteGATTService>
}

interface WebBluetoothDevice {
  id: string
  name?: string
  gatt?: WebBluetoothRemoteGATTServer
  addEventListener: (type: 'gattserverdisconnected', listener: () => void) => void
  removeEventListener: (type: 'gattserverdisconnected', listener: () => void) => void
}

interface WebBluetoothNavigator {
  bluetooth?: {
    requestDevice: (options: {
      acceptAllDevices?: boolean
      filters?: Array<{ services?: string[]; namePrefix?: string }>
      optionalServices?: string[]
    }) => Promise<WebBluetoothDevice>
  }
}

let activeDevice: WebBluetoothDevice | null = null
let activeHeartRateChar: WebBluetoothRemoteGATTCharacteristic | null = null
let activeValueListener: ((event: WebBluetoothCharacteristicEvent) => void) | null = null
let activeDisconnectListener: (() => void) | null = null
let intentionalDisconnecting = false

function cleanupWebBluetoothListeners(): void {
  if (activeHeartRateChar && activeValueListener) {
    try {
      activeHeartRateChar.removeEventListener('characteristicvaluechanged', activeValueListener)
    } catch {
      // 忽略已销毁特征值上的移除异常
    }
  }
  if (activeDevice && activeDisconnectListener) {
    try {
      activeDevice.removeEventListener('gattserverdisconnected', activeDisconnectListener)
    } catch {
      // 忽略监听移除异常
    }
  }
  activeHeartRateChar = null
  activeValueListener = null
  activeDisconnectListener = null
}
// #endif

/**
 * 检测当前 H5 浏览器环境是否支持 Web Bluetooth 标准心率直连
 */
export function checkWebBluetoothSupport(): BleSupportCheckResult {
  // #ifdef H5
  if (typeof window === 'undefined' || typeof navigator === 'undefined') {
    return {
      supported: false,
      platform: 'UNSUPPORTED',
      reason: '当前运行环境非浏览器上下文，无法启用 Web Bluetooth',
    }
  }
  if (!window.isSecureContext) {
    return {
      supported: false,
      platform: 'H5',
      reason: 'Web Bluetooth 仅支持在 localhost、127.0.0.1 或 HTTPS 安全地址下使用',
    }
  }
  const nav = navigator as unknown as WebBluetoothNavigator
  if (!nav.bluetooth || typeof nav.bluetooth.requestDevice !== 'function') {
    return {
      supported: false,
      platform: 'H5',
      reason: '当前浏览器不支持 Web Bluetooth（请使用桌面或 Android 端 Chrome / Edge 浏览器）',
    }
  }
  return {
    supported: true,
    platform: 'H5',
    reason: '当前浏览器已就绪，可直接扫描并连接支持心率广播的蓝牙手环',
  }
  // #endif

  // #ifndef H5
  return {
    supported: false,
    platform: 'UNSUPPORTED',
    reason: '非 H5 环境不使用 Web Bluetooth 适配器',
  }
  // #endif
}

/**
 * H5 端触发浏览器设备选择器并完成 GATT 连接与心率通知订阅
 * 注意：必须由用户点击事件同步触发，调用前不可穿插异步网络请求。
 */
export async function connectH5HeartRateDevice(
  callbacks: BleAdapterCallbacks,
): Promise<BleConnectedDeviceInfo> {
  // #ifdef H5
  const support = checkWebBluetoothSupport()
  if (!support.supported) {
    throw new Error(support.reason)
  }

  const nav = navigator as unknown as WebBluetoothNavigator
  const bluetooth = nav.bluetooth
  if (!bluetooth) {
    throw new Error('当前浏览器未提供 Web Bluetooth 接口')
  }

  // 小米手环 9 Pro 仅在 GATT 连接后暴露 0x180D，未连时广播包不含该服务 UUID，故放开过滤并在连后强校验
  const device = await bluetooth.requestDevice({
    acceptAllDevices: true,
    optionalServices: ['heart_rate', 'battery_service', 'device_information'],
  })

  await disconnectH5HeartRateDevice()

  if (!device.gatt) {
    throw new Error('所选设备不支持 GATT 连接，请确认已开启手环心率广播')
  }

  intentionalDisconnecting = false
  activeDevice = device

  activeDisconnectListener = () => {
    const isIntentional = intentionalDisconnecting
    cleanupWebBluetoothListeners()
    activeDevice = null
    intentionalDisconnecting = false
    if (!isIntentional) {
      callbacks.onDisconnected?.('手环蓝牙连接已断开，请确认佩戴状态并保持心率广播开启')
    }
  }
  device.addEventListener('gattserverdisconnected', activeDisconnectListener)

  const server = await device.gatt.connect()
  let hrService: WebBluetoothRemoteGATTService
  try {
    hrService = await server.getPrimaryService('heart_rate')
  } catch {
    await disconnectH5HeartRateDevice()
    throw new Error('所选设备未开放标准心率服务（0x180D），请确认选择了小米手环 9 Pro 并已开启「心率广播」')
  }
  const hrChar = await hrService.getCharacteristic(BLE_GATT_UUID.HEART_RATE_MEASUREMENT)

  activeHeartRateChar = hrChar
  activeValueListener = (event: WebBluetoothCharacteristicEvent) => {
    const view = event.target?.value
    if (!view) return
    try {
      const packet = parseHeartRatePacket(view)
      callbacks.onHeartRate(packet)
    } catch {
      // 单帧异常数据包直接跳过
    }
  }
  hrChar.addEventListener('characteristicvaluechanged', activeValueListener)
  await hrChar.startNotifications()

  // 电量读取为可选增强，读取失败不影响主心率监测链路
  let batteryLevel: number | null = null
  try {
    const batteryService = await server.getPrimaryService('battery_service')
    const batteryChar = await batteryService.getCharacteristic(BLE_GATT_UUID.BATTERY_LEVEL)
    const batteryView = await batteryChar.readValue()
    batteryLevel = parseBatteryLevel(batteryView)
    if (batteryLevel !== null) {
      callbacks.onBatteryLevel?.(batteryLevel)
    }
  } catch {
    batteryLevel = null
  }

  return {
    deviceSn: device.id,
    deviceName: (device.name || '').trim() || 'Xiaomi Smart Band 9 Pro',
    batteryLevel,
  }
  // #endif

  // #ifndef H5
  void callbacks
  throw new Error('当前平台不支持 Web Bluetooth 连接')
  // #endif
}

/**
 * 主动断开当前 H5 Web Bluetooth 连接并清理事件监听
 */
export async function disconnectH5HeartRateDevice(): Promise<void> {
  // #ifdef H5
  intentionalDisconnecting = true
  const currentChar = activeHeartRateChar
  const currentDevice = activeDevice
  cleanupWebBluetoothListeners()
  activeDevice = null

  if (currentChar) {
    try {
      await currentChar.stopNotifications()
    } catch {
      // 连接已断开时忽略停止通知错误
    }
  }
  if (currentDevice?.gatt?.connected) {
    try {
      currentDevice.gatt.disconnect()
    } catch {
      // 忽略断开异常
    }
  }
  intentionalDisconnecting = false
  // #endif
}
