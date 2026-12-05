<script setup lang="ts">
/**
 * RAG 医学知识库管理页：文档分页筛选、上传审校与后台异步向量索引联动管理
 */
import { computed, onMounted, onUnmounted, reactive, ref, shallowRef } from 'vue';
import { message, type TableColumnsType, type TablePaginationConfig } from 'ant-design-vue';
import {
  ExclamationCircleOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
  SyncOutlined,
} from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import {
  KNOWLEDGE_CATEGORY_OPTIONS,
  KNOWLEDGE_INDEX_STATUS_META,
  KNOWLEDGE_INDEX_STATUS_OPTIONS,
  KNOWLEDGE_REVIEW_STATUS_META,
  KNOWLEDGE_REVIEW_STATUS_OPTIONS,
  type KnowledgeCategory,
  type KnowledgeIndexStatus,
  type KnowledgeReviewStatus,
} from '/@/constants/business/knowledge-const';
import { knowledgeApi, type RagKnowledgeDoc } from '/@/api/business/knowledge-api';
import { dashboardApi } from '/@/api/system/dashboard-api';
import KnowledgeDetailDrawer from './components/knowledge-detail-drawer.vue';
import KnowledgeFormModal from './components/knowledge-form-modal.vue';

/** 轮询间隔（毫秒） */
const POLL_INTERVAL_MS = 3000;

/** 列表加载状态 */
const loading = shallowRef(false);
/** 当前页文档数据 */
const docs = ref<RagKnowledgeDoc[]>([]);
/** 总条数（受当前筛选条件影响） */
const total = shallowRef(0);
/** 全库知识文档统计（来自工作台概览接口） */
const globalStats = ref<{ indexed: number; total: number } | null>(null);
/** 正在请求触发入库的文档 ID 集合 */
const reindexingIds = ref<Set<number>>(new Set());
/** 正在删除的文档 ID 集合 */
const deletingIds = ref<Set<number>>(new Set());
/** 正在追踪后台切分结果的文档 ID 集合 */
const trackingIndexingIds = new Set<number>();
/** 按需静默轮询定时器句柄 */
let pollTimer: number | null = null;
/** 避免轮询请求重叠执行 */
let pollingInFlight = false;

/** 筛选与分页查询条件 */
const queryForm = reactive<{
  keyword: string;
  category?: KnowledgeCategory;
  indexStatus?: KnowledgeIndexStatus;
  reviewStatus?: KnowledgeReviewStatus;
  pageNum: number;
  pageSize: number;
}>({
  keyword: '',
  category: undefined,
  indexStatus: undefined,
  reviewStatus: undefined,
  pageNum: 1,
  pageSize: 10,
});

/** 弹窗与抽屉状态 */
const formModalOpen = shallowRef(false);
const editingDoc = ref<RagKnowledgeDoc | null>(null);
const detailDrawerOpen = shallowRef(false);
const viewingDoc = ref<RagKnowledgeDoc | null>(null);

/** 表格列定义 */
const columns: TableColumnsType<RagKnowledgeDoc> = [
  { title: '文档标题', dataIndex: 'title', key: 'title', width: 280, ellipsis: true },
  { title: '分类与版本', dataIndex: 'category', key: 'category', width: 150 },
  { title: '权威出处', dataIndex: 'source', key: 'source', width: 200, ellipsis: true },
  { title: '切片数', dataIndex: 'chunkCount', key: 'chunkCount', width: 90, align: 'right' },
  { title: '向量索引状态', dataIndex: 'indexStatus', key: 'indexStatus', width: 140 },
  { title: '审校状态', dataIndex: 'reviewStatus', key: 'reviewStatus', width: 120 },
  { title: '更新时间', dataIndex: 'updatedAt', key: 'updatedAt', width: 170 },
  { title: '操作', key: 'action', width: 220, fixed: 'right' },
];

/** AntDV 受控分页配置 */
const pagination = computed<TablePaginationConfig>(() => ({
  current: queryForm.pageNum,
  pageSize: queryForm.pageSize,
  total: total.value,
  showSizeChanger: true,
  pageSizeOptions: ['10', '20', '50'],
  showTotal: (t: number) => `共 ${t} 篇`,
}));

/** 顶部入库汇总标签文本 */
const summaryBadgeText = computed(() => {
  if (globalStats.value) {
    return `已入库 ${globalStats.value.indexed} / ${globalStats.value.total} 篇`;
  }
  return `当前筛选 ${total.value} 篇`;
});

