<script setup lang="ts">
/**
 * 通用响应式 ECharts 容器组件
 *
 * 自动管理图表实例初始化、配置响应更新、容器尺寸监听与销毁释放。
 */
import { onBeforeUnmount, onMounted, ref, watch } from 'vue';
import * as echarts from 'echarts';
import type { ECharts, EChartsOption } from 'echarts';

const props = withDefaults(
  defineProps<{
    /** ECharts 图表配置项 */
    option: EChartsOption;
    /** 图表容器高度 */
    height?: string;
  }>(),
  {
    height: '300px',
  }
);

const chartContainerRef = ref<HTMLDivElement | null>(null);
let chartInstance: ECharts | null = null;
let resizeObserver: ResizeObserver | null = null;

/**
 * 初始化或刷新图表渲染
 */
function renderChart(): void {
  const container = chartContainerRef.value;
  if (!container) {
    return;
  }
  if (!chartInstance) {
    chartInstance = echarts.init(container);
  }
  chartInstance.setOption(props.option, true);
}

onMounted(() => {
  renderChart();
  const container = chartContainerRef.value;
  if (container && typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => {
      chartInstance?.resize();
    });
    resizeObserver.observe(container);
  }
});

watch(
  () => props.option,
  () => {
    renderChart();
  },
  { deep: true }
);

onBeforeUnmount(() => {
  resizeObserver?.disconnect();
  resizeObserver = null;
  chartInstance?.dispose();
  chartInstance = null;
});
</script>

<template>
  <div ref="chartContainerRef" class="echart-box" :style="{ height: props.height }" />
</template>

<style scoped>
.echart-box {
  width: 100%;
}
</style>
