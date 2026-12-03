import { reactive } from 'vue'
import { syncDeviceData, updateDeviceConnection } from '@/api/device'
import type { UserDeviceVO } from '@/types/device'
import {
  formatDateTimeForBackend,
  formatTimeHmS,
} from '@/utils/ble/heartRateParser'
import type {
  BleAdapterCallbacks,
  BleConnectedDeviceInfo,
  BleDiscoveredDevice,
  BleSupportCheckResult,
  HeartRateChartPoint,
  HeartRatePacket,
} from '@/utils/ble/types'
import {
  checkWebBluetoothSupport,
  connectH5HeartRateDevice,
  disconnectH5HeartRateDevice,
} from '@/utils/ble/webBluetoothAdapter'
import {
  checkWxBleSupport,
  connectWxHeartRateDevice,
  disconnectWxHeartRateDevice,
  startWxHeartRateDiscovery,
  stopWxHeartRateDiscovery,
} from '@/utils/ble/wxBleAdapter'

/** 实时图表最多保留的内存采样点数（约最近 60 秒） */
const MAX_CHART_POINTS = 60

/** 常规周期节流上报间隔（秒） */
const SYNC_INTERVAL_SECONDS = 30

/** 异常心率抢先上报防抖冷却（毫秒） */
const ABNORMAL_DEBOUNCE_MS = 15000

/** 触发抢先上报的心率下限阈值（bpm） */
const ABNORMAL_LOW_BPM = 50

/** 触发抢先上报的心率上限阈值（bpm） */
const ABNORMAL_HIGH_BPM = 120

/** 连续异常采样点数阈值 */
const ABNORMAL_STREAK_LIMIT = 3

/** 实时监测警告提示对象 */
export interface BleLiveWarningTip {
  id: number
  title: string
  triggerValue: string
}

/** 实时心率全局会话状态 */
export interface BleHeartRateState {
  boundDeviceId: number | null
  bleDeviceSn: string
  bleDeviceName: string
  phase: 'idle' | 'connecting' | 'connected' | 'disconnected'
  currentBpm: number | null
  contactDetected: boolean
  batteryLevel: number | null
  samples: HeartRateChartPoint[]
  lastSampleTime: string
  lastSyncAt: string
  nextSyncSeconds: number
  syncing: boolean
  lastSyncSummary: string
  latestWarning: BleLiveWarningTip | null
  lastSyncedDevice: UserDeviceVO | null
  errorMessage: string
}

export const bleLiveState = reactive<BleHeartRateState>({
  boundDeviceId: null,
  bleDeviceSn: '',
  bleDeviceName: '',
  phase: 'idle',
  currentBpm: null,
  contactDetected: true,
  batteryLevel: null,
  samples: [],
  lastSampleTime: '',
  lastSyncAt: '',
  nextSyncSeconds: SYNC_INTERVAL_SECONDS,
  syncing: false,
  lastSyncSummary: '',
  latestWarning: null,
  lastSyncedDevice: null,
  errorMessage: '',
})

let pendingSamples: HeartRatePacket[] = []
let countdownTimer: ReturnType<typeof setInterval> | null = null
let abnormalStreak = 0
let lastAbnormalSyncTimestamp = 0
let flushInFlight = false

function clearSyncTimer(): void {
  if (countdownTimer) {
    clearInterval(countdownTimer)
    countdownTimer = null
  }
}

function resetTelemetryData(): void {
  pendingSamples = []
  abnormalStreak = 0
  bleLiveState.currentBpm = null
  bleLiveState.contactDetected = true
  bleLiveState.batteryLevel = null
  bleLiveState.samples = []
  bleLiveState.lastSampleTime = ''
  bleLiveState.nextSyncSeconds = SYNC_INTERVAL_SECONDS
  bleLiveState.lastSyncSummary = ''
  bleLiveState.errorMessage = ''
}

function startSyncCountdownTimer(): void {
  clearSyncTimer()
  bleLiveState.nextSyncSeconds = SYNC_INTERVAL_SECONDS
  countdownTimer = setInterval(() => {
    if (bleLiveState.phase !== 'connected') {
      clearSyncTimer()
      return
    }
    if (bleLiveState.nextSyncSeconds <= 1) {
      bleLiveState.nextSyncSeconds = SYNC_INTERVAL_SECONDS
      void flushPendingSamples('periodic')
    } else {
      bleLiveState.nextSyncSeconds -= 1
    }
  }, 1000)
}

