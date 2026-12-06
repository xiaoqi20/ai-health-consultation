<script setup lang="ts">
/**
 * 在线专家管理页：支持多维筛选、真实后端分页、状态切换与专家资料维护
 */
import { computed, onMounted, reactive, ref, shallowRef } from 'vue';
import { message, type TableColumnsType, type TablePaginationConfig } from 'ant-design-vue';
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import {
  CITY_OPTIONS,
  DEPARTMENT_OPTIONS,
  EXPERT_STATUS_META,
  EXPERT_STATUS_OPTIONS,
  type ExpertStatus,
} from '/@/constants/business/medical-const';
import { expertApi, type AdminExpert } from '/@/api/business/expert-api';
import ExpertFormDrawer from './components/expert-form-drawer.vue';

/** 列表加载状态 */
const loading = shallowRef(false);
/** 当前页专家数据 */
const expertsList = ref<AdminExpert[]>([]);
/** 总记录数 */
const total = shallowRef(0);
/** 正在切换状态的专家 ID 集合 */
const togglingIds = ref<Set<number>>(new Set());
/** 正在删除的专家 ID 集合 */
const deletingIds = ref<Set<number>>(new Set());

/** 分页与筛选参数 */
const queryForm = reactive<{
  keyword: string;
  department?: string;
  city?: string;
  status?: ExpertStatus;
  pageNum: number;
  pageSize: number;
}>({
  keyword: '',
  department: undefined,
  city: undefined,
  status: undefined,
  pageNum: 1,
  pageSize: 10,
});

const drawerOpen = shallowRef(false);
const editingExpert = ref<AdminExpert | null>(null);

const columns: TableColumnsType<AdminExpert> = [
  { title: '专家信息', dataIndex: 'name', key: 'expertInfo', width: 250 },
  { title: '省市', dataIndex: 'city', key: 'city', width: 110 },
  { title: '擅长领域', dataIndex: 'specialtyTags', key: 'specialtyTags', width: 230 },
  { title: '评分 / 问诊量', dataIndex: 'rating', key: 'metrics', width: 145, align: 'right' },
  { title: '咨询定价', dataIndex: 'textConsultPoints', key: 'pricing', width: 130 },
  { title: '接诊状态', dataIndex: 'status', key: 'status', width: 110 },
  { title: '操作', key: 'action', width: 210, fixed: 'right' },
];

/** 受控分页配置 */
const pagination = computed<TablePaginationConfig>(() => ({
  current: queryForm.pageNum,
  pageSize: queryForm.pageSize,
  total: total.value,
  showSizeChanger: true,
  pageSizeOptions: ['10', '20', '50'],
  showTotal: (t: number) => `共 ${t} 位`,
}));

/**
 * 从后端分页加载在线专家列表
 */
async function fetchExperts(): Promise<void> {
  loading.value = true;
  try {
    const pageData = await expertApi.pageExperts({
      keyword: queryForm.keyword,
      department: queryForm.department,
      city: queryForm.city,
      status: queryForm.status,
      pageNum: queryForm.pageNum,
      pageSize: queryForm.pageSize,
    });
    expertsList.value = pageData.list;
    total.value = pageData.total;
    queryForm.pageNum = pageData.pageNum;
  } catch {
    // 错误提示已由 axios 统一处理
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  void fetchExperts();
});

function handleSearch(): void {
  queryForm.pageNum = 1;
  void fetchExperts();
}

function handleReset(): void {
  queryForm.keyword = '';
  queryForm.department = undefined;
  queryForm.city = undefined;
  queryForm.status = undefined;
  queryForm.pageNum = 1;
  void fetchExperts();
}

async function handleRefresh(): Promise<void> {
  await fetchExperts();
  message.success('已刷新专家列表');
}

function handleTableChange(pag: TablePaginationConfig): void {
  queryForm.pageNum = pag.current ?? 1;
  queryForm.pageSize = pag.pageSize ?? 10;
  void fetchExperts();
}

