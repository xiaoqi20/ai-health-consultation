<script setup lang="ts">
/**
 * 语音医疗热词管理页：支持真实后端分页检索、CRUD、批量导入与百炼云端热词表同步
 */
import { computed, onMounted, reactive, ref, shallowRef } from 'vue';
import { message, Modal, type TableColumnsType, type TablePaginationConfig } from 'ant-design-vue';
import {
  CloudUploadOutlined,
  ImportOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
} from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import {
  ENABLE_STATUS_OPTIONS,
  type EnableStatus,
} from '/@/constants/business/warning-rule-const';
import {
  VOICE_HOTWORD_CATEGORY_META,
  VOICE_HOTWORD_CATEGORY_OPTIONS,
  type VoiceHotwordCategory,
} from '/@/constants/business/voice-hotword-const';
import {
  voiceHotwordApi,
  type SaveVoiceHotwordForm,
  type VoiceHotword,
  type VoiceHotwordSyncState,
} from '/@/api/business/voice-hotword-api';
import VoiceHotwordModal from './components/voice-hotword-modal.vue';

/** 列表加载状态 */
const loading = shallowRef(false);
/** 当前页热词数据 */
const hotwordsList = ref<VoiceHotword[]>([]);
/** 总条数 */
const total = shallowRef(0);
/** 正在切换启停状态的热词 ID 集合 */
const togglingIds = ref<Set<number>>(new Set());
/** 正在删除的热词 ID 集合 */
const deletingIds = ref<Set<number>>(new Set());

/** 筛选与分页查询条件 */
const queryForm = reactive<{
  keyword: string;
  category?: VoiceHotwordCategory;
  status?: EnableStatus;
  pageNum: number;
  pageSize: number;
}>({
  keyword: '',
  category: undefined,
  status: undefined,
  pageNum: 1,
  pageSize: 10,
});

const modalOpen = shallowRef(false);
const editingItem = ref<VoiceHotword | null>(null);

/** 云端热词表同步状态 */
const syncState = ref<VoiceHotwordSyncState>({
  vocabularyId: null,
  lastSyncAt: null,
  enabledCount: 0,
});
const syncing = shallowRef(false);

/** 批量导入弹窗状态 */
const importOpen = shallowRef(false);
const importing = shallowRef(false);
const importText = ref('');