async function flushPendingSamples(reason: 'periodic' | 'abnormal' | 'manual' | 'disconnect'): Promise<void> {
  if (flushInFlight || bleLiveState.boundDeviceId === null) {
    return
  }

  let targetBpm: number | null = null
  let measuredAtMs = Date.now()

  if (pendingSamples.length > 0) {
    const batch = pendingSamples.slice()
    pendingSamples = []
    if (reason === 'abnormal') {
      const latest = batch[batch.length - 1]
      targetBpm = latest.bpm
      measuredAtMs = latest.sampledAt
    } else {
      const sum = batch.reduce((acc, item) => acc + item.bpm, 0)
      targetBpm = Math.round(sum / batch.length)
      measuredAtMs = batch[batch.length - 1].sampledAt
    }
  } else if (reason === 'manual' && bleLiveState.currentBpm !== null && bleLiveState.contactDetected) {
    targetBpm = bleLiveState.currentBpm
  }

  if (targetBpm === null || targetBpm < 30 || targetBpm > 240) {
    return
  }

  flushInFlight = true
  bleLiveState.syncing = true
  try {
    const result = await syncDeviceData(bleLiveState.boundDeviceId, {
      sourceType: 'DEVICE_SYNC',
      metrics: [
        {
          metricType: 'HEART_RATE',
          valuePrimary: targetBpm,
          measuredAt: formatDateTimeForBackend(measuredAtMs),
        },
      ],
    })
    bleLiveState.lastSyncAt = result.syncedAt
    bleLiveState.lastSyncSummary = result.syncSummary
    bleLiveState.lastSyncedDevice = result.device
    if (result.triggeredWarnings && result.triggeredWarnings.length > 0) {
      const first = result.triggeredWarnings[0]
      bleLiveState.latestWarning = {
        id: first.id,
        title: first.title,
        triggerValue: first.triggerValue,
      }
    }
  } catch {
    // 网络或服务端失败时保留最后状态提示，避免重复弹窗轰炸
    if (reason === 'manual') {
      bleLiveState.errorMessage = '心率同步至服务端失败，请检查网络连接'
    }
  } finally {
    flushInFlight = false
    bleLiveState.syncing = false
  }
}

function handleHeartRatePacket(packet: HeartRatePacket): void {
  bleLiveState.contactDetected = packet.contactDetected
  bleLiveState.lastSampleTime = formatTimeHmS(packet.sampledAt)

  if (!packet.contactDetected || packet.bpm <= 0) {
    bleLiveState.currentBpm = null
    abnormalStreak = 0
    return
  }

  bleLiveState.currentBpm = packet.bpm

  const nextSamples = bleLiveState.samples.concat({
    timeLabel: bleLiveState.lastSampleTime,
    bpm: packet.bpm,
    sampledAt: packet.sampledAt,
  })
  bleLiveState.samples =
    nextSamples.length > MAX_CHART_POINTS
      ? nextSamples.slice(nextSamples.length - MAX_CHART_POINTS)
      : nextSamples

  pendingSamples.push(packet)

  const isAbnormal = packet.bpm < ABNORMAL_LOW_BPM || packet.bpm > ABNORMAL_HIGH_BPM
  if (isAbnormal) {
    abnormalStreak += 1
    if (
      abnormalStreak >= ABNORMAL_STREAK_LIMIT
      && packet.sampledAt - lastAbnormalSyncTimestamp >= ABNORMAL_DEBOUNCE_MS
    ) {
      lastAbnormalSyncTimestamp = packet.sampledAt
      abnormalStreak = 0
      bleLiveState.nextSyncSeconds = SYNC_INTERVAL_SECONDS
      void flushPendingSamples('abnormal')
    }
  } else {
    abnormalStreak = 0
  }
}

function createAdapterCallbacks(): BleAdapterCallbacks {
  return {
    onHeartRate: handleHeartRatePacket,
    onBatteryLevel: (level: number) => {
      bleLiveState.batteryLevel = level
    },
    onDisconnected: (reason: string) => {
      clearSyncTimer()
      const boundId = bleLiveState.boundDeviceId
      if (pendingSamples.length > 0 && boundId !== null) {
        void flushPendingSamples('disconnect')
      }
      bleLiveState.phase = 'disconnected'
      bleLiveState.currentBpm = null
      bleLiveState.errorMessage = reason
      if (boundId !== null) {
        void updateDeviceConnection(boundId, { action: 'DISCONNECT' }).catch(() => {
          // 断连同步失败不阻塞本地状态回落
        })
      }
    },
  }
}

/**
 * 检测当前平台是否支持真实 BLE 心率直连
 */
