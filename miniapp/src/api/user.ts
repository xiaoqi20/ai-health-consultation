import type { SendSmsResponse, UpdatePasswordRequest, WechatBindRequest } from '@/types/auth'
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

/** 为当前登录账号发送设置或修改密码短信验证码 */
export function sendChangePasswordSms(): Promise<SendSmsResponse> {
  return request<SendSmsResponse>({
    url: '/api/app/user/password/sms/send',
    method: 'POST',
  })
}

/** 设置或修改登录密码 */
export function updateUserPassword(payload: UpdatePasswordRequest): Promise<null> {
  return request<null, UpdatePasswordRequest>({
    url: '/api/app/user/password',
    method: 'PUT',
    data: payload,
  })
}

/** 已登录账号绑定微信 */
export function bindCurrentUserWechat(payload: WechatBindRequest): Promise<UserProfileVO> {
  return request<UserProfileVO, WechatBindRequest>({
    url: '/api/app/user/wechat/bind',
    method: 'POST',
    data: payload,
  })
}

/** 已登录账号解绑微信 */
export function unbindCurrentUserWechat(): Promise<UserProfileVO> {
  return request<UserProfileVO>({
    url: '/api/app/user/wechat/bind',
    method: 'DELETE',
  })
}
