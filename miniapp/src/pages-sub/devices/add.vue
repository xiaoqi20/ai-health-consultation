<script setup lang="ts">
import { onLoad, onUnload } from '@dcloudio/uni-app'
import { computed, ref } from 'vue'
import { bindDevice, getDeviceCatalog } from '@/api/device'
import AppNavBar from '@/components/AppNavBar.vue'
import PageState from '@/components/PageState.vue'
import type { DeviceCatalogTabKey, DeviceCatalogVO } from '@/types/device'
import {
  DEVICE_CATALOG_TABS,
  DEVICE_METRIC_LABEL_MAP,
  isRealBleHeartRateDevice,
  VERIFIED_COMPATIBILITY_LIST,
} from '@/types/device'
import {
  attachBoundBleDevice,
  checkBleSupport,
  connectH5RealBand,
  connectWxRealBand,
  startWxBandDiscovery,
  stopWxBandDiscovery,
} from '@/utils/ble/bleHeartRateManager'
import type { BleDiscoveredDevice, BleSupportCheckResult } from '@/utils/ble/types'
import { checkBluetoothAccess, openSystemBluetoothSetting } from '@/utils/bluetooth'
import {
  ICON_CLOSE_DARK,
  ICON_DEVICE_BP,
  ICON_DEVICE_GLUCOSE,
  ICON_DEVICE_OXIMETER,
  ICON_DEVICE_SCALE,
  ICON_DEVICE_WATCH,
  ICON_SEARCH_GRAY,
} from '@/utils/icons'

definePage({
  style: {
    navigationBarTitleText: '添加设备',
  },
})

const activeTab = ref<DeviceCatalogTabKey>('RECOMMENDED')
const keyword = ref<string>('')
const loading = ref<boolean>(true)
const loadError = ref<boolean>(false)
const catalogList = ref<DeviceCatalogVO[]>([])

// 底部自动匹配悬浮卡片状态：scanning（原型 47）-> not_found（原型 48）
const scanStatus = ref<'scanning' | 'not_found'>('scanning')
let scanTimer: ReturnType<typeof setTimeout> | null = null
let searchDebounceTimer: ReturnType<typeof setTimeout> | null = null

// 正在发起连接中的设备目录 ID（呈现 DEV-02“连接中”状态）
const connectingCatalogId = ref<number | null>(null)

// 蓝牙权限说明与连接引导弹窗（DEV-04）
const pendingCatalog = ref<DeviceCatalogVO | null>(null)
const showPermissionModal = ref<boolean>(false)
const showHelpModal = ref<boolean>(false)
const showSettingGuide = ref<boolean>(false)
const settingGuideMsg = ref<string>('')
const bleSupportInfo = ref<BleSupportCheckResult>(checkBleSupport())

// 微信小程序扫描发现的附近真实心率设备弹窗
const showWxScanModal = ref<boolean>(false)
const wxScanning = ref<boolean>(false)
const wxDiscoveredDevices = ref<BleDiscoveredDevice[]>([])
const wxConnectingDeviceId = ref<string>('')

const hasKeyword = computed(() => keyword.value.trim().length > 0)
const isPendingRealBand = computed(() =>
  pendingCatalog.value ? isRealBleHeartRateDevice(pendingCatalog.value.modelName) : false,
)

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

function formatMetricsSub(item: DeviceCatalogVO): string {
  if (!item.supportedMetrics || item.supportedMetrics.length === 0) {
    return item.categoryLabel
  }
  const labels = item.supportedMetrics
    .map((code) => DEVICE_METRIC_LABEL_MAP[code] || code)
    .join('、')
  return `${item.categoryLabel} · 支持${labels}`
}

function resolveButtonText(item: DeviceCatalogVO): string {
  if (connectingCatalogId.value === item.id) {
    return '连接中...'
  }
  if (item.boundByCurrentUser && item.boundConnectStatus === 'CONNECTED') {
    return '已连接'
  }
  if (item.boundByCurrentUser && item.boundConnectStatus === 'FAILED') {
    return '重试连接'
  }
  return '连接'
}

function isConnectedItem(item: DeviceCatalogVO): boolean {
  return item.boundByCurrentUser && item.boundConnectStatus === 'CONNECTED'
}

function startScanCycle(): void {
  if (scanTimer) {
    clearTimeout(scanTimer)
    scanTimer = null
  }
  scanStatus.value = 'scanning'
  scanTimer = setTimeout(() => {
    scanStatus.value = 'not_found'
  }, 2200)
}

