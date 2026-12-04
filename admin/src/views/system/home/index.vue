<script setup lang="ts">
/**
 * 工作台首页：展示平台真实运营 KPI、ECharts 可视化盘点与常用功能入口
 */
import { computed, onMounted, ref, shallowRef, type Component } from 'vue';
import { useRouter } from 'vue-router';
import dayjs from 'dayjs';
import type { EChartsOption } from 'echarts';
import {
  AlertOutlined,
  ArrowRightOutlined,
  BankOutlined,
  BulbOutlined,
  CheckCircleOutlined,
  CommentOutlined,
  DatabaseOutlined,
  FileTextOutlined,
  IdcardOutlined,
  MessageOutlined,
  ReloadOutlined,
  RobotOutlined,
  TeamOutlined,
} from '@ant-design/icons-vue';
import EchartBox from '/@/components/support/echart-box/index.vue';
import { dashboardApi, type DashboardOverview } from '/@/api/system/dashboard-api';

/** KPI 统计卡片配置 */
interface KpiCardConfig {
  /** 对应概览接口字段 */
  key: keyof DashboardOverview;
  /** 指标名称 */
  title: string;
  /** 单位 */
  unit: string;
  /** 点击跳转路由 */
  targetPath?: string;
  /** 主题色值 */
  accentColor: string;
  /** 浅色背景 */
  softBg: string;
  /** 图标组件 */
  icon: Component;
}

const router = useRouter();

/** 后端返回的真实概览数据 */
const overview = ref<DashboardOverview | null>(null);
/** 加载状态 */
const loading = shallowRef(false);
/** 异常提示 */
const errorMsg = shallowRef('');
/** 最近刷新时间文案 */
const lastUpdatedText = shallowRef('');

/** 8 项核心指标定义 */
const kpiConfigs: KpiCardConfig[] = [
  {
    key: 'totalUsers',
    title: '注册患者用户',
    unit: '人',
    accentColor: '#165DFF',
    softBg: '#EEF4FF',
    icon: TeamOutlined,
  },
  {
    key: 'totalConsultSessions',
    title: 'AI 问诊会话',
    unit: '次',
    targetPath: '/business/knowledge',
    accentColor: '#2563EB',
    softBg: '#EFF6FF',
    icon: RobotOutlined,
  },
  {
    key: 'pendingFeedbackCount',
    title: '待处理反馈',
    unit: '条',
    targetPath: '/business/feedback',
    accentColor: '#D97706',
    softBg: '#FFFBEB',
    icon: CommentOutlined,
  },
  {
    key: 'indexedKnowledgeCount',
    title: '已入库知识文档',
    unit: '篇',
    targetPath: '/business/knowledge',
    accentColor: '#16A34A',
    softBg: '#F0FDF4',
    icon: CheckCircleOutlined,
  },
  {
    key: 'totalKnowledgeCount',
    title: '知识库文档总数',
    unit: '篇',
    targetPath: '/business/knowledge',
    accentColor: '#0284C7',
    softBg: '#F0F9FF',
    icon: FileTextOutlined,
  },
  {
    key: 'onlineExpertCount',
    title: '在线接诊专家',
    unit: '位',
    targetPath: '/business/expert',
    accentColor: '#1D4ED8',
    softBg: '#EEF2FF',
    icon: IdcardOutlined,
  },
  {
    key: 'enabledHospitalCount',
    title: '启用附近医院',
    unit: '家',
    targetPath: '/business/hospital',
    accentColor: '#334155',
    softBg: '#F1F5F9',
    icon: BankOutlined,
  },
  {
    key: 'enabledRuleCount',
    title: '启用预警规则',
    unit: '条',
    targetPath: '/business/warning-rule',
    accentColor: '#EA580C',
    softBg: '#FFF7ED',
    icon: AlertOutlined,
  },
];

