import {
  type BleRawBuffer,
  parseBatteryLevel,
  parseHeartRatePacket,
} from '@/utils/ble/heartRateParser'
import {
  BLE_GATT_UUID,
  type BleAdapterCallbacks,
  type BleConnectedDeviceInfo,
  type BleDiscoveredDevice,
  type BleSupportCheckResult,
} from '@/utils/ble/types'

// #ifdef MP-WEIXIN
let connectedWxDeviceId = ''
let intentionalWxDisconnect = false
let discoveryRegistered = false
let charChangeRegistered = false
let connStateRegistered = false
let activeWxCallbacks: BleAdapterCallbacks | null = null

function normalizeUuid(uuid: string): string {
  return (uuid || '').trim().toLowerCase()
}

function matchesShortUuid(fullUuid: string, shortCode: string): boolean {
  const normalized = normalizeUuid(fullUuid)
  const lowerShort = shortCode.toLowerCase()
  return normalized === lowerShort || normalized.startsWith(`0000${lowerShort}-`)
}

function delayMs(ms: number): Promise<void> {
  return new Promise((resolve) => {
    setTimeout(resolve, ms)
  })
}

function ensureWxListenersRegistered(): void {
  if (!charChangeRegistered) {
    charChangeRegistered = true
    uni.onBLECharacteristicValueChange((res) => {
      if (!activeWxCallbacks || res.deviceId !== connectedWxDeviceId) {
        return
      }
      if (matchesShortUuid(res.characteristicId, '2a37') && res.value) {
        try {
          const packet = parseHeartRatePacket(res.value as unknown as BleRawBuffer)
          activeWxCallbacks.onHeartRate(packet)
        } catch {
          // 忽略异常数据包
        }
        return
      }
      if (matchesShortUuid(res.characteristicId, '2a19') && res.value) {
        const level = parseBatteryLevel(res.value as unknown as BleRawBuffer)
        if (level !== null) {
          activeWxCallbacks.onBatteryLevel?.(level)
        }
      }
    })
  }

  if (!connStateRegistered) {
    connStateRegistered = true
    uni.onBLEConnectionStateChange((res) => {
      if (res.deviceId !== connectedWxDeviceId || res.connected) {
        return
      }
      const isIntentional = intentionalWxDisconnect
      connectedWxDeviceId = ''
      intentionalWxDisconnect = false
      const cb = activeWxCallbacks
      activeWxCallbacks = null
      if (!isIntentional) {
        cb?.onDisconnected?.('手环蓝牙连接已断开，请确认佩戴状态并保持蓝牙开启')
      }
    })
  }
}

function openWxBluetoothAdapter(): Promise<void> {
  return new Promise((resolve, reject) => {
    uni.openBluetoothAdapter({
      success: () => resolve(),
      fail: (err) => {
        const msg = err?.errMsg || ''
        if (msg.includes('already')) {
          resolve()
          return
        }
        reject(new Error('请先在手机控制中心开启蓝牙并授予微信蓝牙权限'))
      },
    })
  })
}

function getWxServices(deviceId: string): Promise<Array<{ uuid: string; isPrimary: boolean }>> {
  return new Promise((resolve, reject) => {
    uni.getBLEDeviceServices({
      deviceId,
      success: (res) => resolve(res.services || []),
      fail: () => reject(new Error('获取手环蓝牙服务失败，请确认已开启手环心率广播')),
    })
  })
}

function getWxCharacteristics(
  deviceId: string,
  serviceId: string,
): Promise<Array<{ uuid: string; properties: { read: boolean; notify: boolean; indicate: boolean } }>> {
  return new Promise((resolve, reject) => {
    uni.getBLEDeviceCharacteristics({
      deviceId,
      serviceId,
      success: (res) => resolve(res.characteristics || []),
      fail: () => reject(new Error('获取手环心率特征值失败')),
    })
  })
}
// #endif

/**
 * 检测微信小程序蓝牙运行支持状态
 */
export function checkWxBleSupport(): BleSupportCheckResult {
  // #ifdef MP-WEIXIN
  return {
    supported: true,
    platform: 'MP_WEIXIN',
    reason: '微信小程序蓝牙适配器已就绪，支持搜索心率广播设备',
  }
  // #endif

  // #ifndef MP-WEIXIN
  return {
    supported: false,
    platform: 'UNSUPPORTED',
    reason: '当前非微信小程序运行环境',
  }
  // #endif
}

/**
 * 微信小程序端开始搜索附近支持标准心率广播的设备（合并系统已连接设备防占连漏扫）
 */
