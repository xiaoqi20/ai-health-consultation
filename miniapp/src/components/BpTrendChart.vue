<script setup lang="ts">
import UCharts from '@qiun/ucharts'
import { computed, getCurrentInstance, nextTick, onMounted, ref, watch } from 'vue'
import type { HealthTrendVO } from '@/types/health'

interface Props {
  trend: HealthTrendVO | null
  heightPx?: number
}

const props = withDefaults(defineProps<Props>(), {
  heightPx: 210,
})

const instance = getCurrentInstance()
const canvasId = `health-trend-${Math.random().toString(36).slice(2, 10)}`
const chartWidth = ref<number>(300)
const chartInstance = ref<UCharts | null>(null)

const hasValidData = computed(() => Boolean(props.trend?.hasAnyData && props.trend.categories.length > 0))

function resolveChartWidth(): number {
  try {
    const sys = uni.getSystemInfoSync()
    const winW = sys.windowWidth || 375
    return Math.max(260, Math.min(winW - 64, 520))
  } catch {
    return 300
  }
}

function buildChartSeries() {
  const trend = props.trend
  if (!trend) return []
  return trend.series.map((item) => ({
    name: item.name,
    data: item.values,
    color: item.color,
    connectNulls: false,
  }))
}

function resolveAxisRange(): { min?: number; max?: number; tofix: number } {
  const metricType = props.trend?.metricType
  if (metricType === 'BLOOD_PRESSURE') {
    return { min: 40, max: 180, tofix: 0 }
  }
  if (metricType === 'BLOOD_OXYGEN') {
    return { min: 80, max: 100, tofix: 0 }
  }
  if (metricType === 'BLOOD_GLUCOSE') {
    return { min: 2, tofix: 1 }
  }
  return { min: 40, tofix: 0 }
}

function renderChart(): void {
  if (!hasValidData.value || !props.trend) {
    chartInstance.value = null
    return
  }

  chartWidth.value = resolveChartWidth()
  const categories = props.trend.categories
  const series = buildChartSeries()
  const axisRange = resolveAxisRange()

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
    animation: true,
    background: '#FFFFFF',
    color: series.map((s) => s.color || '#165DFF'),
    padding: [16, 12, 8, 8],
    dataLabel: false,
    dataPointShape: true,
    legend: {
      show: false,
    },
    xAxis: {
      disableGrid: true,
      itemCount: Math.min(categories.length, 6),
      fontColor: '#86909C',
      fontSize: 11,
      axisLineColor: '#C9CDD4',
    },
    yAxis: {
      gridType: 'dash',
      gridColor: '#E5E6EB',
      splitNumber: 4,
      data: [axisRange],
    },
    extra: {
      line: {
        type: 'straight',
        width: 2,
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
  if (!chartInstance.value || !props.trend) return
  const unit = props.trend.unit
  chartInstance.value.showToolTip(event, {
    format: (item, category) => {
      if (item.data === null || item.data === undefined) {
        return `${category} ${item.name}: 当日无测量记录`
      }
      return `${category} ${item.name}: ${item.data} ${unit}`
    },
  })
}

onMounted(() => {
  void nextTick(() => {
    renderChart()
  })
})

watch(
  () => props.trend,
  () => {
    void nextTick(() => {
      renderChart()
    })
  },
  { deep: true },
)
</script>

<template>
  <view class="trend-chart-shell">
    <view v-if="hasValidData" class="trend-canvas-wrap">
      <canvas
        :id="canvasId"
        :canvas-id="canvasId"
        class="trend-canvas"
        :style="{ width: `${chartWidth}px`, height: `${heightPx}px` }"
        @touchstart="handleTouchStart"
      />
      <view class="trend-gap-tip">仅展示真实测量日期数据点，未测量日期保持空白不连线</view>
    </view>
    <view v-else class="trend-empty-box">
      <text class="trend-empty-title">近{{ trend?.days ?? 30 }}天暂无有效测量点</text>
      <text class="trend-empty-desc">记录或同步实测数据后，此处将真实绘制变化趋势曲线</text>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.trend-chart-shell {
  width: 100%;
}

.trend-canvas-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.trend-canvas {
  display: block;
}

.trend-gap-tip {
  margin-top: 6px;
  font-size: 11px;
  color: var(--text-3);
  text-align: center;
}

.trend-empty-box {
  padding: 26px 16px;
  border-radius: 10px;
  background-color: #F7F8FA;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 6px;
}

.trend-empty-title {
  font-size: 14px;
  font-weight: 500;
  color: var(--text-2);
}

.trend-empty-desc {
  font-size: 12px;
  color: var(--text-3);
}
</style>