/** 常用功能入口 */
const quickModules = [
  { path: '/business/knowledge', title: 'RAG 医学知识库', icon: DatabaseOutlined, color: '#165DFF' },
  { path: '/business/warning-rule', title: '健康预警规则', icon: AlertOutlined, color: '#EA580C' },
  { path: '/business/daily-tip', title: '每日小常识', icon: BulbOutlined, color: '#16A34A' },
  { path: '/business/expert', title: '在线专家', icon: IdcardOutlined, color: '#1D4ED8' },
  { path: '/business/hospital', title: '附近医院', icon: BankOutlined, color: '#0284C7' },
  { path: '/business/feedback', title: '运营与反馈', icon: MessageOutlined, color: '#D97706' },
];

/** 今日日期展示 */
const todayLabel = computed(() => dayjs().format('YYYY年MM月DD日'));

/** 组装 8 张 KPI 卡片数据 */
const kpiCards = computed(() => {
  const data = overview.value;
  if (!data) {
    return [];
  }
  return kpiConfigs.map((cfg) => ({
    ...cfg,
    value: data[cfg.key],
  }));
});

/** 知识库入库完成率（0~100） */
const knowledgeIndexRate = computed(() => {
  const data = overview.value;
  if (!data || data.totalKnowledgeCount <= 0) {
    return 0;
  }
  return Math.min(100, Math.round((data.indexedKnowledgeCount / data.totalKnowledgeCount) * 100));
});

/** 柱状图配置：平台核心运营与医疗资源盘点 */
const resourceBarOption = computed<EChartsOption>(() => {
  const data = overview.value;
  const values = data
    ? [
        data.totalUsers,
        data.totalConsultSessions,
        data.totalKnowledgeCount,
        data.indexedKnowledgeCount,
        data.onlineExpertCount,
        data.enabledHospitalCount,
        data.enabledRuleCount,
        data.pendingFeedbackCount,
      ]
    : [0, 0, 0, 0, 0, 0, 0, 0];

  return {
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
    },
    grid: {
      left: 16,
      right: 16,
      top: 28,
      bottom: 12,
      containLabel: true,
    },
    xAxis: {
      type: 'category',
      data: ['患者用户', 'AI会话', '知识文档', '已入库', '在线专家', '启用医院', '预警规则', '待办反馈'],
      axisLine: { lineStyle: { color: '#E2E8F0' } },
      axisTick: { show: false },
      axisLabel: { color: '#64748B', fontSize: 12 },
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      splitLine: { lineStyle: { color: '#F1F5F9', type: 'dashed' } },
      axisLabel: { color: '#94A3B8', fontSize: 12 },
    },
    series: [
      {
        name: '当前数量',
        type: 'bar',
        barWidth: 26,
        data: values,
        label: {
          show: true,
          position: 'top',
          color: '#334155',
          fontWeight: 600,
        },
        itemStyle: {
          borderRadius: [6, 6, 0, 0],
          color: (params) => {
            const palette = [
              '#165DFF',
              '#2563EB',
              '#0284C7',
              '#16A34A',
              '#1D4ED8',
              '#334155',
              '#EA580C',
              '#D97706',
            ];
            return palette[params.dataIndex % palette.length];
          },
        },
      },
    ],
  };
});

