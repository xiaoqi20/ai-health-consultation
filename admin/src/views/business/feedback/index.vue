<script setup lang="ts">
/**
 * 运营与反馈处理页：按状态分段过滤用户反馈、鉴权预览附图占位并完成回复闭环
 */
import { computed, ref, shallowRef } from 'vue';
import dayjs from 'dayjs';
import { message, type TableColumnsType } from 'ant-design-vue';
import { PaperClipOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import { useStaticTable } from '/@/composables/useStaticTable';
import { FEEDBACK_STATUS_META, type FeedbackStatus } from '/@/constants/business/medical-const';
import type { AdminFeedback, HandleFeedbackForm } from '/@/api/business/feedback-api';
import FeedbackHandleDrawer from './components/feedback-handle-drawer.vue';

/**
 * 构建静态反馈截图矢量占位图（无外网依赖，支持放大预览）
 *
 * @param label 图片说明文字
 * @returns SVG Data URI
 */
function buildMockScreenshot(label: string): string {
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="320" height="320" viewBox="0 0 320 320">
    <rect width="320" height="320" rx="16" fill="#F3F6FB"/>
    <rect x="28" y="28" width="264" height="52" rx="10" fill="#165DFF" fill-opacity="0.1"/>
    <rect x="44" y="46" width="120" height="16" rx="6" fill="#165DFF" fill-opacity="0.45"/>
    <rect x="28" y="96" width="264" height="164" rx="12" fill="#FFFFFF" stroke="#E2E8F0"/>
    <rect x="48" y="120" width="224" height="16" rx="4" fill="#CBD5E1"/>
    <rect x="48" y="148" width="180" height="14" rx="4" fill="#E2E8F0"/>
    <rect x="48" y="176" width="204" height="14" rx="4" fill="#E2E8F0"/>
    <text x="160" y="294" text-anchor="middle" font-family="sans-serif" font-size="14" fill="#4E5969">${label}</text>
  </svg>`;
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
}

const INITIAL_FEEDBACKS: AdminFeedback[] = [
  {
    id: 301,
    userId: 10012,
    userPhoneMasked: '138****6219',
    content: '微信小程序端查看血压趋势图时，最近 7 天和最近 30 天切换后横坐标日期偶尔略微挤在一起，希望能增大一点字号并留出边距。',
    contact: 'wx_health_user01',
    imagePreviews: [buildMockScreenshot('血压趋势截图 1'), buildMockScreenshot('横坐标示例 2')],
    status: 'PENDING',
    adminReply: '',
    handledAt: null,
    createdAt: '2026-12-04 16:40:12',
  },
  {
    id: 302,
    userId: 10008,
    userPhoneMasked: '139****4055',
    content: '上传化验单图片到健康资料库时，如果原图体积超过 8MB 希望在相册选择后直接给出更明确的压缩提示。',
    contact: '139****4055',
    imagePreviews: [buildMockScreenshot('上传提示界面截图')],
    status: 'PROCESSING',
    adminReply: '已记录该体验建议，正在核对小程序图片上传前压缩与体积提示逻辑。',
    handledAt: '2026-12-04 14:20:00',
    createdAt: '2026-12-04 11:15:30',
  },
  {
    id: 303,
    userId: 10003,
    userPhoneMasked: '150****8821',
    content: '连续包月会员赠送的 300 积分已经顺利到账，建议在积分明细页面增加一个按月份筛选的选项，方便核对流水。',
    contact: '',
    imagePreviews: [],
    status: 'RESOLVED',
    adminReply: '感谢您的肯定与建议，积分明细月度筛选已纳入后续版本优化清单，祝您生活愉快。',
    handledAt: '2026-12-03 18:05:44',
    createdAt: '2026-12-03 09:32:10',
  },
];

const feedbackList = ref<AdminFeedback[]>(INITIAL_FEEDBACKS.map((item) => ({ ...item })));
const statusFilter = shallowRef<'ALL' | FeedbackStatus>('ALL');
const keyword = shallowRef('');

const drawerOpen = shallowRef(false);
const currentFeedback = ref<AdminFeedback | null>(null);

/** 顶部状态分段统计 */
const segmentedOptions = computed(() => {
  const pendingCount = feedbackList.value.filter((item) => item.status === 'PENDING').length;
  const processingCount = feedbackList.value.filter((item) => item.status === 'PROCESSING').length;
  return [
    { value: 'ALL', label: `全部 (${feedbackList.value.length})` },
    { value: 'PENDING', label: `待处理 (${pendingCount})` },
    { value: 'PROCESSING', label: `处理中 (${processingCount})` },
    { value: 'RESOLVED', label: '已处理' },
  ];
});

const columns: TableColumnsType<AdminFeedback> = [
  { title: '提交用户', dataIndex: 'userPhoneMasked', key: 'user', width: 150 },
  { title: '反馈内容与附图', dataIndex: 'content', key: 'content', width: 340 },
  { title: '处理状态', dataIndex: 'status', key: 'status', width: 110, align: 'center' },
  { title: '管理员回复', dataIndex: 'adminReply', key: 'adminReply', width: 240, ellipsis: true },
  { title: '提交时间', dataIndex: 'createdAt', key: 'createdAt', width: 165 },
  { title: '操作', key: 'action', width: 120, fixed: 'right' },
];

const filteredFeedbacks = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  return feedbackList.value.filter((item) => {
    const matchStatus = statusFilter.value === 'ALL' || item.status === statusFilter.value;
    const matchKw =
      !kw ||
      item.content.toLowerCase().includes(kw) ||
      item.userPhoneMasked.toLowerCase().includes(kw) ||
      item.contact.toLowerCase().includes(kw);
    return matchStatus && matchKw;
  });
});

const { pagedList, pagination, handleTableChange, resetPage } = useStaticTable(filteredFeedbacks);

function handleSearch(): void {
  resetPage();
}

function handleReset(): void {
  statusFilter.value = 'ALL';
  keyword.value = '';
  resetPage();
}

function handleRefresh(): void {
  message.success('已刷新反馈工单列表');
}

function getFeedbackStatusMeta(status: FeedbackStatus) {
  return FEEDBACK_STATUS_META[status];
}

function openHandleDrawer(feedback: AdminFeedback): void {
  currentFeedback.value = feedback;
  drawerOpen.value = true;
}

function handleSubmitFeedback(id: number, payload: HandleFeedbackForm): void {
  const target = feedbackList.value.find((item) => item.id === id);
  if (!target) {
    return;
  }
  target.status = payload.status;
  target.adminReply = payload.adminReply;
  target.handledAt = dayjs().format('YYYY-MM-DD HH:mm:ss');
  message.success('已更新反馈处理状态与回复');
}
</script>

<template>
  <div class="medical-page">
    <a-card :bordered="false" class="medical-filter-card">
      <div class="feedback-filter-bar">
        <a-segmented v-model:value="statusFilter" :options="segmentedOptions" @change="resetPage" />
        <a-space>
          <a-input
            v-model:value="keyword"
            placeholder="反馈内容 / 用户手机号"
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
        :columns="columns"
        :data-source="pagedList"
        :pagination="pagination"
        :scroll="{ x: 1080 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'user'">
            <div class="medical-cell-title tabular-nums">{{ record.userPhoneMasked }}</div>
            <div v-if="record.contact" class="medical-cell-sub">联系：{{ record.contact }}</div>
          </template>

          <template v-else-if="column.key === 'content'">
            <div class="feedback-summary-text">{{ record.content }}</div>
            <div v-if="record.imagePreviews.length > 0" class="medical-cell-sub">
              <a-tag color="blue" class="attachment-tag">
                <PaperClipOutlined />
                {{ record.imagePreviews.length }} 张附图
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
      @handle="handleSubmitFeedback"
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
