<script setup lang="ts">
/**
 * 管理员账号管理页：角色配置、状态启停控制（禁止禁用自身）与密码重置
 */
import { computed, reactive, ref, shallowRef } from 'vue';
import dayjs from 'dayjs';
import { message, type TableColumnsType } from 'ant-design-vue';
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue';
import TableOperator from '/@/components/support/table-operator/index.vue';
import { useStaticTable } from '/@/composables/useStaticTable';
import { useUserStore } from '/@/store/modules/system/user';
import {
  ADMIN_ACCOUNT_STATUS_OPTIONS,
  ADMIN_ROLE_META,
  ADMIN_ROLE_OPTIONS,
  type AdminAccountStatus,
  type AdminRoleCode,
} from '/@/constants/business/medical-const';
import type {
  AdminAccount,
  CreateAdminAccountForm,
  UpdateAdminAccountForm,
} from '/@/api/system/admin-user-api';
import AdminUserModal from './components/admin-user-modal.vue';
import ResetPasswordModal from './components/reset-password-modal.vue';

const userStore = useUserStore();

const INITIAL_ACCOUNTS: AdminAccount[] = [
  {
    id: 1,
    username: 'admin',
    realName: '超级管理员',
    roleCode: 'SUPER_ADMIN',
    status: 'ACTIVE',
    lastLoginAt: '2026-12-04 18:28:39',
    createdAt: '2026-12-01 00:00:00',
  },
  {
    id: 2,
    username: 'content_admin',
    realName: '医学内容运营',
    roleCode: 'CONTENT_ADMIN',
    status: 'ACTIVE',
    lastLoginAt: '2026-12-04 10:15:22',
    createdAt: '2026-12-01 09:00:00',
  },
  {
    id: 3,
    username: 'reviewer_li',
    realName: '李审校员',
    roleCode: 'CONTENT_ADMIN',
    status: 'DISABLED',
    lastLoginAt: null,
    createdAt: '2026-12-02 14:30:00',
  },
];

const accountList = ref<AdminAccount[]>(INITIAL_ACCOUNTS.map((item) => ({ ...item })));

const queryForm = reactive<{
  keyword: string;
  roleCode?: AdminRoleCode;
  status?: AdminAccountStatus;
}>({
  keyword: '',
  roleCode: undefined,
  status: undefined,
});

const editModalOpen = shallowRef(false);
const editingAccount = ref<AdminAccount | null>(null);
const resetPwdModalOpen = shallowRef(false);
const resetTargetAccount = ref<AdminAccount | null>(null);

const isSuperAdmin = computed(() => (userStore.admin?.roleCode ?? 'SUPER_ADMIN') === 'SUPER_ADMIN');

const columns: TableColumnsType<AdminAccount> = [
  { title: '登录账号', dataIndex: 'username', key: 'username', width: 200 },
  { title: '管理员姓名', dataIndex: 'realName', key: 'realName', width: 160 },
  { title: '角色权限', dataIndex: 'roleCode', key: 'roleCode', width: 140 },
  { title: '账号状态', dataIndex: 'status', key: 'status', width: 120, align: 'center' },
  { title: '最近登录时间', dataIndex: 'lastLoginAt', key: 'lastLoginAt', width: 170 },
  { title: '创建时间', dataIndex: 'createdAt', key: 'createdAt', width: 170 },
  { title: '操作', key: 'action', width: 175, fixed: 'right' },
];

const filteredAccounts = computed(() => {
  const kw = queryForm.keyword.trim().toLowerCase();
  return accountList.value.filter((item) => {
    const matchKw =
      !kw || item.username.toLowerCase().includes(kw) || item.realName.toLowerCase().includes(kw);
    const matchRole = !queryForm.roleCode || item.roleCode === queryForm.roleCode;
    const matchStatus = !queryForm.status || item.status === queryForm.status;
    return matchKw && matchRole && matchStatus;
  });
});

const { pagedList, pagination, handleTableChange, resetPage } = useStaticTable(filteredAccounts);

/**
 * 判断某一行是否为当前登录账号自身
 */
function isSelf(account: AdminAccount): boolean {
  const currentUsername = userStore.admin?.username ?? 'admin';
  const currentId = userStore.admin?.adminId;
  return account.username === currentUsername || (currentId !== undefined && account.id === currentId);
}

function handleSearch(): void {
  resetPage();
}

function handleReset(): void {
  queryForm.keyword = '';
  queryForm.roleCode = undefined;
  queryForm.status = undefined;
  resetPage();
}

function handleRefresh(): void {
  message.success('已刷新管理员列表');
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

function handleToggleStatus(account: AdminAccount, checked: unknown): void {
  if (isSelf(account)) {
    message.warning('禁止禁用当前登录账号自身');
    return;
  }
  account.status = checked ? 'ACTIVE' : 'DISABLED';
  message.success(`账号「${account.username}」已${account.status === 'ACTIVE' ? '启用' : '禁用'}`);
}

function handleCreateAccount(payload: CreateAdminAccountForm): void {
  const duplicated = accountList.value.some((item) => item.username === payload.username);
  if (duplicated) {
    message.warning(`登录账号 ${payload.username} 已存在`);
    return;
  }
  const nextId = accountList.value.reduce((maxId, item) => Math.max(maxId, item.id), 0) + 1;
  accountList.value.unshift({
    id: nextId,
    username: payload.username,
    realName: payload.realName,
    roleCode: payload.roleCode,
    status: payload.status,
    lastLoginAt: null,
    createdAt: dayjs().format('YYYY-MM-DD HH:mm:ss'),
  });
  resetPage();
  message.success(`已创建管理员「${payload.username}」`);
}

function handleUpdateAccount(id: number, payload: UpdateAdminAccountForm): void {
  const target = accountList.value.find((item) => item.id === id);
  if (!target) {
    return;
  }
  target.realName = payload.realName;
  target.roleCode = payload.roleCode;
  target.status = payload.status;
  message.success('管理员资料已更新');
}

function handleConfirmResetPassword(id: number, _newPassword: string): void {
  const target = accountList.value.find((item) => item.id === id);
  if (!target) {
    return;
  }
  message.success(`已重置账号「${target.username}」登录密码`);
}
</script>

<template>
  <div class="medical-page">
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
          <a-button type="primary" :disabled="!isSuperAdmin" @click="openCreateModal">
            <template #icon><PlusOutlined /></template>
            新增管理员
          </a-button>
          <span v-if="!isSuperAdmin" class="role-hint">仅超级管理员可维护后台账号</span>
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
                :disabled="isSelf(record) || !isSuperAdmin"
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
              <a-button type="link" size="small" :disabled="!isSuperAdmin" @click="openEditModal(record)">
                编辑
              </a-button>
              <a-divider type="vertical" />
              <a-button type="link" size="small" :disabled="!isSuperAdmin" @click="openResetPasswordModal(record)">
                重置密码
              </a-button>
            </div>
          </template>
        </template>
      </a-table>
    </a-card>

    <AdminUserModal
      v-model:open="editModalOpen"
      :editing-account="editingAccount"
      :is-self-account="Boolean(editingAccount && isSelf(editingAccount))"
      @create="handleCreateAccount"
      @update="handleUpdateAccount"
    />

    <ResetPasswordModal
      v-model:open="resetPwdModalOpen"
      :target-account="resetTargetAccount"
      @confirm="handleConfirmResetPassword"
    />
  </div>
</template>

<style scoped lang="less">
.role-hint {
  font-size: 13px;
  color: #86909c;
}

.self-tag {
  margin-inline-end: 0;
  font-size: 11px;
  line-height: 16px;
  padding: 0 5px;
}
</style>