export async function startWxHeartRateDiscovery(
  onDeviceFound: (device: BleDiscoveredDevice) => void,
): Promise<void> {
  // #ifdef MP-WEIXIN
  await openWxBluetoothAdapter()

  if (!discoveryRegistered) {
    discoveryRegistered = true
    uni.onBluetoothDeviceFound((res) => {
      for (const item of res.devices || []) {
        const name = (item.name || item.localName || '').trim()
        if (!item.deviceId || !name) {
          continue
        }
        onDeviceFound({
          deviceId: item.deviceId,
          name,
          rssi: item.RSSI,
        })
      }
    })
  }

  // 查询系统当前已连接但可能停止广播的心率设备
  uni.getConnectedBluetoothDevices({
    services: [BLE_GATT_UUID.HEART_RATE_SERVICE],
    success: (res) => {
      for (const dev of res.devices || []) {
        const name = (dev.name || '').trim()
        if (dev.deviceId && name) {
          onDeviceFound({
            deviceId: dev.deviceId,
            name,
          })
        }
      }
    },
  })

  await new Promise<void>((resolve, reject) => {
    uni.startBluetoothDevicesDiscovery({
      allowDuplicatesKey: false,
      success: () => resolve(),
      fail: () => reject(new Error('启动蓝牙扫描失败，请确认手机蓝牙与位置权限已开启')),
    })
  })
  // #endif

  // #ifndef MP-WEIXIN
  void onDeviceFound
  throw new Error('非微信小程序环境无法调用微信蓝牙扫描')
  // #endif
}

/**
 * 停止微信小程序蓝牙扫描
 */
export function stopWxHeartRateDiscovery(): void {
  // #ifdef MP-WEIXIN
  uni.stopBluetoothDevicesDiscovery({
    complete: () => {
      // 静默结束扫描
    },
  })
  // #endif
}

/**
 * 微信小程序端根据 deviceId 建立 BLE 连接并订阅 0x2A37 心率通知
 */
export async function connectWxHeartRateDevice(
  deviceId: string,
  deviceName: string,
  callbacks: BleAdapterCallbacks,
): Promise<BleConnectedDeviceInfo> {
  // #ifdef MP-WEIXIN
  stopWxHeartRateDiscovery()
  await disconnectWxHeartRateDevice()

  ensureWxListenersRegistered()
  intentionalWxDisconnect = false
  activeWxCallbacks = callbacks
  connectedWxDeviceId = deviceId

  await new Promise<void>((resolve, reject) => {
    uni.createBLEConnection({
      deviceId,
      timeout: 12000,
      success: () => resolve(),
      fail: () => reject(new Error('建立手环蓝牙连接失败，请确认手环贴近手机且未被其他应用占用')),
    })
  })

  // 等待部分 Android 机型底层 GATT 服务缓存解析完成
  await delayMs(650)

  const services = await getWxServices(deviceId)
  const hrService = services.find((item) => matchesShortUuid(item.uuid, '180d'))
  if (!hrService) {
    await disconnectWxHeartRateDevice()
    throw new Error('未在该设备上检测到标准心率服务（0x180D），请确认已开启心率广播')
  }

  const hrChars = await getWxCharacteristics(deviceId, hrService.uuid)
  const hrChar = hrChars.find((item) => matchesShortUuid(item.uuid, '2a37'))
  if (!hrChar) {
    await disconnectWxHeartRateDevice()
    throw new Error('未找到心率测量特征值（0x2A37）')
  }

  await new Promise<void>((resolve, reject) => {
    uni.notifyBLECharacteristicValueChange({
      deviceId,
      serviceId: hrService.uuid,
      characteristicId: hrChar.uuid,
      state: true,
      success: () => resolve(),
      fail: () => reject(new Error('订阅手环实时心率通知失败')),
    })
  })

  // 可选读取电量服务（0x180F / 0x2A19）
  const batteryService = services.find((item) => matchesShortUuid(item.uuid, '180f'))
  if (batteryService) {
    try {
      const batteryChars = await getWxCharacteristics(deviceId, batteryService.uuid)
      const batteryChar = batteryChars.find((item) => matchesShortUuid(item.uuid, '2a19'))
      if (batteryChar) {
        uni.readBLECharacteristicValue({
          deviceId,
          serviceId: batteryService.uuid,
          characteristicId: batteryChar.uuid,
        })
      }
    } catch {
      // 忽略电量读取异常
    }
  }

  return {
    deviceSn: deviceId,
    deviceName: deviceName.trim() || 'Xiaomi Smart Band 9 Pro',
    batteryLevel: null,
  }
  // #endif

  // #ifndef MP-WEIXIN
  void deviceId
  void deviceName
  void callbacks
  throw new Error('非微信小程序环境无法调用微信蓝牙连接')
  // #endif
}

/**
 * 主动断开当前微信小程序 BLE 连接
 */
export async function disconnectWxHeartRateDevice(): Promise<void> {
  // #ifdef MP-WEIXIN
  const deviceId = connectedWxDeviceId
  if (!deviceId) {
    return
  }
  intentionalWxDisconnect = true
  activeWxCallbacks = null
  connectedWxDeviceId = ''

  await new Promise<void>((resolve) => {
    uni.closeBLEConnection({
      deviceId,
      complete: () => {
        intentionalWxDisconnect = false
        resolve()
      },
    })
  })
  // #endif
}
