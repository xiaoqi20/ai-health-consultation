<script setup lang="ts">
/**
 * 管理员账号管理页（仅 SUPER_ADMIN 可用）：真实联调分页检索、启停切换、角色授权与密码重置
 */
import { computed, onMounted, reactive, ref, shallowRef } from 'vue';
import { message, type TableColumnsType, type TablePaginationConfig } from 'ant-design-vue';
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import { useUserStore } from '/@/store/modules/system/user';
import {
  ADMIN_ACCOUNT_STATUS_OPTIONS,
  ADMIN_ROLE_META,
  ADMIN_ROLE_OPTIONS,
  type AdminAccountStatus,
  type AdminRoleCode,
} from '/@/constants/business/medical-const';
import { adminUserApi, type AdminAccount } from '/@/api/system/admin-user-api';
import AdminUserModal from './components/admin-user-modal.vue';
import ResetPasswordModal from './components/reset-password-modal.vue';

const userStore = useUserStore();

/** 当前登录人是否为超级管理员 */
const isSuperAdmin = computed(() => userStore.isSuperAdmin);
/** 列表加载状态 */
const loading = shallowRef(false);
/** 当前页管理员列表 */
const accountList = ref<AdminAccount[]>([]);
/** 总条数 */
const total = shallowRef(0);
/** 正在切换状态的账号 ID 集合 */
const togglingIds = ref<Set<number>>(new Set());

/** 分页与筛选参数 */
const queryForm = reactive<{
  keyword: string;
  roleCode?: AdminRoleCode;
  status?: AdminAccountStatus;
  pageNum: number;
  pageSize: number;
}>({
  keyword: '',
  roleCode: undefined,
  status: undefined,
  pageNum: 1,
  pageSize: 10,
});

const editModalOpen = shallowRef(false);
const editingAccount = ref<AdminAccount | null>(null);
const resetPwdModalOpen = shallowRef(false);
const resetTargetAccount = ref<AdminAccount | null>(null);

const columns: TableColumnsType<AdminAccount> = [
  { title: '登录账号', dataIndex: 'username', key: 'username', width: 200 },
  { title: '管理员姓名', dataIndex: 'realName', key: 'realName', width: 160 },
  { title: '角色权限', dataIndex: 'roleCode', key: 'roleCode', width: 140 },
  { title: '账号状态', dataIndex: 'status', key: 'status', width: 120, align: 'center' },
  { title: '最近登录时间', dataIndex: 'lastLoginAt', key: 'lastLoginAt', width: 170 },
  { title: '创建时间', dataIndex: 'createdAt', key: 'createdAt', width: 170 },
  { title: '操作', key: 'action', width: 175, fixed: 'right' },
];

/** AntDV 受控分页配置 */
const pagination = computed<TablePaginationConfig>(() => ({
  current: queryForm.pageNum,
  pageSize: queryForm.pageSize,
  total: total.value,
  showSizeChanger: true,
  pageSizeOptions: ['10', '20', '50'],
  showTotal: (t: number) => `共 ${t} 位`,
}));

/**
 * 加载管理员账号分页列表（非超级管理员直接跳过请求）
 */
async function fetchAccounts(): Promise<void> {
  if (!isSuperAdmin.value) {
    return;
  }
  loading.value = true;
  try {
    const pageData = await adminUserApi.pageAccounts({
      keyword: queryForm.keyword,
      roleCode: queryForm.roleCode,
      status: queryForm.status,
      pageNum: queryForm.pageNum,
      pageSize: queryForm.pageSize,
    });
    accountList.value = pageData.list;
    total.value = pageData.total;
    queryForm.pageNum = pageData.pageNum;
  } catch {
    // 错误提示已由 axios 统一处理
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  void fetchAccounts();
});

/**
 * 判断某一行是否为当前登录账号自身
 *
 * @param account 目标账号
 * @returns 是否为当前登录本人
 */
function isSelf(account: AdminAccount): boolean {
  const currentUsername = userStore.admin?.username;
  const currentId = userStore.admin?.adminId;
  return (
    (Boolean(currentUsername) && account.username === currentUsername) ||
    (currentId !== undefined && account.id === currentId)
  );
}

function isToggling(id: number): boolean {
  return togglingIds.value.has(id);
}

function handleSearch(): void {
  queryForm.pageNum = 1;
  void fetchAccounts();
}

function handleReset(): void {
  queryForm.keyword = '';
  queryForm.roleCode = undefined;
  queryForm.status = undefined;
  queryForm.pageNum = 1;
  void fetchAccounts();
}

async function handleRefresh(): Promise<void> {
  await fetchAccounts();
  message.success('已刷新管理员列表');
}

function handleTableChange(pag: TablePaginationConfig): void {
  queryForm.pageNum = pag.current ?? 1;
  queryForm.pageSize = pag.pageSize ?? 10;
  void fetchAccounts();
}

function openCreateModal(): void {
  editingAccount.value = null;
  editModalOpen.value = true;
}

function openEditModal(account: AdminAccount): void {
  editingAccount.value = account;
  editModalOpen.value = true;
}

function openResetPasswordModal(account: AdminAccount): void {
  resetTargetAccount.value = account;
  resetPwdModalOpen.value = true;
}

function getRoleMeta(roleCode: AdminRoleCode) {
  return ADMIN_ROLE_META[roleCode];
}