/** 当前查看文档是否正在提交入库请求 */
const viewingDocReindexing = computed(() =>
  viewingDoc.value ? isDocReindexing(viewingDoc.value.id) : false
);

/**
 * 停止后台状态轮询定时器
 */
function stopPolling(): void {
  if (pollTimer !== null) {
    window.clearInterval(pollTimer);
    pollTimer = null;
  }
}

/**
 * 对比正在追踪的文档状态变更并决定是否继续静默轮询
 */
function syncPollingByLatestDocs(): void {
  let hasAnyIndexing = false;

  for (const item of docs.value) {
    if (item.indexStatus === 'INDEXING') {
      trackingIndexingIds.add(item.id);
      hasAnyIndexing = true;
      continue;
    }
    if (trackingIndexingIds.has(item.id)) {
      trackingIndexingIds.delete(item.id);
      if (item.indexStatus === 'INDEXED') {
        message.success(`「${item.title}」后台切分并向量入库完成（共 ${item.chunkCount} 段）`);
      } else if (item.indexStatus === 'FAILED') {
        message.warning(
          item.errorMsg
            ? `「${item.title}」后台入库失败：${item.errorMsg}`
            : `「${item.title}」后台入库失败，请检查 AI 服务后重试`
        );
      }
    }
  }

  if (viewingDoc.value?.indexStatus === 'INDEXING') {
    trackingIndexingIds.add(viewingDoc.value.id);
    hasAnyIndexing = true;
  }

  if (hasAnyIndexing) {
    if (pollTimer === null) {
      pollTimer = window.setInterval(() => {
        void pollIndexingProgress();
      }, POLL_INTERVAL_MS);
    }
  } else {
    stopPolling();
  }
}

/**
 * 静默拉取最新分页与详情状态（不闪烁表格 loading）
 */
async function pollIndexingProgress(): Promise<void> {
  if (pollingInFlight) {
    return;
  }
  pollingInFlight = true;
  try {
    const pageData = await knowledgeApi.pageDocs({
      keyword: queryForm.keyword,
      category: queryForm.category,
      indexStatus: queryForm.indexStatus,
      reviewStatus: queryForm.reviewStatus,
      pageNum: queryForm.pageNum,
      pageSize: queryForm.pageSize,
    });
    docs.value = pageData.list;
    total.value = pageData.total;

    if (detailDrawerOpen.value && viewingDoc.value) {
      const matched = pageData.list.find((item) => item.id === viewingDoc.value?.id);
      if (matched) {
        viewingDoc.value = matched;
      } else {
        try {
          viewingDoc.value = await knowledgeApi.getDocDetail(viewingDoc.value.id);
        } catch {
          // 忽略详情抽屉静默刷新异常
        }
      }
    }

    syncPollingByLatestDocs();
    void refreshGlobalStats();
  } catch {
    // 轮询遇到网络抖动时等待下一轮或用户手动刷新
  } finally {
    pollingInFlight = false;
  }
}

/**
 * 加载知识库分页列表
 */
async function fetchDocs(): Promise<void> {
  loading.value = true;
  try {
    const pageData = await knowledgeApi.pageDocs({
      keyword: queryForm.keyword,
      category: queryForm.category,
      indexStatus: queryForm.indexStatus,
      reviewStatus: queryForm.reviewStatus,
      pageNum: queryForm.pageNum,
      pageSize: queryForm.pageSize,
    });
    docs.value = pageData.list;
    total.value = pageData.total;
    queryForm.pageNum = pageData.pageNum;
    queryForm.pageSize = pageData.pageSize;
    syncPollingByLatestDocs();
  } finally {
    loading.value = false;
  }
}

/**
 * 静默刷新全库入库数量概览（失败时不阻塞列表主流程）
 */
async function refreshGlobalStats(): Promise<void> {
  try {
    const overview = await dashboardApi.getOverview();
    globalStats.value = {
      indexed: overview.indexedKnowledgeCount,
      total: overview.totalKnowledgeCount,
    };
  } catch {
    // 概览刷新失败不影响列表主体使用
  }
}

/**
 * 同步刷新列表与统计
 */
async function reloadAll(): Promise<void> {
  await Promise.all([fetchDocs(), refreshGlobalStats()]);
}

