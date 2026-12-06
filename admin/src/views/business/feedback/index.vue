<script setup lang="ts">
/**
 * 用户意见反馈管理页：真实联调后端分页查询、状态分段筛选与处理回复抽屉
 */
import { computed, onMounted, reactive, ref, shallowRef } from 'vue';
import { message, type TableColumnsType, type TablePaginationConfig } from 'ant-design-vue';
import { PaperClipOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import { FEEDBACK_STATUS_META, type FeedbackStatus } from '/@/constants/business/medical-const';
import { feedbackApi, type AdminFeedback } from '/@/api/business/feedback-api';
import FeedbackHandleDrawer from './components/feedback-handle-drawer.vue';

/** 列表加载状态 */
const loading = shallowRef(false);
/** 当前页反馈列表 */
const feedbackList = ref<AdminFeedback[]>([]);
/** 总条数 */
const total = shallowRef(0);
/** 状态分段筛选 */
const statusFilter = shallowRef<'ALL' | FeedbackStatus>('ALL');
/** 关键词 */
const keyword = shallowRef('');

/** 分页参数 */
const queryForm = reactive({
  pageNum: 1,
  pageSize: 10,
});

const drawerOpen = shallowRef(false);
const currentFeedback = ref<AdminFeedback | null>(null);

/** 顶部状态分段选项 */
const segmentedOptions = [
  { value: 'ALL', label: '全部工单' },
  { value: 'PENDING', label: '待处理' },
  { value: 'PROCESSING', label: '处理中' },
  { value: 'RESOLVED', label: '已处理' },
];

const columns: TableColumnsType<AdminFeedback> = [
  { title: '提交用户', dataIndex: 'userPhoneMasked', key: 'user', width: 150 },
  { title: '反馈内容与附图', dataIndex: 'content', key: 'content', width: 340 },
  { title: '处理状态', dataIndex: 'status', key: 'status', width: 110, align: 'center' },
  { title: '管理员回复', dataIndex: 'adminReply', key: 'adminReply', width: 240, ellipsis: true },
  { title: '提交时间', dataIndex: 'createdAt', key: 'createdAt', width: 165 },
  { title: '操作', key: 'action', width: 120, fixed: 'right' },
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
 * 从后端分页加载用户意见反馈列表
 */
async function fetchFeedbacks(): Promise<void> {
  loading.value = true;
  try {
    const pageData = await feedbackApi.pageFeedbacks({
      keyword: keyword.value,
      status: statusFilter.value === 'ALL' ? undefined : statusFilter.value,
      pageNum: queryForm.pageNum,
      pageSize: queryForm.pageSize,
    });
    feedbackList.value = pageData.list;
    total.value = pageData.total;
    queryForm.pageNum = pageData.pageNum;
  } catch {
    // 错误提示已由 axios 统一处理
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  void fetchFeedbacks();
});

function handleStatusChange(): void {
  queryForm.pageNum = 1;
  void fetchFeedbacks();
}

function handleSearch(): void {
  queryForm.pageNum = 1;
  void fetchFeedbacks();
}

function handleReset(): void {
  statusFilter.value = 'ALL';
  keyword.value = '';
  queryForm.pageNum = 1;
  void fetchFeedbacks();
}

async function handleRefresh(): Promise<void> {
  await fetchFeedbacks();
  message.success('已刷新反馈工单列表');
}

function handleTableChange(pag: TablePaginationConfig): void {
  queryForm.pageNum = pag.current ?? 1;
  queryForm.pageSize = pag.pageSize ?? 10;
  void fetchFeedbacks();
}

function getFeedbackStatusMeta(status: FeedbackStatus) {
  return FEEDBACK_STATUS_META[status];
}

function openHandleDrawer(feedback: AdminFeedback): void {
  currentFeedback.value = feedback;
  drawerOpen.value = true;
}

/**
 * 反馈处理完成后更新反馈状态并刷新列表
 */
async function handleFeedbackSaved(_updated: AdminFeedback): Promise<void> {
  message.success('已更新反馈处理状态与回复');
  await fetchFeedbacks();
}
</script>

<template>
  <div class="medical-page">
    <a-card :bordered="false" class="medical-filter-card">
      <div class="feedback-filter-bar">
        <a-segmented v-model:value="statusFilter" :options="segmentedOptions" @change="handleStatusChange" />
        <a-space>
          <a-input
            v-model:value="keyword"
            placeholder="反馈内容 / 联系方式"
            allow-clear
            style="width: 220px"
            @press-enter="handleSearch"
          />
          <a-button type="primary" @click="handleSearch">
            <template #icon><SearchOutlined /></template>
            查询
          </a-button>
          <a-button @click="handleReset">
            <template #icon><ReloadOutlined /></template>
            重置
          </a-button>
        </a-space>
      </div>
    </a-card>

    <a-card :bordered="false" class="medical-table-card">
      <div class="smart-table-btn-block">
        <div class="smart-table-operate-block">
          <span class="table-section-title">用户意见反馈工单</span>
        </div>
        <div class="smart-table-setting-block">
          <TableOperator :refresh="handleRefresh" />
        </div>
      </div>

      <a-table
        row-key="id"
        :loading="loading"
        :columns="columns"
        :data-source="feedbackList"
        :pagination="pagination"
        :scroll="{ x: 1080 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'user'">
            <div class="medical-cell-title tabular-nums">{{ record.userPhoneMasked || '-' }}</div>
            <div v-if="record.contact" class="medical-cell-sub">联系：{{ record.contact }}</div>
          </template>

          <template v-else-if="column.key === 'content'">
            <div class="feedback-summary-text">{{ record.content }}</div>
            <div v-if="record.imageFileIds.length > 0" class="medical-cell-sub">
              <a-tag color="blue" class="attachment-tag">
                <PaperClipOutlined />
                {{ record.imageFileIds.length }} 张附图
              </a-tag>
            </div>
          </template>

          <template v-else-if="column.key === 'status'">
            <a-tag :color="getFeedbackStatusMeta(record.status).color">
              {{ getFeedbackStatusMeta(record.status).label }}
            </a-tag>
          </template>

          <template v-else-if="column.key === 'adminReply'">
            <span>{{ record.adminReply || '-' }}</span>
          </template>

          <template v-else-if="column.key === 'createdAt'">
            <span class="tabular-nums">{{ record.createdAt }}</span>
          </template>

          <template v-else-if="column.key === 'action'">
            <div class="smart-table-operate">
              <a-button type="link" size="small" @click="openHandleDrawer(record)">
                {{ record.status === 'PENDING' ? '立即处理' : '查看/跟进' }}
              </a-button>
            </div>
          </template>
        </template>
      </a-table>
    </a-card>

    <FeedbackHandleDrawer
      v-model:open="drawerOpen"
      :feedback="currentFeedback"
      @handled="handleFeedbackSaved"
    />
  </div>
</template>

<style scoped lang="less">
.feedback-filter-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
}

.table-section-title {
  font-size: 15px;
  font-weight: 600;
  color: #1d2129;
}

.feedback-summary-text {
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  overflow: hidden;
  color: #1d2129;
  line-height: 1.5;
}

.attachment-tag {
  margin-top: 4px;
  font-size: 11px;
}
</style>
