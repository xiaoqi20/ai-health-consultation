import type {
  AgreementInfoVO,
  LoginResponse,
  PasswordLoginRequest,
  RegisterRequest,
  ResetPasswordRequest,
  SendSmsRequest,
  SendSmsResponse,
  SmsLoginRequest,
  VerifyResetPasswordRequest,
  VerifyResetPasswordResponse,
  WechatBindLoginRequest,
  WechatLoginRequest,
  WechatLoginResponse,
} from '@/types/auth'
import { request } from '@/utils/http'

/** 获取合规协议摘要 */
export function getAgreements(): Promise<AgreementInfoVO[]> {
  return request<AgreementInfoVO[]>({
    url: '/api/app/auth/agreements',
    method: 'GET',
    hideErrorToast: true,
  })
}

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

/** 手机号注册（带密码） */
export function registerByPhone(payload: RegisterRequest): Promise<LoginResponse> {
  return request<LoginResponse, RegisterRequest>({
    url: '/api/app/auth/register',
    method: 'POST',
    data: payload,
  })
}

/** 手机号与密码登录 */
export function loginByPassword(payload: PasswordLoginRequest): Promise<LoginResponse> {
  return request<LoginResponse, PasswordLoginRequest>({
    url: '/api/app/auth/login/password',
    method: 'POST',
    data: payload,
  })
}

/** 忘记密码第一步：校验短信验证码 */
export function verifyResetPasswordCode(payload: VerifyResetPasswordRequest): Promise<VerifyResetPasswordResponse> {
  return request<VerifyResetPasswordResponse, VerifyResetPasswordRequest>({
    url: '/api/app/auth/password/reset/verify',
    method: 'POST',
    data: payload,
  })
}

/** 忘记密码第二步：提交重置新密码 */
export function resetPassword(payload: ResetPasswordRequest): Promise<null> {
  return request<null, ResetPasswordRequest>({
    url: '/api/app/auth/password/reset',
    method: 'POST',
    data: payload,
  })
}

/** 微信小程序快捷登录 */
export function loginByWechat(payload: WechatLoginRequest): Promise<WechatLoginResponse> {
  return request<WechatLoginResponse, WechatLoginRequest>({
    url: '/api/app/auth/login/wechat',
    method: 'POST',
    data: payload,
  })
}

/** 微信首次登录绑定手机号 */
export function bindPhoneAndLoginByWechat(payload: WechatBindLoginRequest): Promise<LoginResponse> {
  return request<LoginResponse, WechatBindLoginRequest>({
    url: '/api/app/auth/login/wechat/bind',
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
