<script setup lang="ts">
/**
 * 健康预警规则配置页：支持指标与风险筛选、自然语言条件解读与可视化阈值编辑
 */
import { computed, reactive, ref, shallowRef } from 'vue';
import dayjs from 'dayjs';
import { message, Modal, type TableColumnsType } from 'ant-design-vue';
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import { useStaticTable } from '/@/composables/useStaticTable';
import {
  ENABLE_STATUS_OPTIONS,
  WARNING_METRIC_META,
  WARNING_METRIC_OPTIONS,
  WARNING_RISK_META,
  WARNING_RISK_OPTIONS,
  formatWarningCondition,
  type EnableStatus,
  type WarningMetricType,
  type WarningRiskLevel,
} from '/@/constants/business/warning-rule-const';
import type { HealthWarningRule, SaveWarningRuleForm } from '/@/api/business/warning-rule-api';
import WarningRuleDrawer from './components/warning-rule-drawer.vue';

/** 对齐数据库预置种子的 6 条预警规则静态数据集 */
const INITIAL_RULES: HealthWarningRule[] = [
  {
    id: 1,
    ruleCode: 'BP_HIGH_HIGH',
    metricType: 'BLOOD_PRESSURE',
    riskLevel: 'HIGH',
    conditionExpr: { primaryGte: 160, secondaryGte: 100, logic: 'OR' },
    titleTemplate: '血压明显升高提示',
    adviceTemplate:
      '本次测得血压显著高于常规参考区间，建议静坐休息 10 分钟后复测；如持续偏高或伴有头痛、胸闷等不适，请及时前往医疗机构由执业医师评估。',
    version: 'v1.0',
    status: 'ENABLED',
    effectiveAt: '2026-12-01 00:00:00',
    updatedAt: '2026-12-01 00:00:00',
  },
  {
    id: 2,
    ruleCode: 'BP_HIGH_MEDIUM',
    metricType: 'BLOOD_PRESSURE',
    riskLevel: 'MEDIUM',
    conditionExpr: { primaryGte: 140, secondaryGte: 90, logic: 'OR' },
    titleTemplate: '血压偏高关注提示',
    adviceTemplate:
      '本次测得血压高于常规参考范围，建议保持规律作息与连续监测，避免情绪波动或剧烈运动后立即测量，必要时线下咨询医生。',
    version: 'v1.0',
    status: 'ENABLED',
    effectiveAt: '2026-12-01 00:00:00',
    updatedAt: '2026-12-01 00:00:00',
  },
  {
    id: 3,
    ruleCode: 'HR_HIGH_MEDIUM',
    metricType: 'HEART_RATE',
    riskLevel: 'MEDIUM',
    conditionExpr: { primaryGt: 100 },
    titleTemplate: '静息心率偏快提示',
    adviceTemplate:
      '本次测得心率高于常见静息参考区间（60~100 次/分），建议在安静状态下休息片刻后复测；若静息状态持续偏快或感心悸不适，请及时就医。',
    version: 'v1.0',
    status: 'ENABLED',
    effectiveAt: '2026-12-01 00:00:00',
    updatedAt: '2026-12-01 00:00:00',
  },
  {
    id: 4,
    ruleCode: 'HR_LOW_MEDIUM',
    metricType: 'HEART_RATE',
    riskLevel: 'MEDIUM',
    conditionExpr: { primaryLt: 50 },
    titleTemplate: '心率偏慢关注提示',
    adviceTemplate:
      '本次测得心率低于常见参考区间，如您非长期耐力运动人群或伴有头晕、乏力等症状，建议及时前往医院完善心电图等相关检查。',
    version: 'v1.0',
    status: 'ENABLED',
    effectiveAt: '2026-12-01 00:00:00',
    updatedAt: '2026-12-01 00:00:00',
  },
  {
    id: 5,
    ruleCode: 'BG_HIGH_MEDIUM',
    metricType: 'BLOOD_GLUCOSE',
    riskLevel: 'MEDIUM',
    conditionExpr: { primaryGte: 7.0 },
    titleTemplate: '血糖偏高关注提示',
    adviceTemplate:
      '本次血糖测量值偏高，建议结合空腹或餐后状态持续记录变化趋势，均衡饮食并遵循医生建议开展日常监测与复查。',
    version: 'v1.0',
    status: 'ENABLED',
    effectiveAt: '2026-12-01 00:00:00',
    updatedAt: '2026-12-01 00:00:00',
  },
  {
    id: 6,
    ruleCode: 'SPO2_LOW_HIGH',
    metricType: 'BLOOD_OXYGEN',
    riskLevel: 'HIGH',
    conditionExpr: { primaryLt: 94 },
    titleTemplate: '血氧饱和度偏低提示',
    adviceTemplate:
      '本次血氧饱和度低于 94%，建议检查测量手指温暖与贴合情况后重新规范测量；若确认偏低或伴有胸闷、呼吸不畅，请立即就医。',
    version: 'v1.0',
    status: 'ENABLED',
    effectiveAt: '2026-12-01 00:00:00',
    updatedAt: '2026-12-01 00:00:00',
  },
];

