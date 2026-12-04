/**
 * 本地存储 key 集合（沿用 smart_admin_ 前缀）
 */
const KEY_PREFIX = 'smart_admin_';

export default {
  /** 登录令牌 */
  USER_TOKEN: KEY_PREFIX + 'user_token',
  /** 当前管理员信息 */
  USER_INFO: KEY_PREFIX + 'user_info',
  /** 侧边栏明暗主题偏好：light | dark */
  SIDEBAR_THEME: KEY_PREFIX + 'sidebar_theme',
  /** 登录页记住的管理员账号（仅记用户名，严禁存储密码） */
  REMEMBER_USERNAME: KEY_PREFIX + 'remember_username',
};