/** 环形图配置：知识库向量入库分布 */
const knowledgePieOption = computed<EChartsOption>(() => {
  const data = overview.value;
  const total = data?.totalKnowledgeCount ?? 0;
  const indexed = data?.indexedKnowledgeCount ?? 0;
  const unindexed = Math.max(0, total - indexed);

  const seriesData =
    total > 0
      ? [
          { value: indexed, name: '已向量化入库', itemStyle: { color: '#165DFF' } },
          { value: unindexed, name: '待入库 / 异常', itemStyle: { color: '#E2E8F0' } },
        ]
      : [{ value: 1, name: '暂无知识文档', itemStyle: { color: '#E2E8F0' } }];

  return {
    tooltip: {
      trigger: 'item',
      formatter: total > 0 ? '{b}: {c} 篇 ({d}%)' : '暂未上传知识库文档',
    },
    legend: {
      bottom: 4,
      icon: 'circle',
      itemWidth: 10,
      itemHeight: 10,
      textStyle: { color: '#475569', fontSize: 12 },
    },
    series: [
      {
        name: '知识库状态',
        type: 'pie',
        radius: ['54%', '76%'],
        center: ['50%', '45%'],
        avoidLabelOverlap: false,
        itemStyle: {
          borderRadius: 6,
          borderColor: '#FFFFFF',
          borderWidth: 3,
        },
        label: {
          show: true,
          position: 'center',
          formatter: () => `{rate|${knowledgeIndexRate.value}%}\n{sub|入库完成率}`,
          rich: {
            rate: {
              fontSize: 26,
              fontWeight: 700,
              color: '#0F172A',
              lineHeight: 34,
            },
            sub: {
              fontSize: 12,
              color: '#64748B',
            },
          },
        },
        data: seriesData,
      },
    ],
  };
});

/**
 * 加载工作台概览统计
 */
async function loadOverview(): Promise<void> {
  loading.value = true;
  errorMsg.value = '';
  try {
    overview.value = await dashboardApi.getOverview();
    lastUpdatedText.value = dayjs().format('HH:mm:ss');
  } catch {
    overview.value = null;
    errorMsg.value = '工作台统计加载失败，请确认 Java 后端服务已启动后重试';
  } finally {
    loading.value = false;
  }
}

/**
 * 跳转至指定页面
 *
 * @param path 目标路由路径
 */
function goPage(path?: string): void {
  if (path) {
    void router.push(path);
  }
}

onMounted(() => {
  void loadOverview();
});
</script>

<template>
  <div class="home-dashboard">
    <!-- 简洁工作台操作条 -->
    <div class="dashboard-toolbar">
      <div class="toolbar-left">
        <h2 class="toolbar-title">平台运营数据总览</h2>
        <span class="toolbar-date">{{ todayLabel }}</span>
        <span v-if="lastUpdatedText" class="toolbar-sync">同步于 {{ lastUpdatedText }}</span>
      </div>
      <a-space>
        <a-button :loading="loading" @click="loadOverview">
          <template #icon>
            <ReloadOutlined />
          </template>
          刷新数据
        </a-button>
        <a-button type="primary" @click="goPage('/business/knowledge')">
          管理知识库
          <ArrowRightOutlined />
        </a-button>
      </a-space>
    </div>

    <a-spin :spinning="loading">
      <a-alert v-if="errorMsg" class="error-alert" type="warning" show-icon :message="errorMsg">
        <template #action>
          <a-button size="small" type="primary" @click="loadOverview">重新加载</a-button>
        </template>
      </a-alert>

      <!-- 8 项 KPI 统计卡片 -->
      <a-row v-if="kpiCards.length > 0" :gutter="[16, 16]" class="kpi-grid">
        <a-col v-for="card in kpiCards" :key="card.key" :xs="24" :sm="12" :lg="6">
          <div
            class="kpi-card"
            :class="{ 'kpi-card--clickable': Boolean(card.targetPath) }"
            @click="goPage(card.targetPath)"
          >
            <div class="kpi-top">
              <div class="kpi-title-group">
                <div class="kpi-icon-box" :style="{ backgroundColor: card.softBg, color: card.accentColor }">
                  <component :is="card.icon" />
                </div>
                <span class="kpi-label">{{ card.title }}</span>
              </div>
              <ArrowRightOutlined v-if="card.targetPath" class="kpi-link-arrow" />
            </div>
            <div class="kpi-value-row">
              <span class="kpi-value tabular-nums">{{ card.value }}</span>
              <span class="kpi-unit">{{ card.unit }}</span>
            </div>
          </div>
        </a-col>
      </a-row>

      <a-card v-else-if="!loading && !errorMsg" :bordered="false">
        <a-empty description="暂无平台统计数据" />
      </a-card>
    </a-spin>

    <!-- ECharts 数据可视化看板 -->
    <a-row v-if="overview" :gutter="[16, 16]">
      <a-col :xs="24" :lg="15">
        <a-card :bordered="false" class="panel-card" title="平台医疗资源与运营盘点">
          <EchartBox :option="resourceBarOption" height="300px" />
        </a-card>
      </a-col>

      <a-col :xs="24" :lg="9">
        <a-card :bordered="false" class="panel-card" title="RAG 知识库向量化入库率">
          <template #extra>
            <a-tag color="blue">共 {{ overview.totalKnowledgeCount }} 篇</a-tag>
          </template>
          <EchartBox :option="knowledgePieOption" height="300px" />
        </a-card>
      </a-col>
    </a-row>

    <!-- 快捷入口 -->
    <a-card :bordered="false" class="panel-card" title="快捷入口">
      <div class="quick-grid">
        <div
          v-for="mod in quickModules"
          :key="mod.path"
          class="quick-tile"
          @click="goPage(mod.path)"
        >
          <div class="quick-tile-icon" :style="{ color: mod.color, backgroundColor: `${mod.color}12` }">
            <component :is="mod.icon" />
          </div>
          <span class="quick-tile-title">{{ mod.title }}</span>
        </div>
      </div>
    </a-card>
  </div>
