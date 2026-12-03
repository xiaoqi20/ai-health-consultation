<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { getNearbyHospitals } from '@/api/hospital'
import PageState from '@/components/PageState.vue'
import type { HospitalVO } from '@/types/hospital'
import {
  ICON_CHECK_BLUE,
  ICON_CLOSE_DARK,
  ICON_CROSS_BADGE_WHITE,
  ICON_NAV_BACK,
  ICON_NAV_PLANE_WHITE,
  ICON_PIN_GRAY,
} from '@/utils/icons'
import { getNavBarMetrics } from '@/utils/navBar'

definePage({
  style: {
    navigationBarTitleText: '附近的医院',
  },
})

type LocationStatus = 'IDLE' | 'REQUESTING' | 'GRANTED' | 'DENIED' | 'UNAVAILABLE'

const navMetrics = getNavBarMetrics()
const headerStyle = computed(() => ({
  paddingTop: `${navMetrics.statusBarHeight + 6}px`,
}))

const locationStatus = ref<LocationStatus>('IDLE')
const latitude = ref<number | undefined>(undefined)
const longitude = ref<number | undefined>(undefined)

const selectedCity = ref<string>('全部')
const availableCities = ref<string[]>(['全部', '北京', '上海', '广州', '杭州'])
const distanceAvailable = ref<boolean>(false)
const showCityPicker = ref<boolean>(false)

const loading = ref<boolean>(true)
const loadingMore = ref<boolean>(false)
const loadError = ref<boolean>(false)
const hospitals = ref<HospitalVO[]>([])
const total = ref<number>(0)
const pageNum = ref<number>(1)
const pageSize = 5

const showBookingModal = ref<boolean>(false)
const activeBookingHospital = ref<HospitalVO | null>(null)

const hasMore = computed(() => hospitals.value.length < total.value)

async function fetchHospitals(reset = true): Promise<void> {
  if (reset) {
    loading.value = true
    pageNum.value = 1
  } else {
    if (loadingMore.value || !hasMore.value) return
    loadingMore.value = true
    pageNum.value += 1
  }
  loadError.value = false

  try {
    const res = await getNearbyHospitals({
      latitude: latitude.value,
      longitude: longitude.value,
      city: selectedCity.value === '全部' ? '' : selectedCity.value,
      page: pageNum.value,
      pageSize,
    })
    total.value = res.total
    distanceAvailable.value = res.distanceAvailable
    if (res.availableCities.length > 0) {
      availableCities.value = res.availableCities
    }
    hospitals.value = reset ? res.list : [...hospitals.value, ...res.list]
  } catch {
    if (reset) {
      loadError.value = true
    } else {
      pageNum.value = Math.max(1, pageNum.value - 1)
      uni.showToast({ title: '加载更多失败，请稍后重试', icon: 'none' })
    }
  } finally {
    loading.value = false
    loadingMore.value = false
  }
}

function requestLocation(showPurposeConfirm = true): void {
  const triggerGeo = () => {
    locationStatus.value = 'REQUESTING'
    uni.getLocation({
      type: 'gcj02',
      success: (pos) => {
        latitude.value = pos.latitude
        longitude.value = pos.longitude
        locationStatus.value = 'GRANTED'
        void fetchHospitals(true)
      },
      fail: (err) => {
        const msg = (err?.errMsg ?? '').toLowerCase()
        if (msg.includes('auth') || msg.includes('deny') || msg.includes('permission')) {
          locationStatus.value = 'DENIED'
        } else {
          locationStatus.value = 'UNAVAILABLE'
        }
        latitude.value = undefined
        longitude.value = undefined
        void fetchHospitals(true)
      },
    })
  }

  if (showPurposeConfirm) {
    uni.showModal({
      title: '定位权限用途说明',
      content: '允许获取位置信息后，系统将计算您与合作医院的直线距离并由近及远排序，不保存您的历史位置轨迹。',
      confirmText: '允许定位',
      cancelText: '暂不定位',
      success: (res) => {
        if (res.confirm) {
          triggerGeo()
        } else {
          locationStatus.value = 'DENIED'
        }
      },
    })
    return
  }
  triggerGeo()
}

