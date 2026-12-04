/**
 * 管理员认证接口（/api/admin/auth/**）
 */
import { getRequest, postRequest, putRequest } from '/@/lib/axios';

/**
 * 管理员基础信息
 */
export interface AdminProfile {
  /** 管理员主键 ID */
  adminId: number;
  /** 登录账号 */
  username: string;
  /** 管理员姓名 */
  realName: string;
  /** 角色编码：SUPER_ADMIN / CONTENT_ADMIN */
  roleCode: string;
  /** 账号状态：ACTIVE 正常 / DISABLED 禁用 */
  status: string;
  /** 最近一次登录时间 */
  lastLoginAt: string | null;
}

/**
 * 管理员登录入参
 */
export interface AdminLoginParams {
  /** 登录账号 */
  username: string;
  /** 登录密码（由后端 BCrypt 校验） */
  password: string;
}

/**
 * 管理员登录返回结果
 */
export interface AdminLoginResult {
  /** JWT 令牌 */
  token: string;
  /** 令牌有效秒数 */
  expiresIn: number;
  /** 当前管理员信息 */
  admin: AdminProfile;
}

/**
 * 修改当前管理员资料入参
 */
export interface UpdateAdminProfileParams {
  /** 管理员真实姓名 */
  realName: string;
}

/**
 * 修改当前管理员密码入参
 */
export interface ChangeAdminPasswordParams {
  /** 原登录密码 */
  oldPassword: string;
  /** 新登录密码 */
  newPassword: string;
}

export const loginApi = {
  /**
   * 管理员账号密码登录
   *
   * @param params 账号与密码
   * @returns 令牌与管理员信息
   */
  login(params: AdminLoginParams): Promise<AdminLoginResult> {
    return postRequest<AdminLoginResult>('/admin/auth/login', params);
  },

  /**
   * 退出登录（后端把当前令牌加入黑名单）
   */
  logout(): Promise<null> {
    return postRequest<null>('/admin/auth/logout');
  },

  /**
   * 获取当前登录管理员信息
   *
   * @returns 当前管理员信息
   */
  getCurrentAdmin(): Promise<AdminProfile> {
    return getRequest<AdminProfile>('/admin/auth/me');
  },

  /**
   * 修改当前登录管理员姓名
   *
   * @param params 资料修改入参
   * @returns 更新后的管理员信息
   */
  updateProfile(params: UpdateAdminProfileParams): Promise<AdminProfile> {
    return putRequest<AdminProfile>('/admin/auth/profile', params);
  },

  /**
   * 修改当前登录管理员登录密码
   *
   * @param params 原密码与新密码
   */
  changePassword(params: ChangeAdminPasswordParams): Promise<null> {
    return putRequest<null>('/admin/auth/password', params);
  },
};