async function fetchCatalog(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    catalogList.value = await getDeviceCatalog(activeTab.value, keyword.value)
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onLoad(() => {
  startScanCycle()
  void fetchCatalog()
})

onUnload(() => {
  stopWxBandDiscovery()
  if (scanTimer) {
    clearTimeout(scanTimer)
    scanTimer = null
  }
  if (searchDebounceTimer) {
    clearTimeout(searchDebounceTimer)
    searchDebounceTimer = null
  }
})

function handleSelectTab(tabKey: DeviceCatalogTabKey): void {
  if (activeTab.value === tabKey) return
  activeTab.value = tabKey
  void fetchCatalog()
}

function handleKeywordInput(): void {
  if (searchDebounceTimer) {
    clearTimeout(searchDebounceTimer)
  }
  searchDebounceTimer = setTimeout(() => {
    void fetchCatalog()
  }, 260)
}

function handleClearSearch(): void {
  if (!keyword.value) return
  keyword.value = ''
  void fetchCatalog()
}

function handleRetryScan(): void {
  startScanCycle()
  void fetchCatalog()
}

function handleTapConnect(item: DeviceCatalogVO): void {
  if (connectingCatalogId.value !== null) {
    return
  }
  if (isConnectedItem(item) && !isRealBleHeartRateDevice(item.modelName)) {
    uni.showToast({ title: `${item.modelName} 已在您的设备列表中连接`, icon: 'none' })
    return
  }
  bleSupportInfo.value = checkBleSupport()
  pendingCatalog.value = item
  showPermissionModal.value = true
}

function handleRejectPermission(): void {
  showPermissionModal.value = false
  pendingCatalog.value = null
  uni.showToast({
    title: '未授予蓝牙权限，已取消连接',
    icon: 'none',
  })
}

function syncBoundItemInList(
  targetId: number,
  bound: { id: number; connectStatus: DeviceCatalogVO['boundConnectStatus'] },
): void {
  const idx = catalogList.value.findIndex((item) => item.id === targetId)
  if (idx >= 0) {
    catalogList.value[idx] = {
      ...catalogList.value[idx],
      boundByCurrentUser: true,
      boundDeviceId: bound.id,
      boundConnectStatus: bound.connectStatus,
    }
  }
}

function closeWxScanModal(): void {
  stopWxBandDiscovery()
  wxScanning.value = false
  showWxScanModal.value = false
  connectingCatalogId.value = null
  pendingCatalog.value = null
}

function addDiscoveredDevice(dev: BleDiscoveredDevice): void {
  const idx = wxDiscoveredDevices.value.findIndex((item) => item.deviceId === dev.deviceId)
  if (idx >= 0) {
    wxDiscoveredDevices.value[idx] = dev
  } else {
    wxDiscoveredDevices.value.push(dev)
  }
}

async function handleSelectWxDevice(dev: BleDiscoveredDevice): Promise<void> {
  const target = pendingCatalog.value
  if (!target || wxConnectingDeviceId.value) return
  wxConnectingDeviceId.value = dev.deviceId
  try {
    const info = await connectWxRealBand(dev.deviceId, dev.name)
    const bound = await bindDevice({
      catalogId: target.id,
      deviceSn: info.deviceSn,
      aliasName: target.modelName,
      permissionGranted: true,
    })
    attachBoundBleDevice(bound.id, bound.aliasName)
    syncBoundItemInList(target.id, bound)
    closeWxScanModal()
    uni.showToast({ title: `已直连 ${bound.aliasName}`, icon: 'success' })
    setTimeout(() => {
      uni.navigateBack()
    }, 550)
  } catch (err) {
    const msg = err instanceof Error ? err.message : '连接蓝牙手环失败，请确认手环处于开启心率广播状态'
    uni.showToast({ title: msg, icon: 'none', duration: 2600 })
  } finally {
    wxConnectingDeviceId.value = ''
  }
}

/** 仅当环境不支持真实蓝牙时，经用户主动确认后允许进入模拟模式体验 */
async function handleSimulatedFallbackConnect(): Promise<void> {
  const target = pendingCatalog.value
  if (!target) return
  showPermissionModal.value = false
  connectingCatalogId.value = target.id
  try {
    const bound = await bindDevice({
      catalogId: target.id,
      permissionGranted: true,
    })
    syncBoundItemInList(target.id, bound)
    uni.showToast({ title: `已开启模拟体验：${bound.aliasName}`, icon: 'success' })
  } catch {
    // 全局拦截器提示
  } finally {
    connectingCatalogId.value = null
    pendingCatalog.value = null
  }
}

async function handleAllowAndConnect(): Promise<void> {
  const target = pendingCatalog.value
  if (!target) return

  // 1、小米手环 9 Pro：优先走真实 BLE 心率直连通道
  if (isRealBleHeartRateDevice(target.modelName)) {
    const support = checkBleSupport()
    bleSupportInfo.value = support

    if (support.platform === 'H5' && support.supported) {
      showPermissionModal.value = false
      connectingCatalogId.value = target.id
      try {
        // 必须同步触发 Web Bluetooth 选择弹窗，严禁在前面插入异步网络请求
        const info = await connectH5RealBand()
        const bound = await bindDevice({
          catalogId: target.id,
          deviceSn: info.deviceSn,
          aliasName: target.modelName,
          permissionGranted: true,
        })
        attachBoundBleDevice(bound.id, bound.aliasName)
        syncBoundItemInList(target.id, bound)
        uni.showToast({ title: `已实时连接 ${bound.aliasName}`, icon: 'success' })
        setTimeout(() => {
          uni.navigateBack()
        }, 550)
      } catch (err) {
        const msg = err instanceof Error ? err.message : '蓝牙连接未建立'
        const cancelled = msg.includes('User cancelled') || msg.includes('cancelled')
        uni.showToast({
          title: cancelled ? '已取消选择手环，设备未连接' : msg,
          icon: 'none',
          duration: 2800,
        })
      } finally {
        connectingCatalogId.value = null
        pendingCatalog.value = null
      }
      return
    }

    if (support.platform === 'MP_WEIXIN' && support.supported) {
      showPermissionModal.value = false
      connectingCatalogId.value = target.id
      const access = await checkBluetoothAccess()
      if (!access.granted) {
        connectingCatalogId.value = null
        pendingCatalog.value = null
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
        await startWxBandDiscovery(addDiscoveredDevice)
      } catch (err) {
        const msg = err instanceof Error ? err.message : '启动蓝牙扫描失败'
        uni.showToast({ title: msg, icon: 'none' })
        wxScanning.value = false
      }
      return
    }

    uni.showToast({ title: support.reason, icon: 'none', duration: 2800 })
    return
  }

  // 2、其他设备目录项：保留原有模拟绑定路径
  showPermissionModal.value = false
  connectingCatalogId.value = target.id

  try {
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

    const bound = await bindDevice({
      catalogId: target.id,
      permissionGranted: true,
    })

    syncBoundItemInList(target.id, bound)

    if (bound.connectStatus === 'CONNECTED') {
      uni.showToast({ title: `已连接 ${bound.aliasName}`, icon: 'success' })
    } else {
      uni.showToast({ title: '连接未能建立，请检查设备状态后重试', icon: 'none' })
    }
  } catch {
    // 统一拦截器已反馈真实报错信息，绝不伪造成功状态
  } finally {
    connectingCatalogId.value = null
    pendingCatalog.value = null
  }
}

async function handleOpenSetting(): Promise<void> {
  showSettingGuide.value = false
  const granted = await openSystemBluetoothSetting()
  if (granted) {
    uni.showToast({ title: '蓝牙权限已开启，请重新点击连接', icon: 'none' })
  }
}
</script>

<template>
  <view class="page-shell dev-add-page">
    <AppNavBar title="添加设备" :show-back="true" />

    <!-- 搜索栏（原型 47/48 灰底圆角搜索框） -->
    <view class="search-wrap">
      <view class="search-bar">
        <image class="search-icon" :src="ICON_SEARCH_GRAY" mode="aspectFit" />
        <input
          v-model="keyword"
          class="search-input"
          type="text"
          confirm-type="search"
          placeholder="搜索设备名称"
          @input="handleKeywordInput"
          @confirm="fetchCatalog"
        />
        <button
          v-if="hasKeyword"
          class="btn-reset search-clear-btn"
          aria-label="清空搜索"
          @click="handleClearSearch"
        >
          <image class="search-clear-icon" :src="ICON_CLOSE_DARK" mode="aspectFit" />
        </button>
      </view>
    </view>

    <!-- 五个设备分类 Tab（原型 47/48） -->
    <view class="tab-bar">
      <button
        v-for="tab in DEVICE_CATALOG_TABS"
        :key="tab.key"
        class="btn-reset tab-item"
        :class="{ active: activeTab === tab.key }"
        @click="handleSelectTab(tab.key)"
      >
        <text>{{ tab.label }}</text>
        <view v-if="activeTab === tab.key" class="tab-indicator" />
      </button>
    </view>

    <!-- 兼容设备列表 -->
    <scroll-view scroll-y class="catalog-scroll">
      <PageState
        v-if="loading"
        status="loading"
        message="正在加载兼容设备列表..."
      />

      <PageState
        v-else-if="loadError"
        status="error"
        message="兼容设备列表加载失败，请重试"
        @retry="fetchCatalog"
      />

      <!-- 无搜索结果提供重搜与帮助入口（DEV-01） -->
      <view v-else-if="catalogList.length === 0" class="empty-search-box">
        <text class="empty-search-title">未找到匹配的兼容设备</text>
        <text class="empty-search-desc">
          建议核对设备型号关键词，或查看当前已验证兼容设备清单。
        </text>
        <view class="empty-search-actions">
          <button
            v-if="hasKeyword"
            class="btn-reset empty-btn soft"
            @click="handleClearSearch"
          >
            清空重搜
          </button>
          <button
            class="btn-reset empty-btn outline"
            @click="showHelpModal = true"
          >
            查看帮助
          </button>
        </view>
      </view>

      <view v-else class="catalog-list">
        <view
          v-for="item in catalogList"
          :key="item.id"
          class="match-card"
        >
          <view class="dev-avatar">
            <image class="dev-avatar-icon" :src="resolveDeviceIcon(item.category)" mode="aspectFit" />
          </view>

          <view class="dev-info">
            <view class="dev-name">{{ item.modelName }}</view>
            <view class="match-sub">{{ formatMetricsSub(item) }}</view>
          </view>

          <button
            class="btn-reset conn-btn"
            :class="{
              connected: isConnectedItem(item),
              connecting: connectingCatalogId === item.id,
            }"
            @click="handleTapConnect(item)"
          >
            {{ resolveButtonText(item) }}
          </button>
        </view>
      </view>

      <view class="catalog-bottom-spacer" />
    </scroll-view>

    <!-- 底部自动匹配悬浮卡片（1:1 复刻原型 47 搜索中 / 原型 48 未找到回退） -->
    <view class="scan-float-card">
      <view
        class="scan-spinner"
        :class="{ idle: scanStatus === 'not_found' }"
      />

      <view v-if="scanStatus === 'scanning'" class="scan-text">
        正在搜索可发现的设备...
      </view>

      <view v-else class="scan-text">
        <view>搜不到设备？可在上方</view>
        <view class="scan-text-line">
          <text>搜索设备或</text>
          <text class="scan-help-link" @click="showHelpModal = true">查看帮助</text>
        </view>
      </view>

      <button
        v-if="scanStatus === 'not_found'"
        class="btn-reset scan-retry-btn"
        @click="handleRetryScan"
      >
        重新搜索
      </button>
    </view>

    <!-- 连接前蓝牙权限需求与配对引导弹窗（DEV-04） -->
    <view v-if="showPermissionModal" class="dialog-mask" @click="handleRejectPermission">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body perm-dialog-body">
          <view class="dialog-title">连接前权限说明</view>
          <view class="perm-desc">
            连接「{{ pendingCatalog?.modelName }}」前需要开启系统蓝牙权限，以便搜索附近设备并授权同步测量数据至本人健康档案。
          </view>
          <view
            v-if="isPendingRealBand"
            class="ble-env-tip"
            :class="{ unsupported: !bleSupportInfo.supported }"
          >
            {{ bleSupportInfo.reason }}
          </view>
          <view v-if="pendingCatalog?.connectGuide" class="perm-guide-box">
            <view class="perm-guide-title">配对步骤</view>
            <text class="perm-guide-text">{{ pendingCatalog.connectGuide }}</text>
          </view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="handleRejectPermission">拒绝授权</button>
          <button
            v-if="isPendingRealBand && !bleSupportInfo.supported"
            class="dialog-btn primary"
            @click="handleSimulatedFallbackConnect"
          >
            模拟体验
          </button>
          <button
            v-else
            class="dialog-btn primary"
            @click="handleAllowAndConnect"
          >
            {{ isPendingRealBand ? '搜索并连接手环' : '允许并连接' }}
          </button>
        </view>
      </view>
    </view>

    <!-- 微信小程序端附近心率广播设备选择弹窗 -->
    <view v-if="showWxScanModal" class="dialog-mask" @click="closeWxScanModal">
      <view class="dialog-box help-dialog-box" @click.stop>
        <view class="dialog-body help-dialog-body">
          <view class="dialog-title">选择小米手环设备</view>
          <view class="perm-desc">
            {{ wxScanning ? '正在扫描支持心率广播（0x180D）的蓝牙设备，请将手环靠近手机...' : '请从下方列表选择要连接的手环：' }}
          </view>
          <view v-if="wxDiscoveredDevices.length === 0" class="wx-scan-empty">
            暂未发现心率广播设备，请确认手环已戴在手腕并开启「心率广播/分享心率」。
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

    <!-- 蓝牙权限被拒引导弹窗 -->
    <view v-if="showSettingGuide" class="dialog-mask" @click="showSettingGuide = false">
      <view class="dialog-box" @click.stop>
        <view class="dialog-body">
          <view class="dialog-title">无法获取蓝牙权限</view>
          <view class="dialog-desc">{{ settingGuideMsg }}</view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn" @click="showSettingGuide = false">取消</button>
          <button class="dialog-btn primary" @click="handleOpenSetting">前往设置</button>
        </view>
      </view>
    </view>

    <!-- 连接帮助与已验证兼容设备清单弹窗（DEV-04） -->
    <view v-if="showHelpModal" class="dialog-mask" @click="showHelpModal = false">
      <view class="dialog-box help-dialog-box" @click.stop>
        <view class="dialog-body help-dialog-body">
          <view class="dialog-title">设备连接帮助与兼容清单</view>
          <view class="help-section-title">常见排查步骤</view>
          <view class="help-steps">
            <view>1. 请确认手机蓝牙已开启，并允许小程序/应用访问蓝牙权限。</view>
            <view>2. 将设备放在手机 1 米以内，并轻踩或长按按键唤醒蓝牙广播。</view>
            <view>3. 若自动搜索未发现，可在上方搜索框输入型号点击手动连接。</view>
          </view>
          <view class="help-section-title">已验证兼容范围</view>
          <view class="compat-list">
            <view
              v-for="row in VERIFIED_COMPATIBILITY_LIST"
              :key="row.categoryLabel"
              class="compat-item"
            >
              <view class="compat-head">{{ row.categoryLabel }}：{{ row.models }}</view>
              <view class="compat-sub">支持系统：{{ row.platforms }}</view>
            </view>
          </view>
        </view>
        <view class="dialog-actions">
          <button class="dialog-btn primary" @click="showHelpModal = false">我知道了</button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.dev-add-page {
  height: 100vh;
  background-color: var(--bg-page);
}