function openLocationSetting(): void {
  // #ifdef MP-WEIXIN
  uni.openSetting({
    success: (res) => {
      if (res.authSetting?.['scope.userLocation']) {
        requestLocation(false)
      }
    },
    fail: () => {
      uni.showToast({ title: '请在微信右上角设置中开启位置权限', icon: 'none' })
    },
  })
  // #endif
  // #ifndef MP-WEIXIN
  uni.showToast({ title: '请在浏览器地址栏权限设置中允许位置访问', icon: 'none' })
  // #endif
}

onMounted(() => {
  void fetchHospitals(true)
})

function handleBack(): void {
  const pages = getCurrentPages()
  if (pages.length > 1) {
    uni.navigateBack()
  } else {
    uni.reLaunch({ url: '/pages/ai-chat/index' })
  }
}

function selectCity(city: string): void {
  selectedCity.value = city
  showCityPicker.value = false
  void fetchHospitals(true)
}

function resetCityFilter(): void {
  selectedCity.value = '全部'
  void fetchHospitals(true)
}

function callHospital(phone: string): void {
  if (!phone) {
    uni.showToast({ title: '该医院暂未收录联系电话', icon: 'none' })
    return
  }
  uni.makePhoneCall({
    phoneNumber: phone,
    fail: () => {
      uni.setClipboardData({
        data: phone,
        success: () => {
          uni.showToast({ title: `已复制电话 ${phone}`, icon: 'none' })
        },
      })
    },
  })
}

function handleBooking(hospital: HospitalVO): void {
  if (hospital.bookingAvailable && hospital.bookingUrl) {
    uni.setClipboardData({
      data: hospital.bookingUrl,
      success: () => {
        uni.showToast({ title: '已复制预约挂号链接，请在浏览器中打开', icon: 'none' })
      },
    })
    return
  }
  activeBookingHospital.value = hospital
  showBookingModal.value = true
}

function handleNavigate(hospital: HospitalVO): void {
  uni.openLocation({
    latitude: Number(hospital.latitude),
    longitude: Number(hospital.longitude),
    name: hospital.name,
    address: hospital.address,
    scale: 16,
    fail: () => {
      uni.showModal({
        title: '无法直接调起地图导航',
        content: `当前环境暂不支持直接打开地图应用，您可以复制医院地址后在地图 App 中搜索前往：\n${hospital.address}`,
        confirmText: '复制地址',
        cancelText: '关闭',
        success: (res) => {
          if (res.confirm) {
            uni.setClipboardData({
              data: hospital.address,
              success: () => {
                uni.showToast({ title: '已复制医院地址', icon: 'success' })
              },
            })
          }
        },
      })
    },
  })
}
</script>