const columns: TableColumnsType<VoiceHotword> = [
  { title: '标准医学术语', dataIndex: 'term', key: 'term', width: 180 },
  { title: '常见误识变体', dataIndex: 'aliases', key: 'aliases', width: 280 },
  { title: '分类', dataIndex: 'category', key: 'category', width: 100, align: 'center' },
  { title: '云端权重', dataIndex: 'weight', key: 'weight', width: 100, align: 'center' },
  { title: '启停状态', dataIndex: 'status', key: 'status', width: 110, align: 'center' },
  { title: '更新时间', dataIndex: 'updatedAt', key: 'updatedAt', width: 165 },
  { title: '操作', key: 'action', width: 145, fixed: 'right' },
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
 * 加载语音热词分页列表
 */
async function fetchHotwords(): Promise<void> {
  loading.value = true;
  try {
    const pageData = await voiceHotwordApi.pageHotwords({
      keyword: queryForm.keyword,
      category: queryForm.category,
      status: queryForm.status,
      pageNum: queryForm.pageNum,
      pageSize: queryForm.pageSize,
    });
    hotwordsList.value = pageData.list;
    total.value = pageData.total;
    queryForm.pageNum = pageData.pageNum;
  } catch {
    // 错误提示已由 axios 统一弹窗
  } finally {
    loading.value = false;
  }
}

/**
 * 加载云端热词表同步状态
 */
async function fetchSyncState(): Promise<void> {
  try {
    syncState.value = await voiceHotwordApi.getSyncState();
  } catch {
    // 状态栏失败不阻断列表操作
  }
}

onMounted(() => {
  void fetchHotwords();
  void fetchSyncState();
});

function handleSearch(): void {
  queryForm.pageNum = 1;
  void fetchHotwords();
}

function handleReset(): void {
  queryForm.keyword = '';
  queryForm.category = undefined;
  queryForm.status = undefined;
  queryForm.pageNum = 1;
  void fetchHotwords();
}

async function handleRefresh(): Promise<void> {
  await Promise.all([fetchHotwords(), fetchSyncState()]);
  message.success('已刷新语音热词列表');
}

function handleTableChange(pag: TablePaginationConfig): void {
  queryForm.pageNum = pag.current ?? 1;
  queryForm.pageSize = pag.pageSize ?? 10;
  void fetchHotwords();
}

function openCreateModal(): void {
  editingItem.value = null;
  modalOpen.value = true;
}

function openEditModal(item: VoiceHotword): void {
  editingItem.value = item;
  modalOpen.value = true;
}

function getCategoryMeta(category: VoiceHotwordCategory) {
  return VOICE_HOTWORD_CATEGORY_META[category] ?? { label: category, color: 'default' };
}

function isToggling(id: number): boolean {
  return togglingIds.value.has(id);
}

function isDeleting(id: number): boolean {
  return deletingIds.value.has(id);
}

/**
 * 行内启停状态切换（调用后端接口持久化并刷新内存纠错词典）
 */
async function handleToggleStatus(item: VoiceHotword, checked: unknown): Promise<void> {
  if (togglingIds.value.has(item.id)) {
    return;
  }
  const targetStatus: EnableStatus = checked ? 'ENABLED' : 'DISABLED';
  togglingIds.value = new Set(togglingIds.value).add(item.id);
  try {
    const updated = await voiceHotwordApi.updateStatus(item.id, targetStatus);
    const index = hotwordsList.value.findIndex((row) => row.id === item.id);
    if (index !== -1) {
      hotwordsList.value[index] = updated;
    }
    message.success(`热词「${updated.term}」已${updated.status === 'ENABLED' ? '启用' : '停用'}`);
    void fetchSyncState();
  } catch {
    // 失败时保持原状态，错误提示已由 axios 统一弹窗
  } finally {
    const next = new Set(togglingIds.value);
    next.delete(item.id);
    togglingIds.value = next;
  }
}

/**
 * 删除指定热词
 */
async function handleDeleteItem(id: number): Promise<void> {
  if (deletingIds.value.has(id)) {
    return;
  }
  deletingIds.value = new Set(deletingIds.value).add(id);
  try {
    await voiceHotwordApi.deleteHotword(id);
    message.success('语音热词已删除');
    await fetchHotwords();
    void fetchSyncState();
  } catch {
    // 错误提示已由 axios 统一弹窗
  } finally {
    const next = new Set(deletingIds.value);
    next.delete(id);
    deletingIds.value = next;
  }
}

/**
 * 新增或编辑保存成功回调
 */
function handleItemSaved(_saved: VoiceHotword, isEdit: boolean): void {
  if (!isEdit) {
    queryForm.pageNum = 1;
  }
  void fetchHotwords();
  void fetchSyncState();
}

function openImportModal(): void {
  importText.value = '';
  importOpen.value = true;
}

/**
 * 解析批量导入文本（每行格式：标准词 | 误识变体1,变体2 | 分类 | 权重）
 */
function parseImportText(raw: string): SaveVoiceHotwordForm[] {
  const categoryMap: Record<string, VoiceHotwordCategory> = {
    药品: 'DRUG',
    症状: 'SYMPTOM',
    检查: 'EXAM',
    科室: 'DEPARTMENT',
    DRUG: 'DRUG',
    SYMPTOM: 'SYMPTOM',
    EXAM: 'EXAM',
    DEPARTMENT: 'DEPARTMENT',
  };
  const items: SaveVoiceHotwordForm[] = [];
  const lines = raw.split(/\r?\n/);
  lines.forEach((lineText, index) => {
    const line = lineText.trim();
    if (!line || line.startsWith('#')) {
      return;
    }
    const parts = line.split('|').map((part) => part.trim());
    const term = parts[0] ?? '';
    if (!term) {
      throw new Error(`第 ${index + 1} 行缺少标准医学术语`);
    }
    const aliases = (parts[1] ?? '')
      .split(/[,，、]/)
      .map((alias) => alias.trim())
      .filter(Boolean);
    const categoryRaw = parts[2] || 'SYMPTOM';
    const category = categoryMap[categoryRaw.toUpperCase()] ?? categoryMap[categoryRaw];
    if (!category) {
      throw new Error(`第 ${index + 1} 行分类非法：${categoryRaw}（仅支持 药品/症状/检查/科室）`);
    }
    const weightRaw = parts[3];
    const weight = weightRaw ? Number(weightRaw) : 4;
    if (!Number.isInteger(weight) || weight < 1 || weight > 5) {
      throw new Error(`第 ${index + 1} 行权重必须为 1~5 的整数`);
    }
    items.push({ term, aliases, category, weight, status: 'ENABLED' });
  });
  if (items.length === 0) {
    throw new Error('请至少输入一条有效的热词');
  }
  if (items.length > 500) {
    throw new Error('单次批量导入不能超过 500 条');
  }
  return items;
}

/**
 * 提交批量导入
 */
async function handleImportSubmit(): Promise<void> {
  let items: SaveVoiceHotwordForm[];
  try {
    items = parseImportText(importText.value);
  } catch (error) {
    message.error(error instanceof Error ? error.message : '导入内容格式有误');
    return;
  }
  importing.value = true;
  try {
    const result = await voiceHotwordApi.importHotwords(items);
    message.success(`批量导入完成：新增 ${result.created} 条，更新 ${result.updated} 条`);
    importOpen.value = false;
    queryForm.pageNum = 1;
    await fetchHotwords();
    void fetchSyncState();
  } catch {
    // 错误提示已由 axios 统一弹窗
  } finally {
    importing.value = false;
  }
}

/**
 * 将已启用热词同步至百炼云端热词表
 */
async function handleSyncCloud(): Promise<void> {
  syncing.value = true;
  try {
    const result = await voiceHotwordApi.syncCloudVocabulary();
    if (result.synced) {
      message.success(result.message || `已同步 ${result.count} 个医疗热词至百炼云端热词表`);
    } else {
      message.warning(result.message || '云端热词表暂未同步');
    }
    await fetchSyncState();
  } catch {
    // 错误提示已由 axios 统一弹窗
  } finally {
    syncing.value = false;
  }
}

/**
 * 查看同步说明
 */
function showSyncHelp(): void {
  Modal.info({
    title: '关于双层热更新',
    content:
      '标准术语与误识变体的新增、编辑、启停、删除会立即刷新 AI 服务内存纠错词典（识别后纠错）；点击「同步至百炼云端热词表」会将当前已启用热词下发至云端识别模型（识别前增强），新建语音会话自动启用最新云端热词表。',
    okText: '知道了',
    width: 500,
  });
}
</script>

<template>
  <div class="medical-page">
    <a-card :bordered="false" class="medical-filter-card">
      <a-form layout="inline" class="medical-filter-form" :model="queryForm">
        <a-form-item label="关键词">
          <a-input
            v-model:value="queryForm.keyword"
            placeholder="标准术语 / 误识变体"
            allow-clear
            style="width: 190px"
            @press-enter="handleSearch"
          />
        </a-form-item>
        <a-form-item label="分类">
          <a-select
            v-model:value="queryForm.category"
            :options="VOICE_HOTWORD_CATEGORY_OPTIONS"
            placeholder="全部分类"
            allow-clear
            style="width: 130px"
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
      <div class="voice-hotword-sync-bar">
        <a-space wrap>
          <span>
            云端热词表：
            <a-tag :color="syncState.vocabularyId ? 'blue' : 'default'">
              {{ syncState.vocabularyId || '尚未同步' }}
            </a-tag>
          </span>
          <span>启用热词：{{ syncState.enabledCount }} 条</span>
          <span>最近同步：{{ syncState.lastSyncAt || '-' }}</span>
          <a-button type="link" size="small" @click="showSyncHelp">机制说明</a-button>
        </a-space>
        <a-space wrap>
          <a-button type="primary" @click="openCreateModal">
            <template #icon><PlusOutlined /></template>
            新增热词
          </a-button>
          <a-button @click="openImportModal">
            <template #icon><ImportOutlined /></template>
            批量导入
          </a-button>
          <a-button type="primary" ghost :loading="syncing" @click="handleSyncCloud">
            <template #icon><CloudUploadOutlined /></template>
            同步至百炼云端热词表
          </a-button>
          <TableOperator :refresh="handleRefresh" />
        </a-space>
      </div>

      <a-table
        row-key="id"
        :loading="loading"
        :columns="columns"
        :data-source="hotwordsList"
        :pagination="pagination"
        :scroll="{ x: 1100 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'term'">
            <span class="medical-cell-title">{{ record.term }}</span>
          </template>

          <template v-else-if="column.key === 'aliases'">
            <a-space v-if="record.aliases && record.aliases.length > 0" wrap :size="4">
              <a-tag v-for="alias in record.aliases" :key="alias" color="default">{{ alias }}</a-tag>
            </a-space>
            <span v-else class="voice-hotword-empty-cell">-</span>
          </template>

          <template v-else-if="column.key === 'category'">
            <a-tag :color="getCategoryMeta(record.category).color">
              {{ getCategoryMeta(record.category).label }}
            </a-tag>
          </template>

          <template v-else-if="column.key === 'weight'">
            <span class="tabular-nums">{{ record.weight }}</span>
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
                title="确认删除该语音热词吗？"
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

    <VoiceHotwordModal
      v-model:open="modalOpen"
      :editing-item="editingItem"
      @saved="handleItemSaved"
    />

    <a-modal
      v-model:open="importOpen"
      title="批量导入语音热词"
      :confirm-loading="importing"
      :width="640"
      ok-text="开始导入"
      cancel-text="取消"
      destroy-on-close
      @ok="handleImportSubmit"
    >
      <div class="voice-hotword-import-hint">
        每行一条，格式：<code>标准医学术语 | 误识变体1,变体2 | 分类 | 权重</code><br />
        分类支持 药品 / 症状 / 检查 / 科室；权重 1~5 可省略（默认 4）；标准术语已存在时按行更新，否则新增。
      </div>
      <a-textarea
        v-model:value="importText"
        :rows="10"
        placeholder="# 示例：&#10;二甲双胍 | 二甲双瓜,二甲双刮 | 药品 | 5&#10;糖化血红蛋白 | 糖化雪红蛋白,唐化血红蛋白 | 检查 | 5"
      />
    </a-modal>
  </div>
</template>

<style scoped lang="less">
.voice-hotword-sync-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
  color: rgba(0, 0, 0, 0.65);
}

.voice-hotword-empty-cell {
  color: rgba(0, 0, 0, 0.35);
}

.voice-hotword-import-hint {
  margin-bottom: 10px;
  color: rgba(0, 0, 0, 0.65);
  font-size: 13px;
  line-height: 1.7;
}
</style>