onMounted(() => {
  void reloadAll();
});

onUnmounted(() => {
  stopPolling();
  trackingIndexingIds.clear();
});

/**
 * 执行查询筛选
 */
function handleSearch(): void {
  queryForm.pageNum = 1;
  void fetchDocs();
}

/**
 * 重置筛选条件
 */
function handleReset(): void {
  queryForm.keyword = '';
  queryForm.category = undefined;
  queryForm.indexStatus = undefined;
  queryForm.reviewStatus = undefined;
  queryForm.pageNum = 1;
  void fetchDocs();
}

/**
 * 处理分页与页大小切换
 *
 * @param pag 分页变更对象
 */
function handleTableChange(pag: TablePaginationConfig): void {
  queryForm.pageNum = pag.current ?? 1;
  queryForm.pageSize = pag.pageSize ?? 10;
  void fetchDocs();
}

/**
 * 手动刷新列表
 */
async function handleRefresh(): Promise<void> {
  await reloadAll();
  message.success('已刷新知识库列表');
}

/**
 * 打开上传新文档弹窗
 */
function openCreateModal(): void {
  editingDoc.value = null;
  formModalOpen.value = true;
}

/**
 * 打开编辑弹窗
 *
 * @param doc 目标文档
 */
function openEditModal(doc: RagKnowledgeDoc): void {
  detailDrawerOpen.value = false;
  editingDoc.value = doc;
  formModalOpen.value = true;
}

/**
 * 打开详情抽屉并拉取服务端最新详情
 *
 * @param doc 目标文档
 */
async function openDetailDrawer(doc: RagKnowledgeDoc): Promise<void> {
  viewingDoc.value = doc;
  detailDrawerOpen.value = true;
  try {
    const latest = await knowledgeApi.getDocDetail(doc.id);
    if (viewingDoc.value?.id === doc.id) {
      viewingDoc.value = latest;
      syncPollingByLatestDocs();
    }
  } catch {
    // 若拉取最新详情失败仍保留当前行快照展示
  }
}

/**
 * 上传或编辑成功回调
 *
 * @param savedDoc 服务端返回的最新文档视图
 * @param isEditMode 是否为编辑操作
 */
function handleFormSuccess(savedDoc: RagKnowledgeDoc, isEditMode: boolean): void {
  if (isEditMode) {
    message.success('文档信息已更新');
  } else if (savedDoc.indexStatus === 'INDEXING') {
    trackingIndexingIds.add(savedDoc.id);
    message.success('文档已上传，正在后台切分并向量入库，完成后将自动刷新');
  } else if (savedDoc.indexStatus === 'INDEXED') {
    message.success(`文档已上传并完成向量入库（共 ${savedDoc.chunkCount} 个切片）`);
  } else if (savedDoc.indexStatus === 'FAILED') {
    message.warning(
      savedDoc.errorMsg
        ? `文档已上传登记，但向量入库失败：${savedDoc.errorMsg}`
        : '文档已上传登记，但向量入库失败，可稍后点击“入库”重试'
    );
  } else {
    message.success('文档已上传并登记为待入库');
  }

  if (!isEditMode) {
    queryForm.pageNum = 1;
  }
  if (viewingDoc.value?.id === savedDoc.id) {
    viewingDoc.value = savedDoc;
  }
  void reloadAll();
}

function getIndexMeta(status: KnowledgeIndexStatus) {
  return KNOWLEDGE_INDEX_STATUS_META[status];
}

function getReviewMeta(status: KnowledgeReviewStatus) {
  return KNOWLEDGE_REVIEW_STATUS_META[status];
}

/**
 * 判断原始文件名（去掉扩展名）是否与文档标题不同，避免列表显示两行重复文本
 *
 * @param doc 知识库文档记录
 * @returns true 表示存在不同于标题的文件名需要附带显示
 */
function hasDistinctFileName(doc: RagKnowledgeDoc): boolean {
  const rawName = (doc.fileName ?? '').trim();
  if (!rawName) {
    return false;
  }
  const baseFileName = rawName.replace(/\.[^.]+$/, '').trim().toLowerCase();
  const normalizedTitle = (doc.title ?? '').trim().toLowerCase();
  return baseFileName !== normalizedTitle;
}

function isDocReindexing(id: number): boolean {
  return reindexingIds.value.has(id);
}

