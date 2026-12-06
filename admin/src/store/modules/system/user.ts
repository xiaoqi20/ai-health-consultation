/**
 * 管理端登录态与当前管理员信息
 */
import { defineStore } from 'pinia';
import { computed, ref } from 'vue';
import LocalStorageKeyConst from '/@/constants/local-storage-key-const';
import { ROLE_CODE_LABEL } from '/@/constants/common-const';
import { localRead, localRemove, localSave } from '/@/utils/local-util';
import type { AdminProfile } from '/@/api/system/login-api';

/**
 * 从本地存储恢复管理员信息
 *
 * @returns 管理员信息，未登录或解析失败返回 null
 */
function readStoredAdmin(): AdminProfile | null {
  const raw = localRead(LocalStorageKeyConst.USER_INFO);
  if (!raw) {
    return null;
  }
  try {
    return JSON.parse(raw) as AdminProfile;
  } catch {
    return null;
  }
}

export const useUserStore = defineStore('userStore', () => {
  /** 登录令牌 */
  const token = ref(localRead(LocalStorageKeyConst.USER_TOKEN));
  /** 当前登录管理员信息 */
  const admin = ref<AdminProfile | null>(readStoredAdmin());

  /** 当前令牌（供上传组件等模块直接读取） */
  const getToken = computed(() => token.value || localRead(LocalStorageKeyConst.USER_TOKEN));
  /** 是否已登录 */
  const isLogin = computed(() => Boolean(getToken.value));
  /** 当前管理员角色中文名 */
  const roleLabel = computed(() => ROLE_CODE_LABEL[admin.value?.roleCode ?? ''] ?? '管理员');
  /** 当前登录账号是否为超级管理员 */
  const isSuperAdmin = computed(() => admin.value?.roleCode === 'SUPER_ADMIN');

  /**
   * 写入登录成功后的令牌与管理员信息
   *
   * @param loginToken 登录令牌
   * @param profile 管理员信息
   */
  function setLoginInfo(loginToken: string, profile: AdminProfile): void {
    token.value = loginToken;
    admin.value = profile;
    localSave(LocalStorageKeyConst.USER_TOKEN, loginToken);
    localSave(LocalStorageKeyConst.USER_INFO, JSON.stringify(profile));
  }

  /**
   * 刷新当前管理员信息
   *
   * @param profile 管理员信息
   */
  function setAdminInfo(profile: AdminProfile): void {
    admin.value = profile;
    localSave(LocalStorageKeyConst.USER_INFO, JSON.stringify(profile));
  }

  /**
   * 清空当前登录态
   */
  function logout(): void {
    token.value = '';
    admin.value = null;
    localRemove(LocalStorageKeyConst.USER_TOKEN);
    localRemove(LocalStorageKeyConst.USER_INFO);
  }

  return { token, admin, getToken, isLogin, roleLabel, isSuperAdmin, setLoginInfo, setAdminInfo, logout };
});
