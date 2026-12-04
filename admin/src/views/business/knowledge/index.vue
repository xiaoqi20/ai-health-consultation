<script setup lang="ts">
/**
 * RAG 医学知识库管理页：文档筛选、上传审校与向量索引状态管理
 */
import { computed, reactive, ref, shallowRef } from 'vue';
import dayjs from 'dayjs';
import { message, type TableColumnsType } from 'ant-design-vue';
import {
  ExclamationCircleOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
} from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import { useStaticTable } from '/@/composables/useStaticTable';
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
import type {
  CreateKnowledgeDocForm,
  RagKnowledgeDoc,
  UpdateKnowledgeDocForm,
} from '/@/api/business/knowledge-api';
import KnowledgeDetailDrawer from './components/knowledge-detail-drawer.vue';
import KnowledgeFormModal from './components/knowledge-form-modal.vue';

/** 静态预览初始数据集 */
const INITIAL_DOCS: RagKnowledgeDoc[] = [
  {
    id: 101,
    title: '成人高血压居家监测与生活方式管理指南',
    category: '慢病',
    source: '国家基层高血压防治管理指南',
    version: 'v1.2',
    fileName: 'hypertension-home-care.md',
    fileExt: 'md',
    chunkCount: 18,
    indexStatus: 'INDEXED',
    errorMsg: '',
    reviewStatus: 'APPROVED',
    reviewerId: 1,
    effectiveAt: '2026-12-01 10:00:00',
    createdAt: '2026-12-01 09:42:00',
    updatedAt: '2026-12-02 14:20:00',
  },
  {
    id: 102,
    title: '常见解热镇痛药联用风险与合理用药科普',
    category: '用药安全',
    source: '药学服务健康参考手册',
    version: 'v1.0',
    fileName: 'fever-drug-safety.pdf',
    fileExt: 'pdf',
    chunkCount: 14,
    indexStatus: 'INDEXED',
    errorMsg: '',
    reviewStatus: 'APPROVED',
    reviewerId: 1,
    effectiveAt: '2026-12-02 11:15:00',
    createdAt: '2026-12-02 11:00:00',
    updatedAt: '2026-12-02 11:15:00',
  },
  {
    id: 103,
    title: '2 型糖尿病饮食结构与血糖自测记录规范',
    category: '慢病',
    source: '中国成人糖尿病健康管理共识',
    version: 'v2.0',
    fileName: 'diabetes-diet-monitor.md',
    fileExt: 'md',
    chunkCount: 0,
    indexStatus: 'PENDING',
    errorMsg: '',
    reviewStatus: 'DRAFT',
    reviewerId: null,
    effectiveAt: null,
    createdAt: '2026-12-03 16:30:00',
    updatedAt: '2026-12-03 16:30:00',
  },
  {
    id: 104,
    title: '突发胸闷气短与异常血氧分级就医提醒规范',
    category: '急诊提示',
    source: '院前健康风险识别科普纲要',
    version: 'v1.0',
    fileName: 'emergency-spo2-notice.txt',
    fileExt: 'txt',
    chunkCount: 0,
    indexStatus: 'FAILED',
    errorMsg: '连接向量入库网关超时（127.0.0.1:8000 未响应），请检查 AI 服务状态后重试入库',
    reviewStatus: 'APPROVED',
    reviewerId: 1,
    effectiveAt: null,
    createdAt: '2026-12-04 08:50:00',
    updatedAt: '2026-12-04 09:05:00',
  },
  {
    id: 105,
    title: '上呼吸道感染居家休养护理与就诊指征参考',
    category: '内科',
    source: '社区常见呼吸症状科普资料',
    version: 'v1.1',
    fileName: 'upper-respiratory-care.pdf',
    fileExt: 'pdf',
    chunkCount: 9,
    indexStatus: 'INDEXED',
    errorMsg: '',
    reviewStatus: 'ARCHIVED',
    reviewerId: 1,
    effectiveAt: '2026-11-20 09:00:00',
    createdAt: '2026-11-20 08:30:00',
    updatedAt: '2026-11-28 17:10:00',
  },
];

