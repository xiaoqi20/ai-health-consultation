<script setup lang="ts">
import UCharts from '@qiun/ucharts'
import { computed, getCurrentInstance, nextTick, onMounted, ref, watch } from 'vue'
import type { HeartRateChartPoint } from '@/utils/ble/types'

interface Props {
  points: HeartRateChartPoint[]
  heightPx?: number
}

const props = withDefaults(defineProps<Props>(), {
  heightPx: 170,
})

const instance = getCurrentInstance()
const canvasId = `hr-live-${Math.random().toString(36).slice(2, 10)}`
const chartWidth = ref<number>(300)
const chartInstance = ref<UCharts | null>(null)

const hasPoints = computed(() => props.points.length > 0)

function resolveChartWidth(): number {
  try {
    const sys = uni.getSystemInfoSync()
    const winW = sys.windowWidth || 375
    return Math.max(240, Math.min(winW - 72, 500))
  } catch {
    return 300
  }
}

function buildAxisRange(): { min: number; max: number; tofix: number } {
  const values = props.points.map((p) => p.bpm)
  if (values.length === 0) {
    return { min: 45, max: 140, tofix: 0 }
  }
  const minVal = Math.min(...values)
  const maxVal = Math.max(...values)
  return {
    min: Math.max(35, Math.floor((minVal - 10) / 5) * 5),
    max: Math.min(200, Math.ceil((maxVal + 12) / 5) * 5),
    tofix: 0,
  }
}

function buildDisplaySeries() {
  const categories = props.points.map((item) => item.timeLabel)
  const values = props.points.map((item) => item.bpm)
  return {
    categories,
    series: [
      {
        name: '实时心率',
        data: values,
        color: '#F53F3F',
      },
    ],
  }
}

function renderChart(): void {
  if (!hasPoints.value) {
    chartInstance.value = null
    return
  }

  chartWidth.value = resolveChartWidth()
  const { categories, series } = buildDisplaySeries()
  const yAxisRange = buildAxisRange()

  if (chartInstance.value) {
    chartInstance.value.updateData({
      categories,
      series,
    })
    return
  }

  const ctx = uni.createCanvasContext(canvasId, instance?.proxy ?? undefined)
  chartInstance.value = new UCharts({
    type: 'line',
    context: ctx,
    width: chartWidth.value,
    height: props.heightPx,
    categories,
    series,
    animation: false,
    background: '#FFFFFF',
    color: ['#F53F3F'],
    padding: [12, 10, 6, 6],
    dataLabel: false,
    dataPointShape: false,
    legend: {
      show: false,
    },
    xAxis: {
      disableGrid: true,
      itemCount: 4,
      fontColor: '#86909C',
      fontSize: 10,
      axisLineColor: '#E5E6EB',
    },
    yAxis: {
      gridType: 'dash',
      gridColor: '#F2F3F5',
      splitNumber: 4,
      data: [yAxisRange],
    },
    extra: {
      line: {
        type: 'curve',
        width: 2.2,
        activeType: 'hollow',
      },
      tooltip: {
        showBox: true,
        showArrow: true,
      },
    },
  })
}

function handleTouchStart(event: unknown): void {
  if (!chartInstance.value || !hasPoints.value) return
  chartInstance.value.showToolTip(event, {
    format: (item, category) => `${category} 心率: ${item.data} bpm`,
  })
}

onMounted(() => {
  void nextTick(() => {
    renderChart()
  })
})

watch(
  () => props.points.length,
  () => {
    void nextTick(() => {
      renderChart()
    })
  },
)
</script>

<template>
  <view class="hr-chart-wrap">
    <view v-if="hasPoints" class="hr-canvas-box">
      <canvas
        :id="canvasId"
        :canvas-id="canvasId"
        class="hr-canvas"
        :style="{ width: `${chartWidth}px`, height: `${heightPx}px` }"
        @touchstart="handleTouchStart"
      />
      <view class="hr-chart-foot">仅内存展示近 {{ points.length }} 秒实时心率波形，每 30 秒自动汇总同步</view>
    </view>
    <view v-else class="hr-chart-empty">
      <text class="hr-empty-title">等待手环推送实时心率信号...</text>
      <text class="hr-empty-sub">请将手环贴合手腕佩戴，并保持心率广播处于开启状态</text>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.hr-chart-wrap {
  width: 100%;
}

.hr-canvas-box {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.hr-canvas {
  display: block;
}

.hr-chart-foot {
  margin-top: 4px;
  font-size: 11px;
  color: var(--text-3);
  text-align: center;
}

.hr-chart-empty {
  padding: 24px 12px;
  border-radius: 10px;
  background-color: #F7F8FA;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 4px;
}

.hr-empty-title {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-2);
}

.hr-empty-sub {
  font-size: 11px;
  color: var(--text-3);
}
</style>