<template>
  <view class="page-shell hospitals-page">
    <!-- 顶部浅蓝导航头（1:1 复刻原型 57） -->
    <view class="eh-hospital-sky" :style="headerStyle">
      <button class="btn-reset eh-hospital-back" aria-label="返回" @click="handleBack">
        <image class="eh-back-icon" :src="ICON_NAV_BACK" mode="aspectFit" />
      </button>
      <text class="eh-hospital-title">附近的医院</text>
    </view>

    <!-- 医院列表滚动区 -->
    <scroll-view scroll-y class="eh-hospital-scroll">
      <!-- 统计行 + 右侧轻量定位/城市切换操作 -->
      <view class="eh-hospital-summary-row">
        <view class="eh-hospital-summary">
          您附近有<text class="num">{{ total }}</text>家医院
        </view>
        <view class="eh-summary-actions">
          <text class="eh-summary-link" @click="requestLocation(locationStatus === 'IDLE')">
            {{ locationStatus === 'REQUESTING' ? '定位中...' : (distanceAvailable ? '刷新定位' : '定位') }}
          </text>
          <text class="eh-summary-divider">·</text>
          <text class="eh-summary-link" @click="showCityPicker = true">
            {{ selectedCity === '全部' ? '切换城市' : selectedCity }} ▾
          </text>
        </view>
      </view>

      <!-- 仅在定位被拒或失败后显示紧凑提示条 -->
      <view
        v-if="locationStatus === 'DENIED' || locationStatus === 'UNAVAILABLE'"
        class="eh-loc-fallback-bar"
      >
        <text class="eh-loc-fallback-text">
          {{ locationStatus === 'DENIED' ? '未授予位置权限，暂按城市展示医院' : '暂未获取到有效定位，可切换城市浏览' }}
        </text>
        <text
          v-if="locationStatus === 'DENIED'"
          class="eh-loc-fallback-link"
          @click="openLocationSetting"
        >
          去开启定位
        </text>
      </view>

      <PageState v-if="loading" status="loading" message="正在查询附近医院..." />
      <PageState
        v-else-if="loadError"
        status="error"
        message="附近医院加载失败，请重试"
        @retry="fetchHospitals(true)"
      />
      <PageState
        v-else-if="hospitals.length === 0"
        status="empty"
        message="当前城市暂无收录医院"
        action-text="查看全部城市医院"
        @action="resetCityFilter"
      />

      <view v-else class="eh-hospital-list">
        <view
          v-for="item in hospitals"
          :key="item.id"
          class="eh-hospital-card"
        >
          <view class="eh-hospital-name">{{ item.name }}</view>

          <view class="eh-hospital-meta-row">
            <view class="eh-hospital-info">
              <view>地址：{{ item.address }}</view>
              <view @click="callHospital(item.phone)">
                电话：{{ item.phone || '暂无' }}
              </view>
              <view>营业时间：{{ item.businessHours || '请咨询医院门诊电话' }}</view>
            </view>

            <view class="eh-hospital-dist">
              <image class="eh-pin-icon" :src="ICON_PIN_GRAY" mode="aspectFit" />
              <text>{{ item.distanceText }}</text>
            </view>
          </view>

          <view class="eh-hospital-actions">
            <button class="btn-reset eh-hospital-btn" @click="handleBooking(item)">
              <image class="eh-btn-icon" :src="ICON_CROSS_BADGE_WHITE" mode="aspectFit" />
              <text>去挂号</text>
            </button>
            <button class="btn-reset eh-hospital-btn" @click="handleNavigate(item)">
              <image class="eh-btn-icon" :src="ICON_NAV_PLANE_WHITE" mode="aspectFit" />
              <text>导航前往</text>
            </button>
          </view>
        </view>

        <view class="eh-load-more-wrap">
          <text
            v-if="hasMore"
            class="eh-load-more-text"
            @click="fetchHospitals(false)"
          >
            {{ loadingMore ? '正在加载...' : '点击加载更多' }}
          </text>
          <text v-else class="eh-load-more-text">已加载全部附近医院</text>
        </view>
      </view>
    </scroll-view>

    <!-- 城市选择抽屉（供无定位时替代筛选） -->
    <view v-if="showCityPicker" class="dialog-mask bottom" @click="showCityPicker = false">
      <view class="eh-sheet-box" @click.stop>
        <view class="eh-sheet-header">
          <text class="eh-sheet-title">选择城市</text>
          <button class="btn-reset eh-sheet-close" @click="showCityPicker = false">
            <image class="eh-close-icon" :src="ICON_CLOSE_DARK" mode="aspectFit" />
          </button>
        </view>
        <view class="eh-city-list">
          <button
            v-for="cityItem in availableCities"
            :key="cityItem"
            class="btn-reset eh-city-row"
            @click="selectCity(cityItem)"
          >
            <text>{{ cityItem }}</text>
            <image
              v-if="selectedCity === cityItem"
              class="eh-check-icon"
              :src="ICON_CHECK_BLUE"
              mode="aspectFit"
            />
          </button>
        </view>
      </view>
    </view>

    <!-- 未接入第三方挂号服务的合规说明弹窗（绝不展示已挂号成功） -->
    <view v-if="showBookingModal && activeBookingHospital" class="dialog-mask center" @click="showBookingModal = false">
      <view class="eh-dialog-box" @click.stop>
        <view class="eh-dialog-title">预约挂号说明</view>
        <view class="eh-dialog-desc">
          {{ activeBookingHospital.bookingNotice }}
        </view>
        <view class="eh-dialog-hosp">
          医院电话：{{ activeBookingHospital.phone || '暂无' }}
        </view>
        <view class="eh-dialog-actions">
          <button class="btn-reset eh-dialog-btn cancel" @click="showBookingModal = false">
            关闭
          </button>
          <button
            class="btn-reset eh-dialog-btn confirm"
            @click="callHospital(activeBookingHospital.phone); showBookingModal = false"
          >
            拨打医院电话
          </button>
        </view>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.hospitals-page {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background: #f7f8fa;
}

.eh-hospital-sky {
  flex: none;
  background: #bedaff;
  min-height: 76px;
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 6px 16px 14px;
}