/** 列表数据源 */
const docs = ref<RagKnowledgeDoc[]>(INITIAL_DOCS.map((item) => ({ ...item })));

/** 筛选条件 */
const queryForm = reactive<{
  keyword: string;
  category?: KnowledgeCategory;
  indexStatus?: KnowledgeIndexStatus;
  reviewStatus?: KnowledgeReviewStatus;
}>({
  keyword: '',
  category: undefined,
  indexStatus: undefined,
  reviewStatus: undefined,
});

/** 弹窗与抽屉状态 */
const formModalOpen = shallowRef(false);
const editingDoc = ref<RagKnowledgeDoc | null>(null);
const detailDrawerOpen = shallowRef(false);
const viewingDoc = ref<RagKnowledgeDoc | null>(null);

/** 表格列定义 */
const columns: TableColumnsType<RagKnowledgeDoc> = [
  { title: '文档标题 / 文件', dataIndex: 'title', key: 'title', width: 280, ellipsis: true },
  { title: '分类与版本', dataIndex: 'category', key: 'category', width: 150 },
  { title: '权威出处', dataIndex: 'source', key: 'source', width: 200, ellipsis: true },
  { title: '切片数', dataIndex: 'chunkCount', key: 'chunkCount', width: 90, align: 'right' },
  { title: '向量索引状态', dataIndex: 'indexStatus', key: 'indexStatus', width: 140 },
  { title: '审校状态', dataIndex: 'reviewStatus', key: 'reviewStatus', width: 120 },
  { title: '更新时间', dataIndex: 'updatedAt', key: 'updatedAt', width: 165 },
  { title: '操作', key: 'action', width: 220, fixed: 'right' },
];

/** 按查询条件过滤后的文档列表 */
const filteredDocs = computed(() => {
  const kw = queryForm.keyword.trim().toLowerCase();
  return docs.value.filter((item) => {
    const matchKeyword =
      !kw ||
      item.title.toLowerCase().includes(kw) ||
      item.fileName.toLowerCase().includes(kw) ||
      item.source.toLowerCase().includes(kw);
    const matchCategory = !queryForm.category || item.category === queryForm.category;
    const matchIndexStatus = !queryForm.indexStatus || item.indexStatus === queryForm.indexStatus;
    const matchReviewStatus = !queryForm.reviewStatus || item.reviewStatus === queryForm.reviewStatus;
    return matchKeyword && matchCategory && matchIndexStatus && matchReviewStatus;
  });
});

/** 已入库数量统计 */
const indexedCount = computed(() => docs.value.filter((item) => item.indexStatus === 'INDEXED').length);

const { pagedList, pagination, handleTableChange, resetPage } = useStaticTable(filteredDocs);

/**
 * 执行查询筛选
 */
function handleSearch(): void {
  resetPage();
}

/**
 * 重置筛选条件
 */
function handleReset(): void {
  queryForm.keyword = '';
  queryForm.category = undefined;
  queryForm.indexStatus = undefined;
  queryForm.reviewStatus = undefined;
  resetPage();
}

/**
 * 刷新列表（静态页面演示提示）
 */