</template>

<style scoped lang="less">
.home-dashboard {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.dashboard-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
}

.toolbar-left {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 12px;
}

.toolbar-title {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  color: #0f172a;
}

.toolbar-date,
.toolbar-sync {
  font-size: 13px;
  color: #64748b;
}

.error-alert {
  margin-bottom: 16px;
  border-radius: 12px;
}

.kpi-card {
  height: 100%;
  padding: 18px 20px;
  background: #ffffff;
  border: 1px solid var(--med-border);
  border-radius: 12px;
  box-shadow: var(--med-shadow-sm);
  transition: transform 0.18s ease, box-shadow 0.18s ease, border-color 0.18s ease;
}

.kpi-card--clickable {
  cursor: pointer;

  &:hover {
    transform: translateY(-2px);
    border-color: #b7ceff;
    box-shadow: var(--med-shadow-md);
  }
}

.kpi-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 14px;
}

.kpi-title-group {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.kpi-icon-box {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border-radius: 10px;
  font-size: 18px;
  flex-shrink: 0;
}

.kpi-link-arrow {
  font-size: 13px;
  color: #94a3b8;
  flex-shrink: 0;
  transition: transform 0.18s ease, color 0.18s ease;
}

.kpi-card--clickable:hover .kpi-link-arrow {
  color: #165dff;
  transform: translateX(2px);
}

.kpi-label {
  font-size: 16px;
  font-weight: 700;
  color: #1e293b;
  line-height: 1.3;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.kpi-value-row {
  display: flex;
  align-items: baseline;
  gap: 6px;
}

.kpi-value {
  font-size: 30px;
  font-weight: 700;
  line-height: 1.15;
  color: #0f172a;
}

.kpi-unit {
  font-size: 14px;
  font-weight: 500;
  color: #64748b;
}

.panel-card {
  height: 100%;
  border-radius: 12px;
}

.quick-grid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 12px;
}

.quick-tile {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid #edf2f7;
  background: #ffffff;
  cursor: pointer;
  transition: all 0.16s ease;

  &:hover {
    border-color: #bfd4ff;
    background: #f4f8ff;
  }
}

.quick-tile-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  font-size: 16px;
  flex-shrink: 0;
}

.quick-tile-title {
  font-size: 14px;
  font-weight: 600;
  color: #1e293b;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

@media (max-width: 1200px) {
  .quick-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .quick-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
