/**
 * 登录密码前端校验工具（与后端 PasswordValidator 规则保持完全一致）
 *
 * @param password 待校验密码文本
 * @returns 不合法时返回中文提示信息，合法返回空字符串
 */
export function validateLoginPassword(password: string): string {
  if (!password || password.length < 8 || password.length > 20) {
    return '密码长度需为 8~20 位，且同时包含英文字母和数字，不能包含空格'
  }
  if (/\s/.test(password)) {
    return '密码长度需为 8~20 位，且同时包含英文字母和数字，不能包含空格'
  }
  if (!/[A-Za-z]/.test(password) || !/\d/.test(password)) {
    return '密码长度需为 8~20 位，且同时包含英文字母和数字，不能包含空格'
  }
  return ''
}