.eh-hospital-back {
  position: absolute;
  left: 12px;
  top: 50%;
  transform: translateY(-50%);
  width: 32px;
  height: 32px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.eh-back-icon {
  width: 22px;
  height: 22px;
}

.eh-hospital-title {
  font-size: 20px;
  font-weight: 500;
  color: #1d2129;
}

.eh-hospital-scroll {
  flex: 1;
  min-height: 0;
  padding: 16px 14px calc(env(safe-area-inset-bottom) + 20px);
  box-sizing: border-box;
}

.eh-hospital-summary-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 0 4px 14px;
  gap: 8px;
}

.eh-hospital-summary {
  font-size: 15px;
  color: #4e5969;
}

.eh-hospital-summary .num {
  color: #165dff;
  font-weight: 500;
  margin: 0 1px;
}

.eh-summary-actions {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}

.eh-summary-link {
  color: #165dff;
}

.eh-summary-divider {
  color: #c9cdd4;
}

.eh-loc-fallback-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff7e8;
  border-radius: 8px;
  padding: 8px 12px;
  margin-bottom: 12px;
  font-size: 12px;
}

.eh-loc-fallback-text {
  color: #d25f00;
}

.eh-loc-fallback-link {
  color: #165dff;
  flex: none;
  margin-left: 8px;
}

.eh-hospital-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.eh-hospital-card {
  background: #ffffff;
  border-radius: 12px;
  padding: 20px 18px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.03);
}

.eh-hospital-name {
  font-size: 18px;
  font-weight: 500;
  color: #1d2129;
  margin-bottom: 12px;
}

.eh-hospital-meta-row {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 10px;
}

.eh-hospital-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 7px;
  font-size: 14px;
  color: #86909c;
}

.eh-hospital-dist {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 14px;
  color: #86909c;
  padding-bottom: 1px;
}

.eh-pin-icon {
  width: 16px;
  height: 16px;
}

.eh-hospital-actions {
  margin-top: 18px;
  display: flex;
  align-items: center;
  gap: 16px;
}

.eh-hospital-btn {
  flex: 1;
  height: 40px;
  border-radius: 999px;
  background: #165dff;
  color: #ffffff;
  font-size: 15px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

.eh-btn-icon {
  width: 17px;
  height: 17px;
}

.eh-load-more-wrap {
  padding: 16px 0 8px;
  text-align: center;
}

.eh-load-more-text {
  font-size: 13px;
  color: #86909c;
}

.dialog-mask {
  position: fixed;
  inset: 0;
  z-index: 80;
  background: rgba(0, 0, 0, 0.48);
  display: flex;
}

.dialog-mask.bottom {
  align-items: flex-end;
}

.dialog-mask.center {
  align-items: center;
  justify-content: center;
  padding: 24px;
}

.eh-sheet-box {
  width: 100%;
  background: #ffffff;
  border-radius: 16px 16px 0 0;
  padding: 18px 20px calc(env(safe-area-inset-bottom) + 20px);
}

.eh-sheet-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 10px;
  border-bottom: 1px solid #f2f3f5;
}

.eh-sheet-title {
  font-size: 17px;
  font-weight: 500;
  color: #1d2129;
}

.eh-sheet-close {
  width: 28px;
  height: 28px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.eh-close-icon {
  width: 16px;
  height: 16px;
}

.eh-city-list {
  padding-top: 6px;
}

.eh-city-row {
  width: 100%;
  height: 48px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 15px;
  color: #1d2129;
}

.eh-check-icon {
  width: 18px;
  height: 18px;
}

.eh-dialog-box {
  width: 100%;
  max-width: 320px;
  background: #ffffff;
  border-radius: 14px;
  padding: 20px 18px 16px;
}

.eh-dialog-title {
  font-size: 17px;
  font-weight: 600;
  color: #1d2129;
  text-align: center;
}

.eh-dialog-desc {
  margin-top: 10px;
  font-size: 14px;
  line-height: 1.6;
  color: #4e5969;
}

.eh-dialog-hosp {
  margin-top: 8px;
  font-size: 13px;
  color: #165dff;
}

.eh-dialog-actions {
  margin-top: 16px;
  display: flex;
  gap: 10px;
}

.eh-dialog-btn {
  flex: 1;
  height: 38px;
  line-height: 38px;
  border-radius: 999px;
  font-size: 14px;
  text-align: center;
}

.eh-dialog-btn.cancel {
  background: #f2f3f5;
  color: #4e5969;
}

.eh-dialog-btn.confirm {
  background: #165dff;
  color: #ffffff;
}
</style>
