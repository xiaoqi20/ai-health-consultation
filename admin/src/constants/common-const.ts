/**
 * 管理端通用常量
 */

/** 登录页路径 */
export const PAGE_PATH_LOGIN = '/login';

/** 工作台首页路径 */
export const HOME_PAGE_PATH = '/home';

/** 404 页面路径 */
export const PAGE_PATH_404 = '/404';

/** 默认分页页码 */
export const PAGE_SIZE = 10;

/** 后台角色编码与中文名称映射 */
export const ROLE_CODE_LABEL: Record<string, string> = {
  SUPER_ADMIN: '超级管理员',
  CONTENT_ADMIN: '内容管理员',
};