function isDocDeleting(id: number): boolean {
  return deletingIds.value.has(id);
}

/**
 * 触发入库或重建向量索引（立即提交后台处理并启动轮询追踪）
 *
 * @param doc 目标文档
 */
async function handleReindex(doc: RagKnowledgeDoc): Promise<void> {
  if (isDocReindexing(doc.id)) {
    return;
  }
  const nextSet = new Set(reindexingIds.value);
  nextSet.add(doc.id);
  reindexingIds.value = nextSet;

  try {
    const updated = await knowledgeApi.reindexDoc(doc.id);
    if (viewingDoc.value?.id === updated.id) {
      viewingDoc.value = updated;
    }
    if (updated.indexStatus === 'INDEXING') {
      trackingIndexingIds.add(updated.id);
      message.success(`已提交「${updated.title}」后台切分入库，完成后将自动更新`);
    } else if (updated.indexStatus === 'INDEXED') {
      message.success(`已完成「${updated.title}」向量索引同步（共 ${updated.chunkCount} 段）`);
    } else {
      message.warning(
        updated.errorMsg
          ? `「${updated.title}」入库失败：${updated.errorMsg}`
          : `「${updated.title}」入库失败，请检查 AI 服务后重试`
      );
    }
    await reloadAll();
  } catch {
    // 错误提示已由请求层处理
  } finally {
    const cleanedSet = new Set(reindexingIds.value);
    cleanedSet.delete(doc.id);
    reindexingIds.value = cleanedSet;
  }
}

/**
 * 删除知识库文档并清理对应向量索引
 *
 * @param id 文档 ID
 */
async function handleDeleteDoc(id: number): Promise<void> {
  if (isDocDeleting(id)) {
    return;
  }
  const nextSet = new Set(deletingIds.value);
  nextSet.add(id);
  deletingIds.value = nextSet;

  try {
    await knowledgeApi.deleteDoc(id);
    trackingIndexingIds.delete(id);
    if (viewingDoc.value?.id === id) {
      detailDrawerOpen.value = false;
      viewingDoc.value = null;
    }
    // 当前页仅剩一条记录且不在第一页时回退一页，避免删除后出现空页
    if (docs.value.length === 1 && queryForm.pageNum > 1) {
      queryForm.pageNum -= 1;
    }
    message.success('已删除该知识文档并同步清理向量索引');
    await reloadAll();
  } catch {
    // 错误提示已由请求层处理
  } finally {
    const cleanedSet = new Set(deletingIds.value);
    cleanedSet.delete(id);
    deletingIds.value = cleanedSet;
  }
}
</script>