/**
 * 行内切换指定管理员启停状态（自身禁止禁用）
 *
 * @param account 目标管理员
 * @param checked 目标开关值
 */
async function handleToggleStatus(account: AdminAccount, checked: unknown): Promise<void> {
  if (isSelf(account)) {
    message.warning('禁止禁用当前登录账号自身');
    return;
  }
  if (isToggling(account.id)) {
    return;
  }
  const nextStatus: AdminAccountStatus = checked ? 'ACTIVE' : 'DISABLED';
  const nextSet = new Set(togglingIds.value);
  nextSet.add(account.id);
  togglingIds.value = nextSet;
  try {
    await adminUserApi.updateAccount(account.id, {
      realName: account.realName,
      roleCode: account.roleCode,
      status: nextStatus,
    });
    message.success(`账号「${account.username}」已${nextStatus === 'ACTIVE' ? '启用' : '禁用'}`);
    await fetchAccounts();
  } catch {
    // 错误提示已由 axios 统一处理
  } finally {
    const doneSet = new Set(togglingIds.value);
    doneSet.delete(account.id);
    togglingIds.value = doneSet;
  }
}

/**
 * 新增或编辑弹窗保存成功后刷新列表
 */
async function handleAccountSaved(account: AdminAccount, isEdit: boolean): Promise<void> {
  message.success(isEdit ? `管理员「${account.username}」资料已更新` : `已创建管理员「${account.username}」`);
  if (!isEdit) {
    queryForm.pageNum = 1;
  }
  await fetchAccounts();
}

/**
 * 重置密码成功后提示管理员
 */
function handlePasswordResetDone(account: AdminAccount): void {
  message.success(`已重置账号「${account.username}」登录密码`);
}
</script>

<template>
  <div class="medical-page">
    <a-card v-if="!isSuperAdmin" :bordered="false" class="medical-table-card">
      <a-result
        status="403"
        title="仅超级管理员可访问"
        sub-title="当前登录账号无权查看或维护后台管理员账号，如需开通请联系系统超级管理员。"
      />
    </a-card>

    <template v-else>
      <a-card :bordered="false" class="medical-filter-card">
        <a-form layout="inline" class="medical-filter-form" :model="queryForm">
          <a-form-item label="关键词">
            <a-input
              v-model:value="queryForm.keyword"
              placeholder="登录账号 / 管理员姓名"
              allow-clear
              style="width: 210px"
              @press-enter="handleSearch"
            />
          </a-form-item>
          <a-form-item label="角色">
            <a-select
              v-model:value="queryForm.roleCode"
              :options="ADMIN_ROLE_OPTIONS"
              placeholder="全部角色"
              allow-clear
              style="width: 140px"
            />
          </a-form-item>
          <a-form-item label="状态">
            <a-select
              v-model:value="queryForm.status"
              :options="ADMIN_ACCOUNT_STATUS_OPTIONS"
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
        <div class="smart-table-btn-block">
          <div class="smart-table-operate-block">
            <a-button type="primary" @click="openCreateModal">
              <template #icon><PlusOutlined /></template>
              新增管理员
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
          :data-source="accountList"
          :pagination="pagination"
          :scroll="{ x: 1080 }"
          @change="handleTableChange"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'username'">
              <a-space :size="6">
                <span class="medical-cell-title">{{ record.username }}</span>
                <a-tag v-if="isSelf(record)" color="default" class="self-tag">当前</a-tag>
              </a-space>
            </template>

            <template v-else-if="column.key === 'roleCode'">
              <a-tag :color="getRoleMeta(record.roleCode).color">
                {{ getRoleMeta(record.roleCode).label }}
              </a-tag>
            </template>

            <template v-else-if="column.key === 'status'">
              <a-tooltip :title="isSelf(record) ? '当前登录账号不可禁用自身' : ''">
                <a-switch
                  :checked="record.status === 'ACTIVE'"
                  :disabled="isSelf(record)"
                  :loading="isToggling(record.id)"
                  checked-children="启用"
                  un-checked-children="禁用"
                  @change="(val: unknown) => handleToggleStatus(record, val)"
                />
              </a-tooltip>
            </template>

            <template v-else-if="column.key === 'lastLoginAt'">
              <span class="tabular-nums">{{ record.lastLoginAt || '尚未登录' }}</span>
            </template>

            <template v-else-if="column.key === 'createdAt'">
              <span class="tabular-nums">{{ record.createdAt }}</span>
            </template>

            <template v-else-if="column.key === 'action'">
              <div class="smart-table-operate">
                <a-button type="link" size="small" @click="openEditModal(record)">编辑</a-button>
                <a-divider type="vertical" />
                <a-button type="link" size="small" @click="openResetPasswordModal(record)">重置密码</a-button>
              </div>
            </template>
          </template>
        </a-table>
      </a-card>

      <AdminUserModal
        v-model:open="editModalOpen"
        :editing-account="editingAccount"
        :is-self-account="Boolean(editingAccount && isSelf(editingAccount))"
        @saved="handleAccountSaved"
      />

      <ResetPasswordModal
        v-model:open="resetPwdModalOpen"
        :target-account="resetTargetAccount"
        @confirmed="handlePasswordResetDone"
      />
    </template>
  </div>
</template>

<style scoped lang="less">
.self-tag {
  margin-inline-end: 0;
  font-size: 11px;
  line-height: 16px;
  padding: 0 5px;
}
</style>
