/**
 * 后台管理员账号契约模型定义
 */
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