function handleRefresh(): void {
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
 * 打开详情抽屉
 *
 * @param doc 目标文档
 */
function openDetailDrawer(doc: RagKnowledgeDoc): void {
  viewingDoc.value = doc;
  detailDrawerOpen.value = true;
}

/**
 * 新建文档回调
 *
 * @param payload 表单内容
 */
function handleCreateDoc(payload: CreateKnowledgeDocForm): void {
  const now = dayjs().format('YYYY-MM-DD HH:mm:ss');
  const nextId = docs.value.reduce((maxId, item) => Math.max(maxId, item.id), 100) + 1;
  const isApproved = payload.reviewStatus === 'APPROVED';
  docs.value.unshift({
    id: nextId,
    title: payload.title,
    category: payload.category,
    source: payload.source,
    version: payload.version,
    fileName: payload.fileName,
    fileExt: payload.fileExt,
    chunkCount: payload.autoIndex ? 12 : 0,
    indexStatus: payload.autoIndex ? 'INDEXED' : 'PENDING',
    errorMsg: '',
    reviewStatus: payload.reviewStatus,
    reviewerId: isApproved ? 1 : null,
    effectiveAt: isApproved ? now : null,
    createdAt: now,
    updatedAt: now,
  });
  resetPage();
  message.success(payload.autoIndex ? '文档已创建并完成入库演示' : '文档草稿已登记');
}

/**
 * 更新文档回调
 *
 * @param id 文档 ID
 * @param payload 更新字段
 */
function handleUpdateDoc(id: number, payload: UpdateKnowledgeDocForm): void {
  const target = docs.value.find((item) => item.id === id);
  if (!target) {
    return;
  }
  const now = dayjs().format('YYYY-MM-DD HH:mm:ss');
  target.title = payload.title;
  target.category = payload.category;
  target.source = payload.source;
  target.version = payload.version;
  target.reviewStatus = payload.reviewStatus;
  if (payload.reviewStatus === 'APPROVED' && !target.effectiveAt) {
    target.effectiveAt = now;
    target.reviewerId = 1;
  }
  target.updatedAt = now;
  message.success('文档信息已更新');
}

function getIndexMeta(status: KnowledgeIndexStatus) {
  return KNOWLEDGE_INDEX_STATUS_META[status];
}

function getReviewMeta(status: KnowledgeReviewStatus) {
  return KNOWLEDGE_REVIEW_STATUS_META[status];
}

/**
 * 触发入库或重建向量索引
 *
 * @param doc 目标文档
 */
function handleReindex(doc: RagKnowledgeDoc): void {
  doc.indexStatus = 'INDEXED';
  doc.errorMsg = '';
  doc.chunkCount = doc.chunkCount > 0 ? doc.chunkCount : 12;
  doc.updatedAt = dayjs().format('YYYY-MM-DD HH:mm:ss');
  message.success(`已完成「${doc.title}」向量索引同步`);
}

/**
 * 删除知识库文档
 *
 * @param id 文档 ID
 */
function handleDeleteDoc(id: number): void {
  docs.value = docs.value.filter((item) => item.id !== id);
  if (viewingDoc.value?.id === id) {
    detailDrawerOpen.value = false;
    viewingDoc.value = null;
  }
  message.success('已移除该文档记录');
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
          <a-tag color="blue">已入库 {{ indexedCount }} / {{ docs.length }} 篇</a-tag>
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
        :scroll="{ x: 1180 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'title'">
            <a class="doc-title-link" @click="openDetailDrawer(record)">{{ record.title }}</a>
            <div class="medical-cell-sub">
              <a-tag class="ext-badge">{{ record.fileExt.toUpperCase() }}</a-tag>
              <span>{{ record.fileName }}</span>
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
                :disabled="record.indexStatus === 'INDEXING'"
                @click="handleReindex(record)"
              >
                {{ record.indexStatus === 'INDEXED' ? '重建索引' : '入库' }}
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
                <a-button type="link" size="small" danger>删除</a-button>
              </a-popconfirm>
            </div>
          </template>
        </template>
      </a-table>
    </a-card>

    <KnowledgeFormModal
      v-model:open="formModalOpen"
      :editing-doc="editingDoc"
      @create="handleCreateDoc"
      @update="handleUpdateDoc"
    />

    <KnowledgeDetailDrawer
      v-model:open="detailDrawerOpen"
      :doc="viewingDoc"
      @reindex="handleReindex"
      @edit="openEditModal"
    />
  </div>
</template>

<style scoped lang="less">
.doc-title-link {
  font-weight: 600;
  color: #1d2129;

  &:hover {
    color: #165dff;
  }
}

.ext-badge {
  margin-inline-end: 6px;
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
