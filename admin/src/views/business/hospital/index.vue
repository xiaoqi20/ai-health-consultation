<script setup lang="ts">
/**
 * 附近医院管理页：支持省市与启停筛选、等宽经纬度展示及抽屉编辑
 */
import { computed, reactive, ref, shallowRef } from 'vue';
import { message, type TableColumnsType } from 'ant-design-vue';
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import { useStaticTable } from '/@/composables/useStaticTable';
import { CITY_OPTIONS } from '/@/constants/business/medical-const';
import { ENABLE_STATUS_OPTIONS, type EnableStatus } from '/@/constants/business/warning-rule-const';
import type { AdminHospital, SaveHospitalForm } from '/@/api/business/hospital-api';
import HospitalFormDrawer from './components/hospital-form-drawer.vue';

/** 对齐数据库预置种子的医院列表静态数据 */
const INITIAL_HOSPITALS: AdminHospital[] = [
  {
    id: 1,
    name: '北京协和医院（东单院区）',
    levelTag: '三级甲等',
    province: '北京',
    city: '北京',
    address: '北京市东城区帅府园一号',
    phone: '010-69156114',
    businessHours: '门诊 08:00-17:00（急诊 24 小时）',
    latitude: 39.91231,
    longitude: 116.41602,
    bookingUrl: '',
    status: 'ENABLED',
  },
  {
    id: 2,
    name: '首都医科大学附属北京同仁医院（崇文门院区）',
    levelTag: '三级甲等',
    province: '北京',
    city: '北京',
    address: '北京市东城区东交民巷1号',
    phone: '010-58266699',
    businessHours: '门诊 08:00-17:00（急诊 24 小时）',
    latitude: 39.90328,
    longitude: 116.41668,
    bookingUrl: '',
    status: 'ENABLED',
  },
  {
    id: 3,
    name: '上海交通大学医学院附属瑞金医院',
    levelTag: '三级甲等',
    province: '上海',
    city: '上海',
    address: '上海市黄浦区瑞金二路197号',
    phone: '021-64370045',
    businessHours: '门诊 08:00-17:00（急诊 24 小时）',
    latitude: 31.21164,
    longitude: 121.46752,
    bookingUrl: '',
    status: 'ENABLED',
  },
  {
    id: 4,
    name: '复旦大学附属华山医院',
    levelTag: '三级甲等',
    province: '上海',
    city: '上海',
    address: '上海市静安区乌鲁木齐中路12号',
    phone: '021-52889999',
    businessHours: '门诊 08:00-17:00（急诊 24 小时）',
    latitude: 31.21593,
    longitude: 121.44528,
    bookingUrl: '',
    status: 'ENABLED',
  },
  {
    id: 5,
    name: '中山大学附属第一医院',
    levelTag: '三级甲等',
    province: '广东',
    city: '广州',
    address: '广东省广州市越秀区中山二路58号',
    phone: '020-87755766',
    businessHours: '门诊 08:00-17:30（急诊 24 小时）',
    latitude: 23.12776,
    longitude: 113.28969,
    bookingUrl: '',
    status: 'ENABLED',
  },
  {
    id: 6,
    name: '浙江大学医学院附属第一医院（庆春院区）',
    levelTag: '三级甲等',
    province: '浙江',
    city: '杭州',
    address: '浙江省杭州市上城区庆春路79号',
    phone: '0571-87236114',
    businessHours: '门诊 08:00-17:00（急诊 24 小时）',
    latitude: 30.25874,
    longitude: 120.18061,
    bookingUrl: '',
    status: 'ENABLED',
  },
];

const hospitalsList = ref<AdminHospital[]>(INITIAL_HOSPITALS.map((item) => ({ ...item })));

const queryForm = reactive<{
  keyword: string;
  city?: string;
  status?: EnableStatus;
}>({
  keyword: '',
  city: undefined,
  status: undefined,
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

const filteredHospitals = computed(() => {
  const kw = queryForm.keyword.trim().toLowerCase();
  return hospitalsList.value.filter((item) => {
    const matchKw =
      !kw ||
      item.name.toLowerCase().includes(kw) ||
      item.address.toLowerCase().includes(kw) ||
      item.phone.includes(kw);
    const matchCity = !queryForm.city || item.city === queryForm.city;
    const matchStatus = !queryForm.status || item.status === queryForm.status;
    return matchKw && matchCity && matchStatus;
  });
});

const { pagedList, pagination, handleTableChange, resetPage } = useStaticTable(filteredHospitals);

function handleSearch(): void {
  resetPage();
}

function handleReset(): void {
  queryForm.keyword = '';
  queryForm.city = undefined;
  queryForm.status = undefined;
  resetPage();
}

function handleRefresh(): void {
  message.success('已刷新附近医院列表');
}

function openCreateDrawer(): void {
  editingHospital.value = null;
  drawerOpen.value = true;
}

function openEditDrawer(hospital: AdminHospital): void {
  editingHospital.value = hospital;
  drawerOpen.value = true;
}

function handleToggleStatus(hospital: AdminHospital, checked: unknown): void {
  hospital.status = checked ? 'ENABLED' : 'DISABLED';
  message.success(`「${hospital.name}」已${hospital.status === 'ENABLED' ? '启用' : '停用'}`);
}

function handleDeleteHospital(id: number): void {
  hospitalsList.value = hospitalsList.value.filter((item) => item.id !== id);
  message.success('已删除该医院记录');
}

function handleSaveHospital(payload: SaveHospitalForm, editingId: number | null): void {
  if (editingId !== null) {
    const target = hospitalsList.value.find((item) => item.id === editingId);
    if (!target) {
      return;
    }
    Object.assign(target, payload);
    message.success('医院信息已更新');
    return;
  }

  const nextId = hospitalsList.value.reduce((maxId, item) => Math.max(maxId, item.id), 0) + 1;
  hospitalsList.value.unshift({
    id: nextId,
    ...payload,
  });
  resetPage();
  message.success('已新增医院记录');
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
        :columns="columns"
        :data-source="pagedList"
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
              {{ record.latitude.toFixed(6) }}, {{ record.longitude.toFixed(6) }}
            </div>
          </template>

          <template v-else-if="column.key === 'status'">
            <a-switch
              :checked="record.status === 'ENABLED'"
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
                <a-button type="link" size="small" danger>删除</a-button>
              </a-popconfirm>
            </div>
          </template>
        </template>
      </a-table>
    </a-card>

    <HospitalFormDrawer v-model:open="drawerOpen" :editing-hospital="editingHospital" @save="handleSaveHospital" />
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
