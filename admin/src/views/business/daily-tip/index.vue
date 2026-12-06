<script setup lang="ts">
/**
 * 每日小常识与推荐提问管理页：采用顶部分类 Tabs 动态切换并真实联调后台分页接口
 */
import { computed, onMounted, reactive, ref, shallowRef } from 'vue';
import { message, type TableColumnsType, type TablePaginationConfig } from 'ant-design-vue';
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import type { DailyTipType } from '/@/constants/business/medical-const';
import { ENABLE_STATUS_OPTIONS, type EnableStatus } from '/@/constants/business/warning-rule-const';
import { dailyTipApi, type DailyHealthTip } from '/@/api/business/daily-tip-api';
import DailyTipModal from './components/daily-tip-modal.vue';

/** 列表加载状态 */
const loading = shallowRef(false);
/** 当前页内容数据 */
const tipsList = ref<DailyHealthTip[]>([]);
/** 总条数 */
const total = shallowRef(0);
/** 当前激活 Tab（每日小常识 / 推荐提问） */
const activeTipType = shallowRef<DailyTipType>('DAILY_TIP');
/** 正在切换启停状态的条目 ID 集合 */
const togglingIds = ref<Set<number>>(new Set());
/** 正在删除的条目 ID 集合 */
const deletingIds = ref<Set<number>>(new Set());

/** 筛选与分页查询条件 */
const queryForm = reactive<{
  keyword: string;
  status?: EnableStatus;
  pageNum: number;
  pageSize: number;
}>({
  keyword: '',
  status: undefined,
  pageNum: 1,
  pageSize: 10,
});

const modalOpen = shallowRef(false);
const editingItem = ref<DailyHealthTip | null>(null);

/** 按当前 Tab 动态切换的表格列 */
const activeColumns = computed<TableColumnsType<DailyHealthTip>>(() => {
  if (activeTipType.value === 'DAILY_TIP') {
    return [
      { title: '小常识标题', dataIndex: 'title', key: 'title', width: 260, ellipsis: true },
      { title: '科普正文摘要', dataIndex: 'content', key: 'content', width: 300, ellipsis: true },
      { title: '内容出处', dataIndex: 'source', key: 'source', width: 170, ellipsis: true },
      { title: '展示日期', dataIndex: 'publishDate', key: 'publishDate', width: 120, align: 'center' },
      { title: '排序', dataIndex: 'sortOrder', key: 'sortOrder', width: 80, align: 'right' },
      { title: '状态', dataIndex: 'status', key: 'status', width: 100, align: 'center' },
      { title: '操作', key: 'action', width: 150, fixed: 'right' },
    ];
  }
  return [
    { title: '推荐提问文案', dataIndex: 'title', key: 'title', width: 280, ellipsis: true },
    { title: '提问引导说明', dataIndex: 'content', key: 'content', width: 340, ellipsis: true },
    { title: '排序', dataIndex: 'sortOrder', key: 'sortOrder', width: 80, align: 'right' },
    { title: '状态', dataIndex: 'status', key: 'status', width: 100, align: 'center' },
    { title: '更新时间', dataIndex: 'updatedAt', key: 'updatedAt', width: 165 },
    { title: '操作', key: 'action', width: 150, fixed: 'right' },
  ];
});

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
 * 加载运营内容分页列表
 */
async function fetchTips(): Promise<void> {
  loading.value = true;
  try {
    const pageData = await dailyTipApi.pageTips({
      keyword: queryForm.keyword,
      tipType: activeTipType.value,
      status: queryForm.status,
      pageNum: queryForm.pageNum,
      pageSize: queryForm.pageSize,
    });
    tipsList.value = pageData.list;
    total.value = pageData.total;
    queryForm.pageNum = pageData.pageNum;
  } catch {
    // 错误提示已由 axios 统一处理
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  void fetchTips();
});

function handleTabChange(): void {
  queryForm.pageNum = 1;
  void fetchTips();
}

function handleSearch(): void {
  queryForm.pageNum = 1;
  void fetchTips();
}

function handleReset(): void {
  queryForm.keyword = '';
  queryForm.status = undefined;
  queryForm.pageNum = 1;
  void fetchTips();
}

async function handleRefresh(): Promise<void> {
  await fetchTips();
  message.success('已刷新内容列表');
}

function handleTableChange(pag: TablePaginationConfig): void {
  queryForm.pageNum = pag.current ?? 1;
  queryForm.pageSize = pag.pageSize ?? 10;
  void fetchTips();
}

function openCreateModal(): void {
  editingItem.value = null;
  modalOpen.value = true;
}

function openEditModal(item: DailyHealthTip): void {
  editingItem.value = item;
  modalOpen.value = true;
}

function isToggling(id: number): boolean {
  return togglingIds.value.has(id);
}

