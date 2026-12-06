<script setup lang="ts">
/**
 * 健康预警规则配置页：支持真实后端分页检索、结构化条件展示与在线启停
 */
import { computed, onMounted, reactive, ref, shallowRef } from 'vue';
import { message, Modal, type TableColumnsType, type TablePaginationConfig } from 'ant-design-vue';
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import {
  ENABLE_STATUS_OPTIONS,
  WARNING_METRIC_META,
  WARNING_METRIC_OPTIONS,
  WARNING_RISK_META,
  WARNING_RISK_OPTIONS,
  type EnableStatus,
  type WarningMetricType,
  type WarningRiskLevel,
} from '/@/constants/business/warning-rule-const';
import { warningRuleApi, type HealthWarningRule } from '/@/api/business/warning-rule-api';
import WarningRuleDrawer from './components/warning-rule-drawer.vue';
import WarningConditionDisplay from './components/warning-condition-display.vue';

/** 列表加载状态 */
const loading = shallowRef(false);
/** 当前页预警规则数据 */
const rulesList = ref<HealthWarningRule[]>([]);
/** 总条数 */
const total = shallowRef(0);
/** 正在切换启停状态的规则 ID 集合 */
const togglingIds = ref<Set<number>>(new Set());

/** 筛选与分页查询条件 */
const queryForm = reactive<{
  keyword: string;
  metricType?: WarningMetricType;
  riskLevel?: WarningRiskLevel;
  status?: EnableStatus;
  pageNum: number;
  pageSize: number;
}>({
  keyword: '',
  metricType: undefined,
  riskLevel: undefined,
  status: undefined,
  pageNum: 1,
  pageSize: 10,
});

const drawerOpen = shallowRef(false);
const editingRule = ref<HealthWarningRule | null>(null);

const columns: TableColumnsType<HealthWarningRule> = [
  { title: '规则名称', dataIndex: 'titleTemplate', key: 'titleTemplate', width: 200 },
  { title: '监测指标', dataIndex: 'metricType', key: 'metricType', width: 115 },
  { title: '风险级别', dataIndex: 'riskLevel', key: 'riskLevel', width: 120 },
  { title: '触发条件', key: 'condition', width: 260 },
  { title: '版本', dataIndex: 'version', key: 'version', width: 80, align: 'center' },
  { title: '启停状态', dataIndex: 'status', key: 'status', width: 110, align: 'center' },
  { title: '更新时间', dataIndex: 'updatedAt', key: 'updatedAt', width: 165 },
  { title: '操作', key: 'action', width: 165, fixed: 'right' },
];

/** AntDV 受控分页配置 */
const pagination = computed<TablePaginationConfig>(() => ({
  current: queryForm.pageNum,
  pageSize: queryForm.pageSize,
  total: total.value,
  showSizeChanger: true,
  pageSizeOptions: ['10', '20', '50'],
  showTotal: (t: number) => `共 ${t} 条`,
}));

/**
 * 加载健康预警规则分页列表
 */
async function fetchRules(): Promise<void> {
  loading.value = true;
  try {
    const pageData = await warningRuleApi.pageRules({
      keyword: queryForm.keyword,
      metricType: queryForm.metricType,
      riskLevel: queryForm.riskLevel,
      status: queryForm.status,
      pageNum: queryForm.pageNum,
      pageSize: queryForm.pageSize,
    });
    rulesList.value = pageData.list;
    total.value = pageData.total;
    queryForm.pageNum = pageData.pageNum;
  } catch {
    // 错误提示已由 axios 统一弹窗
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  void fetchRules();
});

function handleSearch(): void {
  queryForm.pageNum = 1;
  void fetchRules();
}

function handleReset(): void {
  queryForm.keyword = '';
  queryForm.metricType = undefined;
  queryForm.riskLevel = undefined;
  queryForm.status = undefined;
  queryForm.pageNum = 1;
  void fetchRules();
}

async function handleRefresh(): Promise<void> {
  await fetchRules();
  message.success('已刷新预警规则列表');
}

function handleTableChange(pag: TablePaginationConfig): void {
  queryForm.pageNum = pag.current ?? 1;
  queryForm.pageSize = pag.pageSize ?? 10;
  void fetchRules();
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
    title: rule.titleTemplate,
    content: rule.adviceTemplate,
    okText: '关闭',
    width: 500,
  });
}

function getMetricLabel(metricType: WarningMetricType): string {
  return WARNING_METRIC_META[metricType]?.label ?? metricType;
}

function getRiskMeta(riskLevel: WarningRiskLevel) {
  return WARNING_RISK_META[riskLevel] ?? { label: riskLevel, color: 'default' };
}

function isToggling(id: number): boolean {
  return togglingIds.value.has(id);
}

/**
 * 行内启停状态切换（调用后端接口持久化）
 */
async function handleToggleStatus(rule: HealthWarningRule, checked: unknown): Promise<void> {
  if (togglingIds.value.has(rule.id)) {
    return;
  }
  const targetStatus: EnableStatus = checked ? 'ENABLED' : 'DISABLED';
  togglingIds.value = new Set(togglingIds.value).add(rule.id);
  try {
    const updated = await warningRuleApi.updateStatus(rule.id, targetStatus);
    const index = rulesList.value.findIndex((item) => item.id === rule.id);
    if (index !== -1) {
      rulesList.value[index] = updated;
    }
    message.success(`规则「${updated.titleTemplate}」已${updated.status === 'ENABLED' ? '启用' : '停用'}`);
  } catch {
    // 失败时保持原状态，错误提示由 axios 统一弹出
  } finally {
    const next = new Set(togglingIds.value);
    next.delete(rule.id);
    togglingIds.value = next;
  }
}

/**
 * 新增或编辑成功回调：刷新列表并给出提示
 */
function handleRuleSaved(savedRule: HealthWarningRule, isEdit: boolean): void {
  if (!isEdit) {
    queryForm.pageNum = 1;
  }
  message.success(isEdit ? `预警规则「${savedRule.titleTemplate}」已更新` : `已新增预警规则「${savedRule.titleTemplate}」`);
  void fetchRules();
}
</script>

<template>
  <div class="medical-page">
    <a-card :bordered="false" class="medical-filter-card">
      <a-form layout="inline" class="medical-filter-form" :model="queryForm">
        <a-form-item label="关键词">
          <a-input
            v-model:value="queryForm.keyword"
            placeholder="规则名称 / 提示文案"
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
        :loading="loading"
        :columns="columns"
        :data-source="rulesList"
        :pagination="pagination"
        :scroll="{ x: 1120 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'titleTemplate'">
            <div class="medical-cell-title">{{ record.titleTemplate }}</div>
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
            <WarningConditionDisplay :metric-type="record.metricType" :condition-expr="record.conditionExpr" />
          </template>

          <template v-else-if="column.key === 'status'">
            <a-switch
              :checked="record.status === 'ENABLED'"
              :loading="isToggling(record.id)"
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

    <WarningRuleDrawer v-model:open="drawerOpen" :editing-rule="editingRule" @saved="handleRuleSaved" />
  </div>
</template>
