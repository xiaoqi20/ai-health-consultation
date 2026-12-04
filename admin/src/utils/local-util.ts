/**
 * localStorage 相关操作
 */

/**
 * 写入本地存储
 *
 * @param key 存储键
 * @param value 存储值
 */
export function localSave(key: string, value: string): void {
  localStorage.setItem(key, value);
}

/**
 * 读取本地存储
 *
 * @param key 存储键
 * @returns 存储值，不存在时返回空字符串
 */
export function localRead(key: string): string {
  return localStorage.getItem(key) || '';
}

/**
 * 删除本地存储中的指定键
 *
 * @param key 存储键
 */
export function localRemove(key: string): void {
  localStorage.removeItem(key);
}
