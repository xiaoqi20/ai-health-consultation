<script setup lang="ts">
import { onShow, onUnload } from '@dcloudio/uni-app'
import { computed, ref, watch } from 'vue'
import {
  deleteDevice,
  getUserDevices,
  renameDevice,
  syncDeviceData,
  updateDeviceConnection,
} from '@/api/device'
import AppNavBar from '@/components/AppNavBar.vue'
import HeartRateLiveChart from '@/components/HeartRateLiveChart.vue'
import PageState from '@/components/PageState.vue'
import type { DeviceConnectStatus, UserDeviceVO } from '@/types/device'
import { isRealBleHeartRateDevice } from '@/types/device'
import {
  attachBoundBleDevice,
  bleLiveState,
  checkBleSupport,
  clearLatestBleWarning,
  connectH5RealBand,
  connectWxRealBand,
  disconnectBleSession,
  startWxBandDiscovery,
  stopWxBandDiscovery,
  syncBleHeartRateNow,
} from '@/utils/ble/bleHeartRateManager'
import type { BleDiscoveredDevice, BleSupportCheckResult } from '@/utils/ble/types'
import {
  checkBluetoothAccess,
  formatRelativeSyncTime,
  openSystemBluetoothSetting,
} from '@/utils/bluetooth'
import {
  ICON_DEVICE_BP,
  ICON_DEVICE_GLUCOSE,
  ICON_DEVICE_OXIMETER,
  ICON_DEVICE_SCALE,
  ICON_DEVICE_WATCH,
  ICON_MORE_VERTICAL,
  ICON_PLUS_WHITE,
} from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '设备管理',
  },
})

const PAGE_STEP = 6

const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const devices = ref<UserDeviceVO[]>([])
const visibleCount = ref<number>(PAGE_STEP)

const activeDevice = ref<UserDeviceVO | null>(null)
const showActionSheet = ref<boolean>(false)
const operatingId = ref<number | null>(null)
const syncingId = ref<number | null>(null)

// 重命名弹窗状态
const showRenameDialog = ref<boolean>(false)
const renameValue = ref<string>('')
const renameSubmitting = ref<boolean>(false)

// 重新连接前蓝牙权限说明弹窗（DEV-04）
const showPermissionDialog = ref<boolean>(false)
const pendingReconnectDevice = ref<UserDeviceVO | null>(null)
const showSettingGuide = ref<boolean>(false)
const settingGuideMsg = ref<string>('')

// 删除确认弹窗（DEV-03：明确勾选是否同时清理历史测量记录）
const showDeleteDialog = ref<boolean>(false)
const deleteHistoryChecked = ref<boolean>(false)
const deleting = ref<boolean>(false)

// 同步触发健康预警后的提醒弹窗
const triggeredWarningId = ref<number | null>(null)
const triggeredWarningTitle = ref<string>('')

// 实时蓝牙手环看板与小程序选设备弹窗状态
const bleSupportInfo = ref<BleSupportCheckResult>(checkBleSupport())
const connectingRealBand = ref<boolean>(false)
const showWxScanModal = ref<boolean>(false)
const wxScanning = ref<boolean>(false)
const wxDiscoveredDevices = ref<BleDiscoveredDevice[]>([])
const wxConnectingDeviceId = ref<string>('')

const displayedDevices = computed(() => devices.value.slice(0, visibleCount.value))
const hasMoreDevices = computed(() => visibleCount.value < devices.value.length)

/** 当前用户已绑定的真实 BLE 心率手环（小米手环 9 Pro） */
const realBandDevice = computed<UserDeviceVO | null>(
  () => devices.value.find((dev) => isRealBleHeartRateDevice(dev.modelName)) ?? null,
)

/** 是否处于真实蓝牙实时心率监听状态 */
const isRealBandLiveConnected = computed<boolean>(() => {
  if (bleLiveState.phase !== 'connected') return false
  if (!realBandDevice.value) return true
  return bleLiveState.boundDeviceId === null || bleLiveState.boundDeviceId === realBandDevice.value.id
})

const liveHeartRateStatus = computed<{ label: string; cls: string }>(() => {
  const bpm = bleLiveState.currentBpm
  if (bpm === null) {
    return {
      label: bleLiveState.contactDetected ? '等待信号' : '未佩戴检测中',
      cls: 'is-muted',
    }
  }
  if (bpm < 50) {
    return { label: '心率偏低', cls: 'is-warn' }
  }
  if (bpm > 120) {
    return { label: '心率偏高', cls: 'is-danger' }
  }
  return { label: '心率平稳', cls: 'is-normal' }
})

function resolveDeviceIcon(category: string): string {
  switch (category) {
    case 'SMART_WATCH':
      return ICON_DEVICE_WATCH
    case 'SCALE':
      return ICON_DEVICE_SCALE
    case 'BLOOD_PRESSURE':
      return ICON_DEVICE_BP
    case 'GLUCOMETER':
      return ICON_DEVICE_GLUCOSE
    case 'OXIMETER':
      return ICON_DEVICE_OXIMETER
    default:
      return ICON_DEVICE_WATCH
  }
}

