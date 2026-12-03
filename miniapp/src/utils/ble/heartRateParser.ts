import type { HeartRatePacket } from '@/utils/ble/types'

/** 跨平台蓝牙特征值原始数据兼容输入 */
export type BleRawBuffer = ArrayBuffer | ArrayBufferView | number[]

function toDataView(raw: BleRawBuffer): DataView {
  if (raw instanceof DataView) {
    return raw
  }
  if (ArrayBuffer.isView(raw)) {
    return new DataView(raw.buffer, raw.byteOffset, raw.byteLength)
  }
  if (Array.isArray(raw)) {
    return new DataView(Uint8Array.from(raw).buffer)
  }
  return new DataView(raw)
}

/**
 * 解析标准 BLE 心率测量特征值（UUID: 0x2A37）的二进制数据包
 *
 * 规范位定义：
 * - Byte 0 bit 0：0 表示心率为 Uint8（Byte 1），1 表示心率为 Uint16 小端序（Byte 1~2）
 * - Byte 0 bit 1~2：皮肤接触检测状态，等于 2 表示支持检测且当前未佩戴接触
 *
 * @param raw 手环推送的原始二进制缓冲区或字节数组
 * @returns 解析后的心率值、接触状态与采样时间戳
 */
export function parseHeartRatePacket(raw: BleRawBuffer): HeartRatePacket {
  const view = toDataView(raw)
  if (view.byteLength < 2) {
    throw new Error('无效的蓝牙心率数据包长度')
  }

  const flags = view.getUint8(0)
  const isUint16 = (flags & 0x01) === 1
  if (isUint16 && view.byteLength < 3) {
    throw new Error('16 位心率数据包长度不足')
  }

  const bpm = isUint16 ? view.getUint16(1, true) : view.getUint8(1)
  const contactBits = (flags >> 1) & 0x03
  const contactDetected = contactBits !== 2

  return {
    bpm,
    contactDetected,
    sampledAt: Date.now(),
  }
}

/**
 * 解析标准 BLE 电池电量特征值（UUID: 0x2A19）
 *
 * @param raw 读取到的电量缓冲区或字节数组
 * @returns 电量百分比（0~100），异常数据返回 null
 */
export function parseBatteryLevel(raw: BleRawBuffer): number | null {
  const view = toDataView(raw)
  if (view.byteLength < 1) {
    return null
  }
  const level = view.getUint8(0)
  if (level < 0 || level > 100) {
    return null
  }
  return level
}

function pad2(num: number): string {
  return num < 10 ? `0${num}` : `${num}`
}

/**
 * 格式化实时心率横轴展示时间（HH:mm:ss）
 *
 * @param timestamp 毫秒时间戳
 * @returns 时分秒文本
 */
export function formatTimeHmS(timestamp: number): string {
  const d = new Date(timestamp)
  return `${pad2(d.getHours())}:${pad2(d.getMinutes())}:${pad2(d.getSeconds())}`
}

/**
 * 格式化为后端接口约定的采样时间字符串（yyyy-MM-dd HH:mm:ss）
 *
 * @param timestamp 毫秒时间戳
 * @returns 标准日期时间文本
 */
export function formatDateTimeForBackend(timestamp: number): string {
  const d = new Date(timestamp)
  const year = d.getFullYear()
  const month = pad2(d.getMonth() + 1)
  const day = pad2(d.getDate())
  return `${year}-${month}-${day} ${pad2(d.getHours())}:${pad2(d.getMinutes())}:${pad2(d.getSeconds())}`
}