function openCreateDrawer(): void {
  editingExpert.value = null;
  drawerOpen.value = true;
}

function openEditDrawer(expert: AdminExpert): void {
  editingExpert.value = expert;
  drawerOpen.value = true;
}

function getExpertStatusMeta(status: ExpertStatus) {
  return EXPERT_STATUS_META[status];
}

function isToggling(id: number): boolean {
  return togglingIds.value.has(id);
}

function isDeleting(id: number): boolean {
  return deletingIds.value.has(id);
}

/**
 * 切换专家接诊状态
 *
 * @param expert 目标专家
 * @param nextStatus 目标接诊状态
 */
async function handleStatusChange(expert: AdminExpert, nextStatus: ExpertStatus): Promise<void> {
  if (expert.status === nextStatus || isToggling(expert.id)) {
    return;
  }
  const nextSet = new Set(togglingIds.value);
  nextSet.add(expert.id);
  togglingIds.value = nextSet;
  try {
    await expertApi.updateExpertStatus(expert.id, nextStatus);
    message.success(`专家「${expert.name}」状态已切换为${EXPERT_STATUS_META[nextStatus].label}`);
    await fetchExperts();
  } catch {
    // 错误提示已由 axios 统一处理
  } finally {
    const doneSet = new Set(togglingIds.value);
    doneSet.delete(expert.id);
    togglingIds.value = doneSet;
  }
}

/**
 * 逻辑删除专家资料（若删除当前页最后一条则自动回退上一页）
 *
 * @param id 专家主键 ID
 */
async function handleDeleteExpert(id: number): Promise<void> {
  if (isDeleting(id)) {
    return;
  }
  const nextSet = new Set(deletingIds.value);
  nextSet.add(id);
  deletingIds.value = nextSet;
  try {
    await expertApi.deleteExpert(id);
    message.success('已移除该专家资料');
    if (expertsList.value.length === 1 && queryForm.pageNum > 1) {
      queryForm.pageNum -= 1;
    }
    await fetchExperts();
  } catch {
    // 错误提示已由 axios 统一处理
  } finally {
    const doneSet = new Set(deletingIds.value);
    doneSet.delete(id);
    deletingIds.value = doneSet;
  }
}

/**
 * 新增或编辑抽屉保存成功后刷新列表
 *
 * @param saved 保存后的专家对象
 * @param isEdit 是否为编辑模式
 */
async function handleExpertSaved(saved: AdminExpert, isEdit: boolean): Promise<void> {
  message.success(isEdit ? `专家「${saved.name}」资料已更新` : `已新增在线专家「${saved.name}」`);
  if (!isEdit) {
    queryForm.pageNum = 1;
  }
  await fetchExperts();
}
</script>