function resolveStatusDotClass(status: DeviceConnectStatus): string {
  switch (status) {
    case 'CONNECTED':
      return 'is-connected'
    case 'CONNECTING':
      return 'is-connecting'
    case 'FAILED':
      return 'is-failed'
    default:
      return 'is-offline'
  }
}

function resolveStatusLine(dev: UserDeviceVO): string {
  if (syncingId.value === dev.id) {
    return '正在同步最新数据...'
  }
  if (isRealBleHeartRateDevice(dev.modelName)) {
    if (isRealBandLiveConnected.value && bleLiveState.boundDeviceId === dev.id) {
      const bpmText = bleLiveState.currentBpm !== null ? `实时 ${bleLiveState.currentBpm} bpm` : '实时通道已开启'
      const syncText = dev.lastSyncAt ? formatRelativeSyncTime(dev.lastSyncAt) : '待同步'
      return `${bpmText} · ${syncText}`
    }
    if (dev.connectStatus === 'CONNECTED') {
      const syncText = dev.lastSyncAt ? formatRelativeSyncTime(dev.lastSyncAt) : '已绑定'
      return `已绑定（实时通道待连接） · ${syncText}`
    }
  }
  if (dev.connectStatus === 'CONNECTING') {
    return '正在连接中，请保持设备靠近手机...'
  }
  if (dev.connectStatus === 'CONNECTED') {
    const syncText = dev.lastSyncAt ? formatRelativeSyncTime(dev.lastSyncAt) : '已绑定待同步'
    return `已连接 · ${syncText}`
  }
  if (dev.connectStatus === 'FAILED') {
    return '连接失败 · 请检查蓝牙后在右侧菜单重试'
  }
  return '未连接 · 点击右侧菜单重新连接'
}