const rulesList = ref<HealthWarningRule[]>(INITIAL_RULES.map((item) => ({ ...item })));

const queryForm = reactive<{
  keyword: string;
  metricType?: WarningMetricType;
  riskLevel?: WarningRiskLevel;
  status?: EnableStatus;
}>({
  keyword: '',
  metricType: undefined,
  riskLevel: undefined,
  status: undefined,
});

const drawerOpen = shallowRef(false);
const editingRule = ref<HealthWarningRule | null>(null);

const columns: TableColumnsType<HealthWarningRule> = [
  { title: '规则名称 / 编码', dataIndex: 'titleTemplate', key: 'titleTemplate', width: 220 },
  { title: '监测指标', dataIndex: 'metricType', key: 'metricType', width: 115 },
  { title: '风险级别', dataIndex: 'riskLevel', key: 'riskLevel', width: 120 },
  { title: '触发条件', key: 'condition', width: 280 },
  { title: '版本', dataIndex: 'version', key: 'version', width: 80, align: 'center' },
  { title: '启停状态', dataIndex: 'status', key: 'status', width: 110, align: 'center' },
  { title: '更新时间', dataIndex: 'updatedAt', key: 'updatedAt', width: 165 },
  { title: '操作', key: 'action', width: 165, fixed: 'right' },
];

const filteredRules = computed(() => {
  const kw = queryForm.keyword.trim().toLowerCase();
  return rulesList.value.filter((item) => {
    const matchKw =
      !kw ||
      item.ruleCode.toLowerCase().includes(kw) ||
      item.titleTemplate.toLowerCase().includes(kw) ||
      item.adviceTemplate.toLowerCase().includes(kw);
    const matchMetric = !queryForm.metricType || item.metricType === queryForm.metricType;
    const matchRisk = !queryForm.riskLevel || item.riskLevel === queryForm.riskLevel;
    const matchStatus = !queryForm.status || item.status === queryForm.status;
    return matchKw && matchMetric && matchRisk && matchStatus;
  });
});

const { pagedList, pagination, handleTableChange, resetPage } = useStaticTable(filteredRules);

function handleSearch(): void {
  resetPage();
}

function handleReset(): void {
  queryForm.keyword = '';
  queryForm.metricType = undefined;
  queryForm.riskLevel = undefined;
  queryForm.status = undefined;
  resetPage();
}

function handleRefresh(): void {
  message.success('已刷新预警规则列表');
}

function openCreateDrawer(): void {
  editingRule.value = null;
  drawerOpen.value = true;
}

function openEditDrawer(rule: HealthWarningRule): void {
  editingRule.value = rule;
  drawerOpen.value = true;
}

/**
 * 查看完整健康提示文案
 */
function openAdvicePreview(rule: HealthWarningRule): void {
  Modal.info({
    title: `${rule.titleTemplate}（${rule.ruleCode}）`,
    content: rule.adviceTemplate,
    okText: '关闭',
    width: 500,
  });
}

function getMetricLabel(metricType: WarningMetricType): string {
  return WARNING_METRIC_META[metricType].label;
}

function getRiskMeta(riskLevel: WarningRiskLevel) {
  return WARNING_RISK_META[riskLevel];
}

/**
 * 行内启停状态切换
 */
function handleToggleStatus(rule: HealthWarningRule, checked: unknown): void {
  rule.status = checked ? 'ENABLED' : 'DISABLED';
  rule.updatedAt = dayjs().format('YYYY-MM-DD HH:mm:ss');
  message.success(`规则「${rule.ruleCode}」已${rule.status === 'ENABLED' ? '启用' : '停用'}`);
}

/**
 * 保存新增或编辑的预警规则
 */
