<script setup lang="ts">
/**
 * 附近医院管理页：真实联调后端分页查询、经纬度展示、启停切换与机构维护
 */
import { computed, onMounted, reactive, ref, shallowRef } from 'vue';
import { message, type TableColumnsType, type TablePaginationConfig } from 'ant-design-vue';
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import { CITY_OPTIONS } from '/@/constants/business/medical-const';
import { ENABLE_STATUS_OPTIONS, type EnableStatus } from '/@/constants/business/warning-rule-const';
import { hospitalApi, type AdminHospital } from '/@/api/business/hospital-api';
import HospitalFormDrawer from './components/hospital-form-drawer.vue';

/** 列表加载状态 */
const loading = shallowRef(false);
/** 当前页医院数据 */
const hospitalsList = ref<AdminHospital[]>([]);
/** 总记录数 */
const total = shallowRef(0);
/** 正在切换启停状态的医院 ID 集合 */
const togglingIds = ref<Set<number>>(new Set());
/** 正在删除的医院 ID 集合 */
const deletingIds = ref<Set<number>>(new Set());

/** 分页与筛选参数 */
const queryForm = reactive<{
  keyword: string;
  city?: string;
  status?: EnableStatus;
  pageNum: number;
  pageSize: number;
}>({
  keyword: '',
  city: undefined,
  status: undefined,
  pageNum: 1,
  pageSize: 10,
});

const drawerOpen = shallowRef(false);
const editingHospital = ref<AdminHospital | null>(null);

const columns: TableColumnsType<AdminHospital> = [
  { title: '医院名称 / 等级', dataIndex: 'name', key: 'name', width: 280 },
  { title: '所在城市', dataIndex: 'city', key: 'city', width: 115 },
  { title: '详细地址', dataIndex: 'address', key: 'address', width: 240, ellipsis: true },
  { title: '电话与门诊时间', dataIndex: 'phone', key: 'contact', width: 220 },
  { title: 'GCJ-02 坐标', key: 'coord', width: 175 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 100, align: 'center' },
  { title: '操作', key: 'action', width: 150, fixed: 'right' },
];

/** 受控分页配置 */
const pagination = computed<TablePaginationConfig>(() => ({
  current: queryForm.pageNum,
  pageSize: queryForm.pageSize,
  total: total.value,
  showSizeChanger: true,
  pageSizeOptions: ['10', '20', '50'],
  showTotal: (t: number) => `共 ${t} 家`,
}));

/**
 * 从后端分页加载附近医院列表
 */
async function fetchHospitals(): Promise<void> {
  loading.value = true;
  try {
    const pageData = await hospitalApi.pageHospitals({
      keyword: queryForm.keyword,
      city: queryForm.city,
      status: queryForm.status,
      pageNum: queryForm.pageNum,
      pageSize: queryForm.pageSize,
    });
    hospitalsList.value = pageData.list;
    total.value = pageData.total;
    queryForm.pageNum = pageData.pageNum;
  } catch {
    // 错误提示已由 axios 统一处理
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  void fetchHospitals();
});

function handleSearch(): void {
  queryForm.pageNum = 1;
  void fetchHospitals();
}

function handleReset(): void {
  queryForm.keyword = '';
  queryForm.city = undefined;
  queryForm.status = undefined;
  queryForm.pageNum = 1;
  void fetchHospitals();
}

async function handleRefresh(): Promise<void> {
  await fetchHospitals();
  message.success('已刷新附近医院列表');
}

function handleTableChange(pag: TablePaginationConfig): void {
  queryForm.pageNum = pag.current ?? 1;
  queryForm.pageSize = pag.pageSize ?? 10;
  void fetchHospitals();
}

function openCreateDrawer(): void {
  editingHospital.value = null;
  drawerOpen.value = true;
}

function openEditDrawer(hospital: AdminHospital): void {
  editingHospital.value = hospital;
  drawerOpen.value = true;
}

function isToggling(id: number): boolean {
  return togglingIds.value.has(id);
}

function isDeleting(id: number): boolean {
  return deletingIds.value.has(id);
}

/**
 * 行内切换医院启停状态
 *
 * @param hospital 目标医院
 * @param checked 开关目标值
 */
