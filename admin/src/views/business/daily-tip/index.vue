<script setup lang="ts">
/**
 * 每日小常识与推荐提问管理页：采用顶部分类 Tabs 动态切换两类运营内容列表
 */
import { computed, reactive, ref, shallowRef } from 'vue';
import dayjs from 'dayjs';
import { message, type TableColumnsType } from 'ant-design-vue';
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import { useStaticTable } from '/@/composables/useStaticTable';
import type { DailyTipType } from '/@/constants/business/medical-const';
import { ENABLE_STATUS_OPTIONS, type EnableStatus } from '/@/constants/business/warning-rule-const';
import type { DailyHealthTip, SaveDailyTipForm } from '/@/api/business/daily-tip-api';
import DailyTipModal from './components/daily-tip-modal.vue';

/** 对齐小程序端问一问首页展示口径的初始演示数据集 */
const INITIAL_TIPS: DailyHealthTip[] = [
  {
    id: 1,
    tipType: 'DAILY_TIP',
    title: '合理用药小贴士：避免同类退热镇痛药叠加使用',
    content: '服用复方感冒药或解热镇痛药前请仔细核对成分表，避免重复摄入相同成分增加胃肠或肝肾负担。',
    source: '科普资料库（健康参考）',
    publishDate: '2026-12-04',
    sortOrder: 1,
    status: 'ENABLED',
    updatedAt: '2026-12-04 08:30:00',
  },
  {
    id: 2,
    tipType: 'DAILY_TIP',
    title: '居家血压测量前请静坐 5~10 分钟保持平稳心态',
    content: '测压前 30 分钟内避免饮用浓茶、咖啡或剧烈运动，袖带高度应与心脏齐平，连续两次间隔 1~2 分钟取平均值。',
    source: '国家基层高血压防治科普指南',
    publishDate: '2026-12-03',
    sortOrder: 2,
    status: 'ENABLED',
    updatedAt: '2026-12-03 10:15:00',
  },
  {
    id: 3,
    tipType: 'DAILY_TIP',
    title: '秋冬换季室内通风与呼吸道日常防护提醒',
    content: '建议每日开窗通风 2 次、每次 15~30 分钟，保持室内湿度 40%~60%；出现持续发热或胸闷请及时线下就医。',
    source: '社区健康宣教中心',
    publishDate: '2026-12-02',
    sortOrder: 3,
    status: 'DISABLED',
    updatedAt: '2026-12-02 16:00:00',
  },
  {
    id: 11,
    tipType: 'QUICK_PROMPT',
    title: '出现咽喉不适时居家护理需要注意什么？',
    content: '引导用户补充咽痛持续天数、是否伴随发热吞咽困难等信息，提供温和生活护理建议及就医指征提示。',
    source: '',
    publishDate: null,
    sortOrder: 1,
    status: 'ENABLED',
    updatedAt: '2026-12-04 09:00:00',
  },
  {
    id: 12,
    tipType: 'QUICK_PROMPT',
    title: '如何看懂血常规检查单里的常见指标？',
    content: '引导结合白细胞、血红蛋白与血小板参考范围做通俗指标解释，提醒异常指标交由就诊医生结合症状判读。',
    source: '',
    publishDate: null,
    sortOrder: 2,
    status: 'ENABLED',
    updatedAt: '2026-12-04 09:00:00',
  },
  {
    id: 13,
    tipType: 'QUICK_PROMPT',
    title: '日常测量家庭血压有哪些规范步骤？',
    content: '汇总测前静息准备、坐姿与袖带佩戴细节，帮助患者获得稳定可靠的血压监测记录。',
    source: '',
    publishDate: null,
    sortOrder: 3,
    status: 'ENABLED',
    updatedAt: '2026-12-04 09:00:00',
  },
];

const tipsList = ref<DailyHealthTip[]>(INITIAL_TIPS.map((item) => ({ ...item })));
const activeTipType = shallowRef<DailyTipType>('DAILY_TIP');

const queryForm = reactive<{
  keyword: string;
  status?: EnableStatus;
}>({
  keyword: '',
  status: undefined,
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

const filteredTips = computed(() => {
  const kw = queryForm.keyword.trim().toLowerCase();
  return tipsList.value
    .filter((item) => {
      const matchType = item.tipType === activeTipType.value;
      const matchKw =
        !kw ||
        item.title.toLowerCase().includes(kw) ||
        item.content.toLowerCase().includes(kw) ||
        item.source.toLowerCase().includes(kw);
      const matchStatus = !queryForm.status || item.status === queryForm.status;
      return matchType && matchKw && matchStatus;
    })
    .sort((a, b) => a.sortOrder - b.sortOrder);
});

const { pagedList, pagination, handleTableChange, resetPage } = useStaticTable(filteredTips);

function handleTabChange(): void {
  resetPage();
}

function handleSearch(): void {
  resetPage();
}

function handleReset(): void {
  queryForm.keyword = '';
  queryForm.status = undefined;
  resetPage();
}

function handleRefresh(): void {
  message.success('已刷新内容列表');
}

function openCreateModal(): void {
  editingItem.value = null;
  modalOpen.value = true;
}

function openEditModal(item: DailyHealthTip): void {
  editingItem.value = item;
  modalOpen.value = true;
}

function handleToggleStatus(item: DailyHealthTip, checked: unknown): void {
  item.status = checked ? 'ENABLED' : 'DISABLED';
  item.updatedAt = dayjs().format('YYYY-MM-DD HH:mm:ss');
  message.success(`已${item.status === 'ENABLED' ? '启用' : '停用'}该条目`);
}

function handleDeleteItem(id: number): void {
  tipsList.value = tipsList.value.filter((item) => item.id !== id);
  message.success('已删除该内容条目');
}

function handleSaveItem(payload: SaveDailyTipForm, editingId: number | null): void {
  const now = dayjs().format('YYYY-MM-DD HH:mm:ss');
  if (editingId !== null) {
    const target = tipsList.value.find((item) => item.id === editingId);
    if (!target) {
      return;
    }
    target.tipType = payload.tipType;
    target.title = payload.title;
    target.content = payload.content;
    target.source = payload.source;
    target.publishDate = payload.publishDate;
    target.sortOrder = payload.sortOrder;
    target.status = payload.status;
    target.updatedAt = now;
    message.success('内容已更新');
    return;
  }

  const nextId = tipsList.value.reduce((maxId, item) => Math.max(maxId, item.id), 0) + 1;
  tipsList.value.unshift({
    id: nextId,
    tipType: payload.tipType,
    title: payload.title,
    content: payload.content,
    source: payload.source,
    publishDate: payload.publishDate,
    sortOrder: payload.sortOrder,
    status: payload.status,
    updatedAt: now,
  });
  activeTipType.value = payload.tipType;
  resetPage();
  message.success('已新增运营内容');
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
        :columns="activeColumns"
        :data-source="pagedList"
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
                <a-button type="link" size="small" danger>删除</a-button>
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
      @save="handleSaveItem"
    />
  </div>
</template>

<style scoped lang="less">
.daily-tip-tabs {
  margin-bottom: 12px;
}
</style>