function handleSaveRule(payload: SaveWarningRuleForm, editingId: number | null): void {
  const now = dayjs().format('YYYY-MM-DD HH:mm:ss');
  if (editingId !== null) {
    const target = rulesList.value.find((item) => item.id === editingId);
    if (!target) {
      return;
    }
    target.metricType = payload.metricType;
    target.riskLevel = payload.riskLevel;
    target.conditionExpr = payload.conditionExpr;
    target.titleTemplate = payload.titleTemplate;
    target.adviceTemplate = payload.adviceTemplate;
    target.version = payload.version;
    target.status = payload.status;
    target.updatedAt = now;
    message.success('预警规则已更新');
    return;
  }

  const duplicated = rulesList.value.some((item) => item.ruleCode === payload.ruleCode);
  if (duplicated) {
    message.warning(`规则编码 ${payload.ruleCode} 已存在`);
    return;
  }

  const nextId = rulesList.value.reduce((maxId, item) => Math.max(maxId, item.id), 0) + 1;
  rulesList.value.unshift({
    id: nextId,
    ruleCode: payload.ruleCode,
    metricType: payload.metricType,
    riskLevel: payload.riskLevel,
    conditionExpr: payload.conditionExpr,
    titleTemplate: payload.titleTemplate,
    adviceTemplate: payload.adviceTemplate,
    version: payload.version,
    status: payload.status,
    effectiveAt: now,
    updatedAt: now,
  });
  resetPage();
  message.success('已新增健康预警规则');
}
</script>

<template>
  <div class="medical-page">
    <a-card :bordered="false" class="medical-filter-card">
      <a-form layout="inline" class="medical-filter-form" :model="queryForm">
        <a-form-item label="关键词">
          <a-input
            v-model:value="queryForm.keyword"
            placeholder="规则编码 / 标题"
            allow-clear
            style="width: 190px"
            @press-enter="handleSearch"
          />
        </a-form-item>
        <a-form-item label="监测指标">
          <a-select
            v-model:value="queryForm.metricType"
            :options="WARNING_METRIC_OPTIONS"
            placeholder="全部指标"
            allow-clear
            style="width: 135px"
          />
        </a-form-item>
        <a-form-item label="风险级别">
          <a-select
            v-model:value="queryForm.riskLevel"
            :options="WARNING_RISK_OPTIONS"
            placeholder="全部级别"
            allow-clear
            style="width: 135px"
          />
        </a-form-item>
        <a-form-item label="状态">
          <a-select
            v-model:value="queryForm.status"
            :options="ENABLE_STATUS_OPTIONS"
            placeholder="全部状态"
            allow-clear
            style="width: 120px"
          />
        </a-form-item>
        <a-form-item>
          <a-space>
            <a-button type="primary" @click="handleSearch">
              <template #icon><SearchOutlined /></template>
              查询
            </a-button>
            <a-button @click="handleReset">
              <template #icon><ReloadOutlined /></template>
              重置
            </a-button>
          </a-space>
        </a-form-item>
      </a-form>
    </a-card>

    <a-card :bordered="false" class="medical-table-card">
      <div class="smart-table-btn-block">
        <div class="smart-table-operate-block">
          <a-button type="primary" @click="openCreateDrawer">
            <template #icon><PlusOutlined /></template>
            新增预警规则
          </a-button>
        </div>
        <div class="smart-table-setting-block">
          <TableOperator :refresh="handleRefresh" />
        </div>
      </div>

      <a-table
        row-key="id"
        :columns="columns"
        :data-source="pagedList"
        :pagination="pagination"
        :scroll="{ x: 1120 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'titleTemplate'">
            <div class="medical-cell-title">{{ record.titleTemplate }}</div>
            <div class="medical-cell-sub code-font">{{ record.ruleCode }}</div>
          </template>

          <template v-else-if="column.key === 'metricType'">
            <a-tag color="blue">{{ getMetricLabel(record.metricType) }}</a-tag>
          </template>

          <template v-else-if="column.key === 'riskLevel'">
            <a-tag :color="getRiskMeta(record.riskLevel).color">
              {{ getRiskMeta(record.riskLevel).label }}
            </a-tag>
          </template>

          <template v-else-if="column.key === 'condition'">
            <span class="condition-summary">{{ formatWarningCondition(record.metricType, record.conditionExpr) }}</span>
          </template>

          <template v-else-if="column.key === 'status'">
            <a-switch
              :checked="record.status === 'ENABLED'"
              checked-children="启用"
              un-checked-children="停用"
              @change="(val: unknown) => handleToggleStatus(record, val)"
            />
          </template>

          <template v-else-if="column.key === 'updatedAt'">
            <span class="tabular-nums">{{ record.updatedAt }}</span>
          </template>

          <template v-else-if="column.key === 'action'">
            <div class="smart-table-operate">
              <a-button type="link" size="small" @click="openEditDrawer(record)">编辑</a-button>
              <a-divider type="vertical" />
              <a-button type="link" size="small" @click="openAdvicePreview(record)">查看文案</a-button>
            </div>
          </template>
        </template>
      </a-table>
    </a-card>

    <WarningRuleDrawer v-model:open="drawerOpen" :editing-rule="editingRule" @save="handleSaveRule" />
  </div>
</template>

<style scoped lang="less">
.code-font {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}

.condition-summary {
  font-weight: 500;
  color: #1e293b;
}
</style>
