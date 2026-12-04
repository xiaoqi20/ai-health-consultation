<script setup lang="ts">
/**
 * 在线专家管理页：名片化列表展示、多维筛选与状态切换
 */
import { computed, reactive, ref, shallowRef } from 'vue';
import { message, type TableColumnsType } from 'ant-design-vue';
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import { useStaticTable } from '/@/composables/useStaticTable';
import {
  CITY_OPTIONS,
  DEPARTMENT_OPTIONS,
  EXPERT_STATUS_META,
  EXPERT_STATUS_OPTIONS,
  type ExpertStatus,
} from '/@/constants/business/medical-const';
import type { AdminExpert, SaveExpertForm } from '/@/api/business/expert-api';
import ExpertFormDrawer from './components/expert-form-drawer.vue';

/** 对齐数据库预置专家结构的静态预览数据 */
const INITIAL_EXPERTS: AdminExpert[] = [
  {
    id: 1,
    name: '张志明',
    avatarUrl: '',
    title: '主任医师',
    department: '内科',
    hospitalName: '北京协和医院',
    province: '北京',
    city: '北京',
    rating: 4.95,
    consultCount: 2860,
    specialtyTags: ['高血压管理', '冠心病随访', '糖尿病慢病管理', '内分泌代谢'],
    bio: '从事大内科与心血管慢病管理临床工作 15 年，擅长高血压分层评估、糖脂代谢异常综合干预及老年多病共存用药梳理。',
    textConsultPoints: 10,
    voiceEnabled: false,
    videoEnabled: false,
    status: 'ONLINE',
  },
  {
    id: 2,
    name: '李明远',
    avatarUrl: '',
    title: '副主任医师',
    department: '外科',
    hospitalName: '北京同仁医院',
    province: '北京',
    city: '北京',
    rating: 4.88,
    consultCount: 1850,
    specialtyTags: ['微创外科', '创伤评估', '骨关节康复', '术后护理'],
    bio: '从事普外科及微创外科临床工作 12 年，熟悉常见外伤处理、软组织挫伤护理及手术后居家恢复注意事项指导。',
    textConsultPoints: 10,
    voiceEnabled: false,
    videoEnabled: false,
    status: 'ONLINE',
  },
  {
    id: 3,
    name: '王雅琴',
    avatarUrl: '',
    title: '主任医师',
    department: '妇产科',
    hospitalName: '上海交通大学医学院附属瑞金医院',
    province: '上海',
    city: '上海',
    rating: 4.93,
    consultCount: 2340,
    specialtyTags: ['孕产保健', '内分泌调理', '更年期健康管理'],
    bio: '从事妇产科临床工作 16 年，熟悉女性周期健康科普、孕前体检报告解读与日常健康随访建议。',
    textConsultPoints: 15,
    voiceEnabled: false,
    videoEnabled: false,
    status: 'ONLINE',
  },
  {
    id: 4,
    name: '陈晓峰',
    avatarUrl: '',
    title: '副主任医师',
    department: '心血管内科',
    hospitalName: '中山大学附属第一医院',
    province: '广东',
    city: '广州',
    rating: 4.91,
    consultCount: 1620,
    specialtyTags: ['血压波动分析', '心率监测指导', '居家康复'],
    bio: '长期专注心血管健康管理，擅长解答血压心率日常异常波动的注意事项及就医指征评估。',
    textConsultPoints: 10,
    voiceEnabled: false,
    videoEnabled: false,
    status: 'OFFLINE',
  },
  {
    id: 5,
    name: '周敏',
    avatarUrl: '',
    title: '主治医师',
    department: '全科医学科',
    hospitalName: '浙江大学医学院附属第一医院',
    province: '浙江',
    city: '杭州',
    rating: 4.86,
    consultCount: 980,
    specialtyTags: ['体检报告解读', '慢病日常管理', '科学饮食'],
    bio: '提供综合常见指标初筛解读与分诊去向参考建议，帮助用户明确线下挂号科室方向。',
    textConsultPoints: 8,
    voiceEnabled: false,
    videoEnabled: false,
    status: 'DISABLED',
  },
];

const expertsList = ref<AdminExpert[]>(INITIAL_EXPERTS.map((item) => ({ ...item, specialtyTags: [...item.specialtyTags] })));

const queryForm = reactive<{
  keyword: string;
  department?: string;
  city?: string;
  status?: ExpertStatus;
}>({
  keyword: '',
  department: undefined,
  city: undefined,
  status: undefined,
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

const filteredExperts = computed(() => {
  const kw = queryForm.keyword.trim().toLowerCase();
  return expertsList.value.filter((item) => {
    const matchKw =
      !kw ||
      item.name.toLowerCase().includes(kw) ||
      item.hospitalName.toLowerCase().includes(kw) ||
      item.specialtyTags.some((tag) => tag.toLowerCase().includes(kw));
    const matchDept = !queryForm.department || item.department === queryForm.department;
    const matchCity = !queryForm.city || item.city === queryForm.city;
    const matchStatus = !queryForm.status || item.status === queryForm.status;
    return matchKw && matchDept && matchCity && matchStatus;
  });
});

const { pagedList, pagination, handleTableChange, resetPage } = useStaticTable(filteredExperts);

function handleSearch(): void {
  resetPage();
}

function handleReset(): void {
  queryForm.keyword = '';
  queryForm.department = undefined;
  queryForm.city = undefined;
  queryForm.status = undefined;
  resetPage();
}

function handleRefresh(): void {
  message.success('已刷新专家列表');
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

function handleStatusChange(expert: AdminExpert, nextStatus: ExpertStatus): void {
  expert.status = nextStatus;
  message.success(`专家「${expert.name}」状态已切换为${EXPERT_STATUS_META[nextStatus].label}`);
}

function handleDeleteExpert(id: number): void {
  expertsList.value = expertsList.value.filter((item) => item.id !== id);
  message.success('已移除该专家资料');
}

function handleSaveExpert(payload: SaveExpertForm, editingId: number | null): void {
  if (editingId !== null) {
    const target = expertsList.value.find((item) => item.id === editingId);
    if (!target) {
      return;
    }
    Object.assign(target, payload);
    message.success('专家资料已更新');
    return;
  }

  const nextId = expertsList.value.reduce((maxId, item) => Math.max(maxId, item.id), 0) + 1;
  expertsList.value.unshift({
    id: nextId,
    ...payload,
    rating: 5.0,
    consultCount: 0,
  });
  resetPage();
  message.success('已新增在线专家');
}
</script>

<template>
  <div class="medical-page">
    <a-card :bordered="false" class="medical-filter-card">
      <a-form layout="inline" class="medical-filter-form" :model="queryForm">
        <a-form-item label="关键词">
          <a-input
            v-model:value="queryForm.keyword"
            placeholder="姓名 / 医院 / 擅长领域"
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
        :columns="columns"
        :data-source="pagedList"
        :pagination="pagination"
        :scroll="{ x: 1180 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'expertInfo'">
            <div class="expert-card-cell">
              <a-avatar :size="38" class="expert-avatar">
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
            <div class="tabular-nums">{{ record.rating.toFixed(2) }} 分</div>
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
              <a-dropdown>
                <a-button type="link" size="small">状态</a-button>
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
                <a-button type="link" size="small" danger>删除</a-button>
              </a-popconfirm>
            </div>
          </template>
        </template>
      </a-table>
    </a-card>

    <ExpertFormDrawer v-model:open="drawerOpen" :editing-expert="editingExpert" @save="handleSaveExpert" />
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
