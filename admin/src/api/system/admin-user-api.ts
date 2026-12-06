/**
 * 后台管理员账号契约模型与接口封装（/api/admin/accounts/**，仅超级管理员可用）
 */
import { getRequest, postRequest, putRequest } from '/@/lib/axios';
import type { PageParamModel } from '/@/api/base-model/page-param-model';
import type { PageResultModel } from '/@/api/base-model/page-result-model';
import type { AdminAccountStatus, AdminRoleCode } from '/@/constants/business/medical-const';

/** 后台管理员列表项视图模型 */
export interface AdminAccount {
  /** 管理员 ID */
  id: number;
  /** 登录账号 */
  username: string;
  /** 管理员姓名 */
  realName: string;
  /** 角色编码 */
  roleCode: AdminRoleCode;
  /** 账号状态 */
  status: AdminAccountStatus;
  /** 最近登录时间 */
  lastLoginAt: string | null;
  /** 创建时间 */
  createdAt: string;
}

/** 分页查询管理员账号参数 */
export interface AdminAccountPageQuery extends PageParamModel {
  /** 关键词（登录账号 / 管理员姓名） */
  keyword?: string;
  /** 角色编码 */
  roleCode?: AdminRoleCode;
  /** 账号状态 */
  status?: AdminAccountStatus;
}

/** 新增管理员表单载荷 */
export interface CreateAdminAccountForm {
  /** 登录账号 */
  username: string;
  /** 初始密码 */
  password: string;
  /** 管理员姓名 */
  realName: string;
  /** 角色编码 */
  roleCode: AdminRoleCode;
  /** 初始状态 */
  status: AdminAccountStatus;
}

/** 编辑管理员表单载荷 */
export interface UpdateAdminAccountForm {
  /** 管理员姓名 */
  realName: string;
  /** 角色编码 */
  roleCode: AdminRoleCode;
  /** 账号状态 */
  status: AdminAccountStatus;
}

/** 重置管理员密码载荷 */
export interface ResetAdminPasswordForm {
  /** 新登录密码 */
  newPassword: string;
}

/**
 * 清理管理员账号查询中的空白筛选字段
 *
 * @param query 分页与筛选条件
 * @returns 规范化后的查询参数对象
 */
function buildQueryParams(query: AdminAccountPageQuery): Record<string, unknown> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
  };
  const trimmedKeyword = query.keyword?.trim();
  if (trimmedKeyword) {
    params.keyword = trimmedKeyword;
  }
  if (query.roleCode) {
    params.roleCode = query.roleCode;
  }
  if (query.status) {
    params.status = query.status;
  }
  return params;
}

export const adminUserApi = {
  /**
   * 分页查询后台管理员账号列表
   *
   * @param query 查询与分页参数
   * @returns 管理员账号分页结果
   */
  pageAccounts(query: AdminAccountPageQuery): Promise<PageResultModel<AdminAccount>> {
    return getRequest<PageResultModel<AdminAccount>>('/admin/accounts', buildQueryParams(query));
  },

  /**
   * 新增后台管理员账号
   *
   * @param payload 新增管理员载荷
   * @returns 新建后的管理员视图
   */
  createAccount(payload: CreateAdminAccountForm): Promise<AdminAccount> {
    return postRequest<AdminAccount>('/admin/accounts', payload);
  },

  /**
   * 修改指定管理员的姓名、角色与状态
   *
   * @param id 目标管理员主键 ID
   * @param payload 修改载荷
   * @returns 更新后的管理员视图
   */
  updateAccount(id: number, payload: UpdateAdminAccountForm): Promise<AdminAccount> {
    return putRequest<AdminAccount>(`/admin/accounts/${id}`, payload);
  },

  /**
   * 重置指定管理员登录密码
   *
   * @param id 目标管理员主键 ID
   * @param payload 新密码载荷
   * @returns 空响应
   */
  resetPassword(id: number, payload: ResetAdminPasswordForm): Promise<null> {
    return putRequest<null>(`/admin/accounts/${id}/password`, payload);
  },
};
