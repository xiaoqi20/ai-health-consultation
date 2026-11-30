import type { LoginResponse, SendSmsRequest, SendSmsResponse, SmsLoginRequest } from '@/types/auth'
import { request } from '@/utils/http'

/** 发送短信验证码 */
export function sendSmsCode(payload: SendSmsRequest): Promise<SendSmsResponse> {
  return request<SendSmsResponse, SendSmsRequest>({
    url: '/api/app/auth/sms/send',
    method: 'POST',
    data: payload,
  })
}

/** 手机号短信验证码登录 */
export function loginBySms(payload: SmsLoginRequest): Promise<LoginResponse> {
  return request<LoginResponse, SmsLoginRequest>({
    url: '/api/app/auth/login/sms',
    method: 'POST',
    data: payload,
  })
}

/** 安全退出当前账户 */
export function logout(): Promise<null> {
  return request<null>({
    url: '/api/app/auth/logout',
    method: 'POST',
  })
}