async function fetchDevices(showSkeleton = true): Promise<void> {
  if (showSkeleton) {
    loading.value = true
  }
  loadError.value = false
  try {
    devices.value = await getUserDevices()
    if (realBandDevice.value && bleLiveState.phase === 'connected') {
      attachBoundBleDevice(realBandDevice.value.id, realBandDevice.value.aliasName)
    }
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onShow(() => {
  bleSupportInfo.value = checkBleSupport()
  void fetchDevices(devices.value.length === 0)
})

onUnload(() => {
  stopWxBandDiscovery()
})

watch(
  () => bleLiveState.lastSyncedDevice,
  (updated) => {
    if (updated) {
      replaceDeviceInList(updated)
    }
  },
)

watch(
  () => bleLiveState.latestWarning,
  (warning) => {
    if (warning) {
      triggeredWarningId.value = warning.id
      triggeredWarningTitle.value = `${warning.title}（${warning.triggerValue}）`
      clearLatestBleWarning()
    }
  },
)

function handleLoadMore(): void {
  if (hasMoreDevices.value) {
    visibleCount.value += PAGE_STEP
  } else {
    uni.showToast({ title: '已显示全部已绑定设备', icon: 'none' })
  }
}

function goAddDevice(): void {
  uni.navigateTo({ url: '/pages-sub/devices/add' })
}

function openActionSheet(dev: UserDeviceVO): void {
  if (operatingId.value === dev.id || syncingId.value === dev.id) {
    return
  }
  activeDevice.value = dev
  showActionSheet.value = true
}

function closeActionSheet(): void {
  showActionSheet.value = false
}

function replaceDeviceInList(updated: UserDeviceVO): void {
  const idx = devices.value.findIndex((item) => item.id === updated.id)
  if (idx >= 0) {
    devices.value[idx] = updated
  } else {
    devices.value.unshift(updated)
  }
  if (activeDevice.value?.id === updated.id) {
    activeDevice.value = updated
  }
}

/** 同步数据（DEV-03） */
async function handleSyncData(): Promise<void> {
  const dev = activeDevice.value
  if (!dev) return
  closeActionSheet()

  if (isRealBleHeartRateDevice(dev.modelName)) {
    if (!isRealBandLiveConnected.value) {
      uni.showToast({ title: '请先点击上方“连接实时手环”建立蓝牙通道', icon: 'none' })
      return
    }
    const ok = await syncBleHeartRateNow()
    uni.showToast({
      title: ok ? (bleLiveState.lastSyncSummary || '实时心率同步完成') : '暂无有效佩戴心率采样点',
      icon: 'none',
      duration: 2400,
    })
    return
  }

  if (dev.connectStatus !== 'CONNECTED') {
    uni.showToast({ title: '设备尚未连接，请先在菜单中重新连接', icon: 'none' })
    return
  }

  syncingId.value = dev.id
  try {
    const result = await syncDeviceData(dev.id, {})
    replaceDeviceInList(result.device)
    uni.showToast({
      title: result.syncSummary || `「${dev.aliasName}」同步完成`,
      icon: 'none',
      duration: 2400,
    })
    if (result.triggeredWarnings && result.triggeredWarnings.length > 0) {
      const firstWarning = result.triggeredWarnings[0]
      triggeredWarningId.value = firstWarning.id
      triggeredWarningTitle.value = `${firstWarning.title}（${firstWarning.triggerValue}）`
    }
  } catch {
    // 全局拦截器已给出真实失败提示，保持设备真实状态不变
  } finally {
    syncingId.value = null
  }
}

/** 打开重命名弹窗（DEV-03） */
function openRenameDialog(): void {
  const dev = activeDevice.value
  if (!dev) return
  closeActionSheet()
  renameValue.value = dev.aliasName
  showRenameDialog.value = true
}

function closeRenameDialog(): void {
  if (renameSubmitting.value) return
  showRenameDialog.value = false
}

async function confirmRename(): Promise<void> {
  const dev = activeDevice.value
  if (!dev || renameSubmitting.value) return
  const nextName = renameValue.value.trim()
  if (!nextName) {
    uni.showToast({ title: '设备名称不能为空', icon: 'none' })
    return
  }
  if (nextName.length > 30) {
    uni.showToast({ title: '设备名称不能超过 30 个字符', icon: 'none' })
    return
  }

  renameSubmitting.value = true
  try {
    const updated = await renameDevice(dev.id, { aliasName: nextName })
    replaceDeviceInList(updated)
    showRenameDialog.value = false
    uni.showToast({ title: '设备已重命名', icon: 'success' })
  } catch {
    // 拦截器提示
  } finally {
    renameSubmitting.value = false
  }
}

/** 切换连接状态：断开直接请求，重连前先做蓝牙权限说明（DEV-02, DEV-03, DEV-04） */
async function handleToggleConnection(): Promise<void> {
  const dev = activeDevice.value
  if (!dev) return
  closeActionSheet()

  if (dev.connectStatus === 'CONNECTED') {
    operatingId.value = dev.id
    try {
      if (isRealBleHeartRateDevice(dev.modelName) && isRealBandLiveConnected.value) {
        await disconnectBleSession(false)
      }
      const updated = await updateDeviceConnection(dev.id, { action: 'DISCONNECT' })
      replaceDeviceInList(updated)
      uni.showToast({ title: `已断开 ${updated.aliasName}`, icon: 'none' })
    } catch {
      // 保持真实状态不假装断开成功
    } finally {
      operatingId.value = null
    }
    return
  }

  if (isRealBleHeartRateDevice(dev.modelName)) {
    await handleQuickConnectRealBand()
    return
  }

  pendingReconnectDevice.value = dev
  showPermissionDialog.value = true
}

/** 实时蓝牙看板：一键建立或恢复真实 BLE 心率通道 */
async function handleQuickConnectRealBand(): Promise<void> {
  const target = realBandDevice.value
  if (!target || connectingRealBand.value) return

  const support = checkBleSupport()
  bleSupportInfo.value = support
  if (!support.supported) {
    uni.showToast({ title: support.reason, icon: 'none', duration: 2800 })
    return
  }

  if (support.platform === 'H5') {
    connectingRealBand.value = true
    try {
      // 必须同步触发 Web Bluetooth 选择弹窗
      const info = await connectH5RealBand()
      const updated = await updateDeviceConnection(target.id, {
        action: 'CONNECT',
        permissionGranted: true,
        deviceSn: info.deviceSn,
      })
      attachBoundBleDevice(updated.id, updated.aliasName)
      replaceDeviceInList(updated)
      uni.showToast({ title: `已恢复实时心率连接`, icon: 'success' })
    } catch (err) {
      const msg = err instanceof Error ? err.message : '未能建立实时心率连接'
      const cancelled = msg.includes('User cancelled') || msg.includes('cancelled')
      uni.showToast({
        title: cancelled ? '已取消选择手环' : msg,
        icon: 'none',
        duration: 2600,
      })
    } finally {
      connectingRealBand.value = false
    }
    return
  }

  if (support.platform === 'MP_WEIXIN') {
    const access = await checkBluetoothAccess()
    if (!access.granted) {
      if (access.needSetting) {
        settingGuideMsg.value = access.message
        showSettingGuide.value = true
      } else {
        uni.showToast({ title: access.message, icon: 'none' })
      }
      return
    }
    wxDiscoveredDevices.value = []
    showWxScanModal.value = true
    wxScanning.value = true
    try {
      await startWxBandDiscovery((dev) => {
        const idx = wxDiscoveredDevices.value.findIndex((item) => item.deviceId === dev.deviceId)
        if (idx >= 0) {
          wxDiscoveredDevices.value[idx] = dev
        } else {
          wxDiscoveredDevices.value.push(dev)
        }
      })
    } catch (err) {
      const msg = err instanceof Error ? err.message : '启动蓝牙扫描失败'
      uni.showToast({ title: msg, icon: 'none' })
      wxScanning.value = false
    }
  }
}

function closeWxScanModal(): void {
  stopWxBandDiscovery()
  wxScanning.value = false
  showWxScanModal.value = false
}

async function handleSelectWxDevice(dev: BleDiscoveredDevice): Promise<void> {
  const target = realBandDevice.value
  if (!target || wxConnectingDeviceId.value) return
  wxConnectingDeviceId.value = dev.deviceId
  try {
    const info = await connectWxRealBand(dev.deviceId, dev.name)
    const updated = await updateDeviceConnection(target.id, {
      action: 'CONNECT',
      permissionGranted: true,
      deviceSn: info.deviceSn,
    })
    attachBoundBleDevice(updated.id, updated.aliasName)
    replaceDeviceInList(updated)
    closeWxScanModal()
    uni.showToast({ title: `已恢复实时心率连接`, icon: 'success' })
  } catch (err) {
    const msg = err instanceof Error ? err.message : '连接手环失败'
    uni.showToast({ title: msg, icon: 'none', duration: 2600 })
  } finally {
    wxConnectingDeviceId.value = ''
  }
}

async function handleLiveManualSync(): Promise<void> {
  if (!isRealBandLiveConnected.value || bleLiveState.syncing) return
  const ok = await syncBleHeartRateNow()
  uni.showToast({
    title: ok ? (bleLiveState.lastSyncSummary || '已同步实时心率') : '暂无有效采样点，请佩戴手环后稍候',
    icon: 'none',
    duration: 2400,
  })
}

async function handleLiveDisconnect(): Promise<void> {
  await disconnectBleSession(true)
  uni.showToast({ title: '已断开手环实时连接', icon: 'none' })
}

function handleRejectPermission(): void {
  showPermissionDialog.value = false
  pendingReconnectDevice.value = null
  uni.showToast({
    title: '未授予蓝牙权限，设备保持未连接状态',
    icon: 'none',
  })
}

async function handleAllowAndReconnect(): Promise<void> {
  const dev = pendingReconnectDevice.value
  if (!dev) return
  showPermissionDialog.value = false

  const prevStatus = dev.connectStatus
  operatingId.value = dev.id
  // 进入真实的“连接中”过渡状态
  replaceDeviceInList({ ...dev, connectStatus: 'CONNECTING', connectStatusLabel: '连接中' })

  try {
    const access = await checkBluetoothAccess()
    if (!access.granted) {
      replaceDeviceInList({
        ...dev,
        connectStatus: prevStatus,
      })
      if (access.needSetting) {
        settingGuideMsg.value = access.message
        showSettingGuide.value = true
      } else {
        uni.showToast({ title: access.message, icon: 'none' })
      }
      return
    }

    const updated = await updateDeviceConnection(dev.id, {
      action: 'CONNECT',
      permissionGranted: true,
    })
    replaceDeviceInList(updated)
    if (updated.connectStatus === 'CONNECTED') {
      uni.showToast({ title: `已重新连接 ${updated.aliasName}`, icon: 'success' })
    } else {
      uni.showToast({ title: '设备连接失败，请确认设备处于配对状态后重试', icon: 'none' })
    }
  } catch {
    replaceDeviceInList({ ...dev, connectStatus: prevStatus })
  } finally {
    operatingId.value = null
    pendingReconnectDevice.value = null
  }
}

async function handleOpenSetting(): Promise<void> {
  showSettingGuide.value = false
  const granted = await openSystemBluetoothSetting()
  if (granted) {
    uni.showToast({ title: '蓝牙权限已开启，请重新点击连接', icon: 'none' })
  }
}

/** 打开删除二次确认弹窗（DEV-03） */
function openDeleteDialog(): void {
  if (!activeDevice.value) return
  closeActionSheet()
  deleteHistoryChecked.value = false
  showDeleteDialog.value = true
}

function closeDeleteDialog(): void {
  if (deleting.value) return
  showDeleteDialog.value = false
}

async function confirmDelete(): Promise<void> {
  const dev = activeDevice.value
  if (!dev || deleting.value) return

  deleting.value = true
  try {
    if (isRealBleHeartRateDevice(dev.modelName) && isRealBandLiveConnected.value) {
      await disconnectBleSession(false)
    }
    await deleteDevice(dev.id, deleteHistoryChecked.value)
    devices.value = devices.value.filter((item) => item.id !== dev.id)
    showDeleteDialog.value = false
    activeDevice.value = null
    uni.showToast({
      title: deleteHistoryChecked.value ? '已删除设备及相关测量记录' : '已移除设备（历史数据已保留）',
      icon: 'none',
    })
  } catch {
    // 失败时保留原设备记录不变
  } finally {
    deleting.value = false
  }
}

function goWarningDetail(): void {
  const id = triggeredWarningId.value
  triggeredWarningId.value = null
  if (id) {
    uni.navigateTo({ url: `/pages-sub/warning/detail?id=${id}` })
  }
}
</script>

<template>
  <view class="page-shell devices-page">
    <AppNavBar title="设备管理" :show-back="true" />

    <scroll-view scroll-y class="dev-scroll">
      <PageState
        v-if="loading"
        status="loading"
        message="正在获取已绑定设备..."
      />

      <PageState
        v-else-if="loadError"
        status="error"
        message="加载设备列表失败，请稍后重试"
        @retry="fetchDevices(true)"
      />

      <PageState
        v-else-if="devices.length === 0"
        status="empty"
        message="暂无已绑定设备，点击下方“+ 添加”绑定兼容监测设备"
      />

      <view v-else class="dev-list-wrap">
        <!-- 小米手环 9 Pro 实时心率监测看板 -->
        <view v-if="realBandDevice || isRealBandLiveConnected" class="live-hr-card">
          <view class="live-hr-head">
            <view class="live-hr-title-row">
              <view class="live-hr-dot" :class="{ active: isRealBandLiveConnected }" />
              <text class="live-hr-title">
                {{ realBandDevice?.aliasName || bleLiveState.bleDeviceName || 'Xiaomi Smart Band 9 Pro' }}
              </text>
            </view>
            <view class="live-hr-badges">
              <text v-if="isRealBandLiveConnected && bleLiveState.batteryLevel !== null" class="live-badge">
                电量 {{ bleLiveState.batteryLevel }}%
              </text>
              <text class="live-badge" :class="liveHeartRateStatus.cls">
                {{ isRealBandLiveConnected ? liveHeartRateStatus.label : '通道未连接' }}
              </text>
            </view>
          </view>

          <view v-if="isRealBandLiveConnected" class="live-hr-body">
            <view class="live-hr-value-row">
              <view class="live-hr-main">
                <text class="live-hr-number">
                  {{ bleLiveState.currentBpm !== null ? bleLiveState.currentBpm : '--' }}
                </text>
                <text class="live-hr-unit">bpm</text>
              </view>
              <view class="live-hr-meta">
                <view>佩戴状态：{{ bleLiveState.contactDetected ? '已佩戴贴合' : '检测到离腕/待贴合' }}</view>
                <view>
                  {{ bleLiveState.syncing ? '正在同步至健康档案...' : `自动同步：${bleLiveState.nextSyncSeconds}s 后` }}
                </view>
              </view>
            </view>

            <HeartRateLiveChart :points="bleLiveState.samples" :height-px="160" />

            <view class="live-hr-actions">
              <button
                class="btn-reset live-action-btn primary"
                :disabled="bleLiveState.syncing"
                @click="handleLiveManualSync"
              >
                {{ bleLiveState.syncing ? '同步中...' : '立即同步' }}
              </button>
              <button class="btn-reset live-action-btn" @click="handleLiveDisconnect">
                断开蓝牙
              </button>
            </view>
            <view class="live-hr-disclaimer">
              手环实时心率与预警提示仅供日常健康参考，不能替代执业医生临床诊断。
            </view>
          </view>

          <view v-else class="live-hr-offline">
            <view class="live-offline-tip">
              {{
                bleSupportInfo.supported
                  ? '当前页面尚未建立实时蓝牙通道，点击下方按钮连接小米手环 9 Pro 即可查看每秒心率波形。'
                  : bleSupportInfo.reason
              }}
            </view>
            <button
              class="btn-reset live-connect-btn"
              :disabled="connectingRealBand || !bleSupportInfo.supported"
              @click="handleQuickConnectRealBand"
            >
              {{ connectingRealBand ? '正在连接手环...' : '连接实时手环' }}
            </button>
          </view>
        </view>

        <view
          v-for="dev in displayedDevices"
          :key="dev.id"
          class="dev-card"
        >
          <view class="dev-avatar">
            <image class="dev-avatar-icon" :src="resolveDeviceIcon(dev.category)" mode="aspectFit" />
          </view>

          <view class="dev-info">
            <view class="dev-name">{{ dev.aliasName }}</view>
            <view class="dev-status">
              <view class="dev-dot" :class="resolveStatusDotClass(dev.connectStatus)" />
              <text class="dev-status-text">{{ resolveStatusLine(dev) }}</text>
            </view>
          </view>

          <button
            class="btn-reset dev-more-btn"
            aria-label="设备操作"
            @click="openActionSheet(dev)"
          >
            <image class="dev-more-icon" :src="ICON_MORE_VERTICAL" mode="aspectFit" />
          </button>
        </view>

        <view class="dev-load-more" @click="handleLoadMore">
          {{ hasMoreDevices ? '点击加载更多' : '已显示全部已绑定设备' }}
        </view>
      </view>

      <view class="dev-bottom-spacer" />
    </scroll-view>

    <!-- 底部全宽添加按钮（1:1 复刻原型 45） -->
    <view class="dev-footer">
      <button class="btn btn-primary dev-add-btn" @click="goAddDevice">
        <image class="dev-add-plus" :src="ICON_PLUS_WHITE" mode="aspectFit" />
        <text>添加</text>
      </button>
    </view>

    <!-- 原型 46：设备操作底部 ActionSheet -->
    <view v-if="showActionSheet" class="sheet-mask" @click="closeActionSheet">
      <view class="action-sheet" @click.stop>
        <view class="action-sheet-group">
          <button class="btn-reset action-sheet-item" @click="handleSyncData">
            同步数据
          </button>
          <button class="btn-reset action-sheet-item" @click="openRenameDialog">
            重命名
          </button>
          <button class="btn-reset action-sheet-item" @click="handleToggleConnection">
            {{ activeDevice?.connectStatus === 'CONNECTED' ? '断开连接' : '重新连接' }}
          </button>
          <button class="btn-reset action-sheet-item danger" @click="openDeleteDialog">
            删除
          </button>
        </view>
        <button class="btn-reset action-sheet-cancel" @click="closeActionSheet">
          取消
        </button>
      </view>
    </view>

    <!-- 重命名弹窗 -->
    <view v-if="showRenameDialog" class="dialog-mask" @click="closeRenameDialog">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">重命名设备</view>
          <view class="dialog-desc">请输入新的设备显示名称（最多 30 字）</view>
          <input
            v-model="renameValue"
            class="rename-input"
            type="text"
            :maxlength="30"
            placeholder="请输入设备名称"
          />
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="closeRenameDialog">取消</button>
          <button class="dialog-btn primary" @click="confirmRename">
            {{ renameSubmitting ? '保存中...' : '确定' }}
          </button>
        </view>
      </view>
    </view>

    <!-- 重连前蓝牙与健康数据权限说明弹窗（DEV-04） -->
    <view v-if="showPermissionDialog" class="dialog-mask" @click="handleRejectPermission">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body perm-dialog-body">
          <view class="dialog-title">蓝牙与健康数据授权说明</view>
          <view class="perm-desc">
            连接「{{ pendingReconnectDevice?.aliasName }}」需要使用系统蓝牙搜索设备，并同步设备测量数据至个人健康趋势，仅用于本人健康监测记录。
          </view>
          <view v-if="pendingReconnectDevice?.connectGuide" class="perm-guide-box">
            <view class="perm-guide-title">连接提示</view>
            <text class="perm-guide-text">{{ pendingReconnectDevice.connectGuide }}</text>
          </view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="handleRejectPermission">拒绝授权</button>
          <button class="dialog-btn primary" @click="handleAllowAndReconnect">允许并连接</button>
        </view>
      </view>
    </view>

    <!-- 权限被拒绝后引导前往设置弹窗 -->
    <view v-if="showSettingGuide" class="dialog-mask" @click="showSettingGuide = false">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">需要开启蓝牙权限</view>
          <view class="dialog-desc">{{ settingGuideMsg }}</view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="showSettingGuide = false">暂不开启</button>
          <button class="dialog-btn primary" @click="handleOpenSetting">去设置</button>
        </view>
      </view>
    </view>

    <!-- 删除二次确认弹窗（含是否同步清理历史数据确认规则） -->
    <view v-if="showDeleteDialog" class="dialog-mask" @click="closeDeleteDialog">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body delete-dialog-body">
          <view class="dialog-title">确认删除设备？</view>
          <view class="dialog-desc">
            移除「{{ activeDevice?.aliasName }}」后将解除当前绑定关系，可后续重新添加。
          </view>
          <view
            class="delete-history-row"
            @click="deleteHistoryChecked = !deleteHistoryChecked"
          >
            <view class="delete-check" :class="{ checked: deleteHistoryChecked }">
              <text v-if="deleteHistoryChecked" class="delete-check-mark">✓</text>
            </view>
            <text class="delete-history-label">同时删除该设备采集的历史测量数据</text>
          </view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="closeDeleteDialog">取消</button>
          <button class="dialog-btn danger-text" @click="confirmDelete">
            {{ deleting ? '删除中...' : '确认删除' }}
          </button>
        </view>
      </view>
    </view>

    <!-- 同步触发健康预警提醒弹窗 -->
    <view v-if="triggeredWarningId" class="dialog-mask" @click="triggeredWarningId = null">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">检测到健康预警</view>
          <view class="dialog-desc">
            本次同步触发了「{{ triggeredWarningTitle }}」，建议查看预警详情并按提示复测或就医。
          </view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="triggeredWarningId = null">稍后查看</button>
          <button class="dialog-btn primary" @click="goWarningDetail">查看预警</button>
        </view>
      </view>
    </view>

    <!-- 微信小程序端扫描选择实时手环弹窗 -->
    <view v-if="showWxScanModal" class="dialog-mask" @click="closeWxScanModal">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body perm-dialog-body">
          <view class="dialog-title">选择实时心率手环</view>
          <view class="perm-desc">
            {{ wxScanning ? '正在搜索附近心率广播（0x180D）设备...' : '点击需要连接的手环：' }}
          </view>
          <view v-if="wxDiscoveredDevices.length === 0" class="wx-scan-empty">
            暂未搜索到心率广播设备，请确认小米手环已戴在手腕并开启心率广播。
          </view>
          <view v-else class="wx-scan-list">
            <view
              v-for="dev in wxDiscoveredDevices"
              :key="dev.deviceId"
              class="wx-scan-item"
              @click="handleSelectWxDevice(dev)"
            >
              <view class="wx-scan-meta">
                <view class="wx-scan-name">{{ dev.name }}</view>
                <view class="wx-scan-id">{{ dev.deviceId }}</view>
              </view>
              <text class="wx-scan-action">
                {{ wxConnectingDeviceId === dev.deviceId ? '连接中...' : '连接' }}
              </text>
            </view>
          </view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="closeWxScanModal">取消</button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.devices-page {
  height: 100vh;
  background-color: var(--bg-page);
}

.dev-scroll {
  flex: 1;
  min-height: 0;
}

.dev-list-wrap {
  padding: 12px 16px 0;
}

.dev-card {
  display: flex;
  align-items: center;
  gap: 14px;
  background-color: var(--bg-card);
  border-radius: 12px;
  padding: 16px;
  box-shadow: 0 2px 8px rgba(16, 24, 40, 0.04);
}

.dev-card + .dev-card {
  margin-top: 12px;
}

.dev-avatar {
  flex: none;
  width: 52px;
  height: 52px;
  border-radius: 50%;
  background-color: #E5E6EB;
  display: flex;
  align-items: center;
  justify-content: center;
}

.dev-avatar-icon {
  width: 26px;
  height: 26px;
}

.dev-info {
  flex: 1;
  min-width: 0;
}

.dev-name {
  font-size: 16px;
  font-weight: 400;
  color: var(--text-1);
  line-height: 22px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.dev-status {
  margin-top: 6px;
  display: flex;
  align-items: center;
  gap: 6px;
}

.dev-dot {
  flex: none;
  width: 7px;
  height: 7px;
  border-radius: 50%;

  &.is-connected {
    background-color: #00B42A;
  }

  &.is-connecting {
    background-color: #165DFF;
  }

  &.is-failed {
    background-color: #F53F3F;
  }

  &.is-offline {
    background-color: #86909C;
  }
}

.dev-status-text {
  font-size: 13px;
  color: var(--text-3);
  line-height: 18px;
}

.dev-more-btn {
  flex: none;
  width: 30px;
  height: 36px;
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
}

.dev-more-icon {
  width: 18px;
  height: 18px;
}

.dev-load-more {
  padding: 16px 0 8px;
  text-align: center;
  font-size: 13px;
  color: var(--text-3);
}

.dev-bottom-spacer {
  height: 92px;
}

.dev-footer {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 30;
  padding: 10px 16px calc(14px + env(safe-area-inset-bottom));
  background-color: var(--bg-page);
}

/* #ifdef H5 */
@media (min-width: 451px) {
  .dev-footer,
  .sheet-mask {
    max-width: 375px;
    left: 50%;
    transform: translateX(-50%);
  }
}
/* #endif */

.dev-add-btn {
  height: 44px;
  font-size: 15px;
}

.dev-add-plus {
  width: 16px;
  height: 16px;
}

/* 原型 46：底部操作抽屉 */
.sheet-mask {
  position: fixed;
  top: 0;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: 900;
  background-color: rgba(0, 0, 0, 0.48);
  display: flex;
  align-items: flex-end;
}

.action-sheet {
  width: 100%;
  background-color: #F2F3F5;
  border-radius: 14px 14px 0 0;
  overflow: hidden;
}

.action-sheet-group {
  background-color: #FFFFFF;
}

.action-sheet-item {
  width: 100%;
  height: 52px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  color: var(--text-1);
  background-color: #FFFFFF;

  & + & {
    border-top: 1px solid var(--divider-color);
  }

  &.danger {
    color: #F53F3F;
  }

  &:active {
    background-color: #F7F8FA;
  }
}

.action-sheet-cancel {
  width: 100%;
  margin-top: 8px;
  height: 54px;
  padding-bottom: env(safe-area-inset-bottom);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  color: var(--text-2);
  background-color: #FFFFFF;
}

.rename-input {
  width: 100%;
  height: 40px;
  margin-top: 12px;
  padding: 0 12px;
  text-align: left;
  border: 1px solid #E5E6EB;
  border-radius: 8px;
  font-size: 14px;
  color: var(--text-1);
  background-color: #FFFFFF;
}

.perm-dialog-body {
  text-align: left;

  .dialog-title {
    text-align: center;
  }
}

.perm-desc {
  font-size: 13px;
  color: var(--text-2);
  line-height: 1.6;
}

.perm-guide-box {
  margin-top: 10px;
  padding: 10px;
  border-radius: 8px;
  background-color: #F7F8FA;
}

.perm-guide-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-1);
  margin-bottom: 4px;
}

.perm-guide-text {
  font-size: 12px;
  color: var(--text-2);
  line-height: 1.55;
  white-space: pre-line;
}

.delete-dialog-body {
  text-align: center;
}

.delete-history-row {
  margin-top: 14px;
  padding: 10px 12px;
  border-radius: 8px;
  background-color: #F7F8FA;
  display: flex;
  align-items: center;
  gap: 8px;
  text-align: left;
}

.delete-check {
  flex: none;
  width: 18px;
  height: 18px;
  border-radius: 4px;
  border: 1.5px solid #C9CDD4;
  background-color: #FFFFFF;
  display: flex;
  align-items: center;
  justify-content: center;

  &.checked {
    border-color: var(--primary);
    background-color: var(--primary);
  }
}

.delete-check-mark {
  font-size: 12px;
  color: #FFFFFF;
  font-weight: 600;
}

.delete-history-label {
  font-size: 13px;
  color: var(--text-2);
  line-height: 1.4;
}

.danger-text {
  color: #F53F3F;
  font-weight: 500;
}

.live-hr-card {
  margin-bottom: 12px;
  padding: 16px;
  border-radius: 12px;
  background-color: var(--bg-card);
  box-shadow: 0 2px 10px rgba(22, 93, 255, 0.08);
}

.live-hr-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.live-hr-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.live-hr-dot {
  flex: none;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background-color: #C9CDD4;

  &.active {
    background-color: #00B42A;
    box-shadow: 0 0 0 4px rgba(0, 180, 42, 0.16);
  }
}

.live-hr-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-1);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.live-hr-badges {
  flex: none;
  display: flex;
  align-items: center;
  gap: 6px;
}