.search-wrap {
  flex: none;
  padding: 10px 16px;
  background-color: var(--bg-card);
}

.search-bar {
  height: 36px;
  padding: 0 12px;
  border-radius: 8px;
  background-color: #F2F3F5;
  display: flex;
  align-items: center;
  gap: 8px;
}

.search-icon {
  flex: none;
  width: 15px;
  height: 15px;
}

.search-input {
  flex: 1;
  min-width: 0;
  height: 36px;
  font-size: 14px;
  color: var(--text-1);
}

.search-clear-btn {
  flex: none;
  width: 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.search-clear-icon {
  width: 13px;
  height: 13px;
}

.tab-bar {
  flex: none;
  display: flex;
  align-items: center;
  height: 44px;
  padding: 0 8px;
  background-color: var(--bg-card);
  border-bottom: 1px solid var(--divider-color);
}

.tab-item {
  position: relative;
  flex: 1;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  color: var(--text-1);

  &.active {
    color: var(--primary);
    font-weight: 500;
  }
}

.tab-indicator {
  position: absolute;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  width: 20px;
  height: 2.5px;
  border-radius: 2px;
  background-color: var(--primary);
}

.catalog-scroll {
  flex: 1;
  min-height: 0;
}

.catalog-list {
  padding: 12px 16px 0;
}

.match-card {
  display: flex;
  align-items: center;
  gap: 14px;
  background-color: var(--bg-card);
  border-radius: 12px;
  padding: 16px;
  box-shadow: 0 2px 8px rgba(16, 24, 40, 0.04);
}

.match-card + .match-card {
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

.match-sub {
  margin-top: 4px;
  font-size: 13px;
  color: var(--text-3);
  line-height: 18px;
}

.conn-btn {
  flex: none;
  min-width: 76px;
  height: 32px;
  padding: 0 14px;
  border-radius: 999px;
  background-color: var(--primary);
  color: #FFFFFF;
  font-size: 14px;
  display: inline-flex;
  align-items: center;
  justify-content: center;

  &.connected {
    background-color: #EDF4FF;
    color: #8FB4FF;
  }

  &.connecting {
    background-color: #94BFFF;
    color: #FFFFFF;
  }
}

.empty-search-box {
  padding: 48px 24px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.empty-search-title {
  font-size: 15px;
  font-weight: 500;
  color: var(--text-1);
}

.empty-search-desc {
  font-size: 13px;
  color: var(--text-3);
  line-height: 1.5;
}

.empty-search-actions {
  margin-top: 6px;
  display: flex;
  gap: 12px;
}

.empty-btn {
  height: 34px;
  padding: 0 16px;
  border-radius: 999px;
  font-size: 13px;
  display: inline-flex;
  align-items: center;
  justify-content: center;

  &.soft {
    background-color: #EDF4FF;
    color: var(--primary);
  }

  &.outline {
    border: 1px solid #E5E6EB;
    background-color: #FFFFFF;
    color: var(--text-2);
  }
}

.catalog-bottom-spacer {
  height: 112px;
}

/* 底部自动匹配悬浮卡片（原型 47 & 48） */
.scan-float-card {
  position: fixed;
  left: 14px;
  right: 14px;
  bottom: calc(20px + env(safe-area-inset-bottom));
  min-height: 68px;
  padding: 14px 16px;
  background-color: var(--bg-card);
  border-radius: 12px;
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.08);
  display: flex;
  align-items: center;
  gap: 14px;
  z-index: 30;
}

/* #ifdef H5 */
@media (min-width: 451px) {
  .scan-float-card {
    max-width: 347px;
    left: 50%;
    right: auto;
    width: 100%;
    transform: translateX(-50%);
  }
}
/* #endif */

.scan-spinner {
  flex: none;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  border: 2.2px solid transparent;
  border-top-color: var(--primary);
  border-left-color: var(--primary);
  border-bottom-color: var(--primary);
  animation: dev-spin 0.9s linear infinite;

  &.idle {
    border-top-color: #C9CDD4;
    border-left-color: #C9CDD4;
    border-bottom-color: #C9CDD4;
    animation: none;
  }
}

@keyframes dev-spin {
  to {
    transform: rotate(360deg);
  }
}

.scan-text {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  color: var(--text-3);
  line-height: 20px;
}

.scan-text-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
}

.scan-help-link {
  color: var(--primary);
  margin-left: 2px;
}

.scan-retry-btn {
  flex: none;
  height: 34px;
  padding: 0 14px;
  border-radius: 999px;
  background-color: #EDF4FF;
  color: var(--primary);
  font-size: 14px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.perm-dialog-body,
.help-dialog-body {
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

.help-dialog-box {
  max-width: 326px;
}

.help-dialog-body {
  max-height: 62vh;
  overflow-y: auto;
}

.help-section-title {
  margin-top: 10px;
  margin-bottom: 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-1);
}

.help-steps {
  font-size: 12px;
  color: var(--text-2);
  line-height: 1.6;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.compat-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.compat-item {
  padding: 8px 10px;
  border-radius: 8px;
  background-color: #F7F8FA;
}

.compat-head {
  font-size: 12px;
  font-weight: 500;
  color: var(--text-1);
  line-height: 1.45;
}

.compat-sub {
  margin-top: 2px;
  font-size: 11px;
  color: var(--text-3);
  line-height: 1.4;
}

.ble-env-tip {
  margin-top: 10px;
  padding: 8px 10px;
  border-radius: 8px;
  background-color: #EDF4FF;
  color: #165DFF;
  font-size: 12px;
  line-height: 1.5;

  &.unsupported {
    background-color: #FFF7E8;
    color: #D25F00;
  }
}

.wx-scan-empty {
  margin-top: 12px;
  padding: 16px 10px;
  border-radius: 8px;
  background-color: #F7F8FA;
  font-size: 12px;
  color: var(--text-3);
  text-align: center;
  line-height: 1.5;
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