<template>
  <div class="medical-page">
    <!-- 顶部查询筛选卡 -->
    <a-card :bordered="false" class="medical-filter-card">
      <a-form layout="inline" class="medical-filter-form" :model="queryForm">
        <a-form-item label="关键词">
          <a-input
            v-model:value="queryForm.keyword"
            placeholder="标题 / 文件名 / 出处"
            allow-clear
            style="width: 210px"
            @press-enter="handleSearch"
          />
        </a-form-item>
        <a-form-item label="医学分类">
          <a-select
            v-model:value="queryForm.category"
            :options="KNOWLEDGE_CATEGORY_OPTIONS"
            placeholder="全部分类"
            allow-clear
            style="width: 130px"
          />
        </a-form-item>
        <a-form-item label="索引状态">
          <a-select
            v-model:value="queryForm.indexStatus"
            :options="KNOWLEDGE_INDEX_STATUS_OPTIONS"
            placeholder="全部状态"
            allow-clear
            style="width: 130px"
          />
        </a-form-item>
        <a-form-item label="审校状态">
          <a-select
            v-model:value="queryForm.reviewStatus"
            :options="KNOWLEDGE_REVIEW_STATUS_OPTIONS"
            placeholder="全部审校"
            allow-clear
            style="width: 140px"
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

    <!-- 表格主卡 -->
    <a-card :bordered="false" class="medical-table-card">
      <div class="smart-table-btn-block">
        <div class="smart-table-operate-block">
          <a-button type="primary" @click="openCreateModal">
            <template #icon><PlusOutlined /></template>
            上传医学文档
          </a-button>
          <a-tag color="blue">{{ summaryBadgeText }}</a-tag>
        </div>
        <div class="smart-table-setting-block">
          <TableOperator :refresh="handleRefresh" />
        </div>
      </div>

      <a-table
        row-key="id"
        :columns="columns"
        :data-source="docs"
        :loading="loading"
        :pagination="pagination"
        :scroll="{ x: 1180 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'title'">
            <div class="doc-title-row">
              <a-tag class="ext-badge">{{ record.fileExt.toUpperCase() }}</a-tag>
              <a-tooltip :title="record.fileName">
                <a class="doc-title-link" @click="openDetailDrawer(record)">{{ record.title }}</a>
              </a-tooltip>
            </div>
            <div v-if="hasDistinctFileName(record)" class="medical-cell-sub doc-file-sub">
              {{ record.fileName }}
            </div>
          </template>

          <template v-else-if="column.key === 'category'">
            <a-space :size="6">
              <a-tag color="blue">{{ record.category }}</a-tag>
              <span class="version-text">{{ record.version }}</span>
            </a-space>
          </template>

          <template v-else-if="column.key === 'source'">
            <span>{{ record.source || '-' }}</span>
          </template>

          <template v-else-if="column.key === 'chunkCount'">
            <span class="tabular-nums">{{ record.chunkCount > 0 ? record.chunkCount : '-' }}</span>
          </template>

          <template v-else-if="column.key === 'indexStatus'">
            <a-space :size="6">
              <a-tag :color="getIndexMeta(record.indexStatus).color">
                <template v-if="record.indexStatus === 'INDEXING'" #icon>
                  <SyncOutlined spin />
                </template>
                {{ getIndexMeta(record.indexStatus).label }}
              </a-tag>
              <a-tooltip v-if="record.indexStatus === 'FAILED' && record.errorMsg" :title="record.errorMsg">
                <ExclamationCircleOutlined class="failed-tip-icon" @click="openDetailDrawer(record)" />
              </a-tooltip>
            </a-space>
          </template>

          <template v-else-if="column.key === 'reviewStatus'">
            <a-tag :color="getReviewMeta(record.reviewStatus).color">
              {{ getReviewMeta(record.reviewStatus).label }}
            </a-tag>
          </template>

          <template v-else-if="column.key === 'updatedAt'">
            <span class="tabular-nums">{{ record.updatedAt }}</span>
          </template>

          <template v-else-if="column.key === 'action'">
            <div class="smart-table-operate">
              <a-button
                type="link"
                size="small"
                :loading="isDocReindexing(record.id)"
                :disabled="record.indexStatus === 'INDEXING' || record.reviewStatus === 'ARCHIVED'"
                @click="handleReindex(record)"
              >
                {{
                  record.indexStatus === 'INDEXING'
                    ? '入库中'
                    : record.indexStatus === 'INDEXED'
                      ? '重建索引'
                      : '入库'
                }}
              </a-button>
              <a-divider type="vertical" />
              <a-button type="link" size="small" @click="openEditModal(record)">编辑</a-button>
              <a-divider type="vertical" />
              <a-popconfirm
                title="确认删除该知识文档并清理对应向量索引吗？"
                ok-text="确认删除"
                cancel-text="取消"
                @confirm="handleDeleteDoc(record.id)"
              >
                <a-button
                  type="link"
                  size="small"
                  danger
                  :loading="isDocDeleting(record.id)"
                >
                  删除
                </a-button>
              </a-popconfirm>
            </div>
          </template>
        </template>
      </a-table>
    </a-card>

    <KnowledgeFormModal
      v-model:open="formModalOpen"
      :editing-doc="editingDoc"
      @success="handleFormSuccess"
    />

    <KnowledgeDetailDrawer
      v-model:open="detailDrawerOpen"
      :doc="viewingDoc"
      :reindexing="viewingDocReindexing"
      @reindex="handleReindex"
      @edit="openEditModal"
    />
  </div>
</template>

<style scoped lang="less">
.doc-title-row {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.doc-title-link {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
  color: #1d2129;

  &:hover {
    color: #165dff;
  }
}

.doc-file-sub {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ext-badge {
  flex-shrink: 0;
  margin-inline-end: 0;
  font-size: 11px;
  line-height: 16px;
  padding: 0 5px;
}

.version-text {
  font-size: 12px;
  color: #86909c;
}

.failed-tip-icon {
  color: #dc2626;
  cursor: pointer;
}
</style>