function isDeleting(id: number): boolean {
  return deletingIds.value.has(id);
}

/**
 * 行内切换启停状态
 */
async function handleToggleStatus(item: DailyHealthTip, checked: unknown): Promise<void> {
  if (togglingIds.value.has(item.id)) {
    return;
  }
  const targetStatus: EnableStatus = checked ? 'ENABLED' : 'DISABLED';
  togglingIds.value = new Set(togglingIds.value).add(item.id);
  try {
    const updated = await dailyTipApi.updateStatus(item.id, targetStatus);
    const index = tipsList.value.findIndex((row) => row.id === item.id);
    if (index !== -1) {
      tipsList.value[index] = updated;
    }
    message.success(`已${updated.status === 'ENABLED' ? '启用' : '停用'}该条目`);
  } catch {
    // 失败保持原状态，由 axios 统一提示
  } finally {
    const next = new Set(togglingIds.value);
    next.delete(item.id);
    togglingIds.value = next;
  }
}

/**
 * 删除指定内容条目
 */
async function handleDeleteItem(id: number): Promise<void> {
  if (deletingIds.value.has(id)) {
    return;
  }
  deletingIds.value = new Set(deletingIds.value).add(id);
  try {
    await dailyTipApi.deleteTip(id);
    message.success('已删除该内容条目');
    if (tipsList.value.length === 1 && queryForm.pageNum > 1) {
      queryForm.pageNum -= 1;
    }
    await fetchTips();
  } catch {
    // 错误由 axios 统一弹出
  } finally {
    const next = new Set(deletingIds.value);
    next.delete(id);
    deletingIds.value = next;
  }
}

/**
 * 新增或编辑弹窗保存成功后刷新列表
 */
function handleItemSaved(savedItem: DailyHealthTip, isEdit: boolean): void {
  if (savedItem.tipType !== activeTipType.value) {
    activeTipType.value = savedItem.tipType;
    queryForm.pageNum = 1;
  } else if (!isEdit) {
    queryForm.pageNum = 1;
  }
  message.success(isEdit ? '内容已更新' : '已新增运营内容');
  void fetchTips();
}
</script>

<template>
  <div class="medical-page">
    <a-card :bordered="false" class="medical-filter-card">
      <a-form layout="inline" class="medical-filter-form" :model="queryForm">
        <a-form-item label="关键词">
          <a-input
            v-model:value="queryForm.keyword"
            placeholder="标题 / 正文 / 出处"
            allow-clear
            style="width: 240px"
            @press-enter="handleSearch"
          />
        </a-form-item>
        <a-form-item label="状态">
          <a-select
            v-model:value="queryForm.status"
            :options="ENABLE_STATUS_OPTIONS"
            placeholder="全部状态"
            allow-clear
            style="width: 130px"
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
      <a-tabs v-model:activeKey="activeTipType" class="daily-tip-tabs" @change="handleTabChange">
        <a-tab-pane key="DAILY_TIP" tab="每日健康小常识" />
        <a-tab-pane key="QUICK_PROMPT" tab="问一问推荐提问" />
        <template #rightExtra>
          <a-space>
            <a-button type="primary" @click="openCreateModal">
              <template #icon><PlusOutlined /></template>
              {{ activeTipType === 'DAILY_TIP' ? '新增小常识' : '新增推荐提问' }}
            </a-button>
            <TableOperator :refresh="handleRefresh" />
          </a-space>
        </template>
      </a-tabs>

      <a-table
        row-key="id"
        :loading="loading"
        :columns="activeColumns"
        :data-source="tipsList"
        :pagination="pagination"
        :scroll="{ x: 1000 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'title'">
            <span class="medical-cell-title">{{ record.title }}</span>
          </template>

          <template v-else-if="column.key === 'publishDate'">
            <span class="tabular-nums">{{ record.publishDate || '-' }}</span>
          </template>

          <template v-else-if="column.key === 'sortOrder'">
            <span class="tabular-nums">{{ record.sortOrder }}</span>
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
              <a-button type="link" size="small" @click="openEditModal(record)">编辑</a-button>
              <a-divider type="vertical" />
              <a-popconfirm
                title="确认删除该内容条目吗？"
                ok-text="确认"
                cancel-text="取消"
                @confirm="handleDeleteItem(record.id)"
              >
                <a-button type="link" size="small" danger :loading="isDeleting(record.id)">删除</a-button>
              </a-popconfirm>
            </div>
          </template>
        </template>
      </a-table>
    </a-card>

    <DailyTipModal
      v-model:open="modalOpen"
      :default-tip-type="activeTipType"
      :editing-item="editingItem"
      @saved="handleItemSaved"
    />
  </div>
</template>

<style scoped lang="less">
.daily-tip-tabs {
  margin-bottom: 12px;
}
</style>