async function handleToggleStatus(hospital: AdminHospital, checked: unknown): Promise<void> {
  if (isToggling(hospital.id)) {
    return;
  }
  const nextStatus: EnableStatus = checked ? 'ENABLED' : 'DISABLED';
  const nextSet = new Set(togglingIds.value);
  nextSet.add(hospital.id);
  togglingIds.value = nextSet;
  try {
    await hospitalApi.updateHospitalStatus(hospital.id, nextStatus);
    message.success(`「${hospital.name}」已${nextStatus === 'ENABLED' ? '启用' : '停用'}`);
    await fetchHospitals();
  } catch {
    // 错误提示已由 axios 统一处理
  } finally {
    const doneSet = new Set(togglingIds.value);
    doneSet.delete(hospital.id);
    togglingIds.value = doneSet;
  }
}

/**
 * 删除附近医院记录
 *
 * @param id 医院主键 ID
 */
async function handleDeleteHospital(id: number): Promise<void> {
  if (isDeleting(id)) {
    return;
  }
  const nextSet = new Set(deletingIds.value);
  nextSet.add(id);
  deletingIds.value = nextSet;
  try {
    await hospitalApi.deleteHospital(id);
    message.success('已删除该医院记录');
    if (hospitalsList.value.length === 1 && queryForm.pageNum > 1) {
      queryForm.pageNum -= 1;
    }
    await fetchHospitals();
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
 * @param saved 保存后的医院记录
 * @param isEdit 是否为编辑模式
 */
async function handleHospitalSaved(saved: AdminHospital, isEdit: boolean): Promise<void> {
  message.success(isEdit ? `医院「${saved.name}」信息已更新` : `已新增医院「${saved.name}」`);
  if (!isEdit) {
    queryForm.pageNum = 1;
  }
  await fetchHospitals();
}
</script>

<template>
  <div class="medical-page">
    <a-card :bordered="false" class="medical-filter-card">
      <a-form layout="inline" class="medical-filter-form" :model="queryForm">
        <a-form-item label="关键词">
          <a-input
            v-model:value="queryForm.keyword"
            placeholder="医院名称 / 地址 / 电话"
            allow-clear
            style="width: 220px"
            @press-enter="handleSearch"
          />
        </a-form-item>
        <a-form-item label="城市">
          <a-select
            v-model:value="queryForm.city"
            :options="CITY_OPTIONS"
            placeholder="全部城市"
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
            新增医院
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
        :data-source="hospitalsList"
        :pagination="pagination"
        :scroll="{ x: 1180 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'name'">
            <div class="medical-cell-title">{{ record.name }}</div>
            <div v-if="record.levelTag" class="medical-cell-sub">
              <a-tag color="blue" class="level-tag">{{ record.levelTag }}</a-tag>
            </div>
          </template>

          <template v-else-if="column.key === 'city'">
            <span>{{ record.province }} · {{ record.city }}</span>
          </template>

          <template v-else-if="column.key === 'contact'">
            <div class="tabular-nums">{{ record.phone || '-' }}</div>
            <div class="medical-cell-sub">{{ record.businessHours || '-' }}</div>
          </template>

          <template v-else-if="column.key === 'coord'">
            <div class="coord-text tabular-nums">
              {{ Number(record.latitude).toFixed(6) }}, {{ Number(record.longitude).toFixed(6) }}
            </div>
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

          <template v-else-if="column.key === 'action'">
            <div class="smart-table-operate">
              <a-button type="link" size="small" @click="openEditDrawer(record)">编辑</a-button>
              <a-divider type="vertical" />
              <a-popconfirm
                title="确认删除该医院记录吗？"
                ok-text="确认"
                cancel-text="取消"
                @confirm="handleDeleteHospital(record.id)"
              >
                <a-button type="link" size="small" danger :loading="isDeleting(record.id)">删除</a-button>
              </a-popconfirm>
            </div>
          </template>
        </template>
      </a-table>
    </a-card>

    <HospitalFormDrawer v-model:open="drawerOpen" :editing-hospital="editingHospital" @saved="handleHospitalSaved" />
  </div>
</template>

<style scoped lang="less">
.level-tag {
  margin-inline-end: 0;
  font-size: 11px;
  line-height: 16px;
  padding: 0 5px;
}

.coord-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  color: #4e5969;
}
</style>
