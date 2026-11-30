import type { UpdateUserProfileRequest, UserProfileVO } from '@/types/user'
import { request } from '@/utils/http'

/** 获取当前登录用户资料 */
export function getCurrentUser(): Promise<UserProfileVO> {
  return request<UserProfileVO>({
    url: '/api/app/user/me',
    method: 'GET',
  })
}

/** 更新个人头像或昵称 */
export function updateUserProfile(payload: UpdateUserProfileRequest): Promise<UserProfileVO> {
  return request<UserProfileVO, UpdateUserProfileRequest>({
    url: '/api/app/user/me',
    method: 'PUT',
    data: payload,
  })
}