.live-badge {
  padding: 2px 8px;
  border-radius: 999px;
  background-color: #F2F3F5;
  color: var(--text-2);
  font-size: 11px;

  &.is-normal {
    background-color: #E8FFEA;
    color: #009A29;
  }

  &.is-warn {
    background-color: #FFF7E8;
    color: #D25F00;
  }

  &.is-danger {
    background-color: #FFECE8;
    color: #F53F3F;
  }

  &.is-muted {
    background-color: #F2F3F5;
    color: var(--text-3);
  }
}

.live-hr-body {
  margin-top: 12px;
}

.live-hr-value-row {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.live-hr-main {
  display: flex;
  align-items: baseline;
  gap: 4px;
}

.live-hr-number {
  font-size: 38px;
  line-height: 1;
  font-weight: 700;
  color: #F53F3F;
  font-variant-numeric: tabular-nums;
}

.live-hr-unit {
  font-size: 13px;
  color: var(--text-3);
}

.live-hr-meta {
  text-align: right;
  font-size: 11px;
  color: var(--text-3);
  line-height: 1.5;
}

.live-hr-actions {
  margin-top: 12px;
  display: flex;
  gap: 10px;
}

.live-action-btn {
  flex: 1;
  height: 36px;
  border-radius: 8px;
  background-color: #F2F3F5;
  color: var(--text-2);
  font-size: 13px;
  display: inline-flex;
  align-items: center;
  justify-content: center;

  &.primary {
    background-color: var(--primary);
    color: #FFFFFF;
  }
}

.live-hr-disclaimer {
  margin-top: 10px;
  font-size: 11px;
  color: var(--text-3);
  text-align: center;
}

.live-hr-offline {
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.live-offline-tip {
  font-size: 12px;
  color: var(--text-2);
  line-height: 1.55;
  padding: 8px 10px;
  border-radius: 8px;
  background-color: #F7F8FA;
}

.live-connect-btn {
  width: 100%;
  height: 38px;
  border-radius: 999px;
  background-color: var(--primary);
  color: #FFFFFF;
  font-size: 14px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  justify-content: center;

  &[disabled] {
    background-color: #C9CDD4;
    color: #FFFFFF;
  }
}

.wx-scan-empty {
  margin-top: 10px;
  padding: 14px 10px;
  border-radius: 8px;
  background-color: #F7F8FA;
  font-size: 12px;
  color: var(--text-3);
  text-align: center;
}

.wx-scan-list {
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.wx-scan-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px;
  border-radius: 8px;
  background-color: #F7F8FA;
}

.wx-scan-meta {
  flex: 1;
  min-width: 0;
}

.wx-scan-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-1);
}

.wx-scan-id {
  margin-top: 2px;
  font-size: 11px;
  color: var(--text-3);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wx-scan-action {
  flex: none;
  font-size: 13px;
  font-weight: 500;
  color: var(--primary);
}
</style>
