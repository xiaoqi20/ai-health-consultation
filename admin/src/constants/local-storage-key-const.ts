/**
 * 本地存储 key 集合（沿用 smart_admin_ 前缀）
 */
const KEY_PREFIX = 'smart_admin_';

export default {
  /** 登录令牌 */
  USER_TOKEN: KEY_PREFIX + 'user_token',
  /** 当前管理员信息 */
  USER_INFO: KEY_PREFIX + 'user_info',
};