<template>
  <div class="medical-page">
    <a-card :bordered="false" class="medical-filter-card">
      <a-form layout="inline" class="medical-filter-form" :model="queryForm">
        <a-form-item label="关键词">
          <a-input
            v-model:value="queryForm.keyword"
            placeholder="姓名 / 医院 / 简介"
            allow-clear
            style="width: 200px"
            @press-enter="handleSearch"
          />
        </a-form-item>
        <a-form-item label="科室">
          <a-select
            v-model:value="queryForm.department"
            :options="DEPARTMENT_OPTIONS"
            placeholder="全部科室"
            allow-clear
            style="width: 135px"
          />
        </a-form-item>
        <a-form-item label="城市">
          <a-select
            v-model:value="queryForm.city"
            :options="CITY_OPTIONS"
            placeholder="全部城市"
            allow-clear
            style="width: 120px"
          />
        </a-form-item>
        <a-form-item label="接诊状态">
          <a-select
            v-model:value="queryForm.status"
            :options="EXPERT_STATUS_OPTIONS"
            placeholder="全部状态"
            allow-clear
            style="width: 125px"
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
            新增专家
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
        :data-source="expertsList"
        :pagination="pagination"
        :scroll="{ x: 1180 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'expertInfo'">
            <div class="expert-card-cell">
              <a-avatar :size="38" :src="record.avatarUrl || undefined" class="expert-avatar">
                {{ record.name.slice(0, 1) }}
              </a-avatar>
              <div class="expert-meta">
                <div class="expert-name-line">
                  <span class="medical-cell-title">{{ record.name }}</span>
                  <a-tag color="blue" class="title-tag">{{ record.title }}</a-tag>
                </div>
                <div class="medical-cell-sub">{{ record.hospitalName }} · {{ record.department }}</div>
              </div>
            </div>
          </template>

          <template v-else-if="column.key === 'city'">
            <span>{{ record.province }} · {{ record.city }}</span>
          </template>

          <template v-else-if="column.key === 'specialtyTags'">
            <a-space :size="4" wrap>
              <a-tag v-for="tag in record.specialtyTags.slice(0, 2)" :key="tag">{{ tag }}</a-tag>
              <a-tooltip
                v-if="record.specialtyTags.length > 2"
                :title="record.specialtyTags.slice(2).join('、')"
              >
                <a-tag>+{{ record.specialtyTags.length - 2 }}</a-tag>
              </a-tooltip>
            </a-space>
          </template>

          <template v-else-if="column.key === 'metrics'">
            <div class="tabular-nums">{{ Number(record.rating).toFixed(2) }} 分</div>
            <div class="medical-cell-sub tabular-nums">{{ record.consultCount }} 次问诊</div>
          </template>

          <template v-else-if="column.key === 'pricing'">
            <div class="tabular-nums">{{ record.textConsultPoints }} 积分 / 次</div>
            <div class="medical-cell-sub">
              文字{{ record.voiceEnabled ? ' · 语音' : '' }}{{ record.videoEnabled ? ' · 视频' : '' }}
            </div>
          </template>

          <template v-else-if="column.key === 'status'">
            <a-tag :color="getExpertStatusMeta(record.status).color">
              {{ getExpertStatusMeta(record.status).label }}
            </a-tag>
          </template>

          <template v-else-if="column.key === 'action'">
            <div class="smart-table-operate">
              <a-button type="link" size="small" @click="openEditDrawer(record)">编辑</a-button>
              <a-divider type="vertical" />
              <a-dropdown :disabled="isToggling(record.id)">
                <a-button type="link" size="small" :loading="isToggling(record.id)">状态</a-button>
                <template #overlay>
                  <a-menu>
                    <a-menu-item key="ONLINE" @click="handleStatusChange(record, 'ONLINE')">设为在线接诊</a-menu-item>
                    <a-menu-item key="OFFLINE" @click="handleStatusChange(record, 'OFFLINE')">设为暂离线</a-menu-item>
                    <a-menu-item key="DISABLED" @click="handleStatusChange(record, 'DISABLED')">设为已停诊</a-menu-item>
                  </a-menu>
                </template>
              </a-dropdown>
              <a-divider type="vertical" />
              <a-popconfirm
                title="确认删除该专家资料吗？"
                ok-text="确认"
                cancel-text="取消"
                @confirm="handleDeleteExpert(record.id)"
              >
                <a-button type="link" size="small" danger :loading="isDeleting(record.id)">删除</a-button>
              </a-popconfirm>
            </div>
          </template>
        </template>
      </a-table>
    </a-card>

    <ExpertFormDrawer v-model:open="drawerOpen" :editing-expert="editingExpert" @saved="handleExpertSaved" />
  </div>
</template>

<style scoped lang="less">
.expert-card-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}

.expert-avatar {
  flex-shrink: 0;
  background-color: #165dff;
  color: #ffffff;
  font-weight: 600;
}

.expert-meta {
  min-width: 0;
}

.expert-name-line {
  display: flex;
  align-items: center;
  gap: 6px;
}

.title-tag {
  margin-inline-end: 0;
  font-size: 11px;
  line-height: 16px;
  padding: 0 5px;
}
</style>
