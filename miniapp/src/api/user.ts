import type { UpdateUserProfileRequest, UserProfileVO } from '@/types/user'
import { request, uploadFile } from '@/utils/http'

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

/** 上传并更新用户头像（阿里云 OSS） */
export function uploadUserAvatar(filePath: string): Promise<UserProfileVO> {
  return uploadFile<UserProfileVO>({
    url: '/api/app/user/avatar',
    filePath,
    name: 'file',
    showLoading: true,
  })
}