export function checkBleSupport(): BleSupportCheckResult {
  // #ifdef H5
  return checkWebBluetoothSupport()
  // #endif

  // #ifdef MP-WEIXIN
  return checkWxBleSupport()
  // #endif

  // #ifndef H5
  // #ifndef MP-WEIXIN
  return {
    supported: false,
    platform: 'UNSUPPORTED',
    reason: '当前运行环境不支持蓝牙直连，可使用模拟设备模式演示',
  }
  // #endif
  // #endif
}

/**
 * H5 端直接触发浏览器设备选择并建立真实 BLE 心率通道
 */
export async function connectH5RealBand(): Promise<BleConnectedDeviceInfo> {
  resetTelemetryData()
  bleLiveState.phase = 'connecting'
  try {
    const info = await connectH5HeartRateDevice(createAdapterCallbacks())
    bleLiveState.bleDeviceSn = info.deviceSn
    bleLiveState.bleDeviceName = info.deviceName
    bleLiveState.batteryLevel = info.batteryLevel
    bleLiveState.phase = 'connected'
    startSyncCountdownTimer()
    return info
  } catch (err) {
    clearSyncTimer()
    bleLiveState.phase = 'idle'
    const msg = err instanceof Error ? err.message : '未能建立手环蓝牙连接'
    bleLiveState.errorMessage = msg
    throw err
  }
}

/**
 * 微信小程序端启动附近心率广播设备扫描
 */
export async function startWxBandDiscovery(
  onDeviceFound: (device: BleDiscoveredDevice) => void,
): Promise<void> {
  await startWxHeartRateDiscovery(onDeviceFound)
}

/**
 * 微信小程序端停止蓝牙扫描
 */
export function stopWxBandDiscovery(): void {
  stopWxHeartRateDiscovery()
}

/**
 * 微信小程序端选定扫描到的设备并建立真实 BLE 心率通道
 */
export async function connectWxRealBand(
  deviceId: string,
  deviceName: string,
): Promise<BleConnectedDeviceInfo> {
  resetTelemetryData()
  bleLiveState.phase = 'connecting'
  try {
    const info = await connectWxHeartRateDevice(deviceId, deviceName, createAdapterCallbacks())
    bleLiveState.bleDeviceSn = info.deviceSn
    bleLiveState.bleDeviceName = info.deviceName
    bleLiveState.batteryLevel = info.batteryLevel
    bleLiveState.phase = 'connected'
    startSyncCountdownTimer()
    return info
  } catch (err) {
    clearSyncTimer()
    bleLiveState.phase = 'idle'
    const msg = err instanceof Error ? err.message : '未能建立手环蓝牙连接'
    bleLiveState.errorMessage = msg
    throw err
  }
}

/**
 * 将已成功握手的真实 BLE 会话关联到后端绑定设备 ID
 */
export function attachBoundBleDevice(userDeviceId: number, aliasName: string): void {
  bleLiveState.boundDeviceId = userDeviceId
  if (aliasName.trim()) {
    bleLiveState.bleDeviceName = aliasName.trim()
  }
}

/**
 * 立即触发一次实测心率同步上报
 */
export async function syncBleHeartRateNow(): Promise<boolean> {
  if (bleLiveState.phase !== 'connected' || bleLiveState.boundDeviceId === null) {
    return false
  }
  if (pendingSamples.length === 0 && (bleLiveState.currentBpm === null || !bleLiveState.contactDetected)) {
    return false
  }
  bleLiveState.nextSyncSeconds = SYNC_INTERVAL_SECONDS
  await flushPendingSamples('manual')
  return true
}

/**
 * 主动断开当前 BLE 实时连接（断开前可选刷出尾包并通知后端）
 */
export async function disconnectBleSession(notifyBackend = true): Promise<void> {
  clearSyncTimer()
  const boundId = bleLiveState.boundDeviceId
  if (pendingSamples.length > 0 && boundId !== null) {
    await flushPendingSamples('disconnect')
  }

  // #ifdef H5
  await disconnectH5HeartRateDevice()
  // #endif
  // #ifdef MP-WEIXIN
  await disconnectWxHeartRateDevice()
  // #endif

  bleLiveState.phase = 'disconnected'
  bleLiveState.currentBpm = null
  if (notifyBackend && boundId !== null) {
    try {
      const updated = await updateDeviceConnection(boundId, { action: 'DISCONNECT' })
      bleLiveState.lastSyncedDevice = updated
    } catch {
      // 忽略后端通知错误，确保本地已断开
    }
  }
}

/**
 * 清除最近消费过的预警提醒标记
 */
export function clearLatestBleWarning(): void {
  bleLiveState.latestWarning = null
}
