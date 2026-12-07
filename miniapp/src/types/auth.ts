import type { UserProfileVO } from './user'

/** 短信验证码业务场景 */
export type SmsScene = 'LOGIN' | 'REGISTER' | 'RESET_PASSWORD' | 'CHANGE_PASSWORD' | 'WECHAT_BIND'

/** 发送短信验证码入参 */
export interface SendSmsRequest {
  phone: string
  /** 业务场景（默认 LOGIN） */
  scene?: SmsScene
}

/** 发送短信验证码回执 */
export interface SendSmsResponse {
  expireSeconds: number
  cooldownSeconds: number
  /** 仅本地开发 Mock 阶段返回的辅助演示验证码 */
  mockCode?: string
}

/** 手机号验证码登录入参 */
export interface SmsLoginRequest {
  phone: string
  code: string
  agreedTerms: boolean
  termsVersion: string
}

/** 手机号注册（带密码）入参 */
export interface RegisterRequest {
  phone: string
  code: string
  password: string
  agreedTerms: boolean
  termsVersion: string
}

/** 手机号密码登录入参 */
export interface PasswordLoginRequest {
  phone: string
  password: string
  agreedTerms: boolean
  termsVersion: string
}

/** 忘记密码校验验证码入参 */
export interface VerifyResetPasswordRequest {
  phone: string
  code: string
}

/** 忘记密码校验验证码回执 */
export interface VerifyResetPasswordResponse {
  resetTicket: string
  expiresIn: number
}

/** 忘记密码重置密码入参 */
export interface ResetPasswordRequest {
  phone: string
  resetTicket: string
  newPassword: string
}

/** 微信小程序快捷登录入参 */
export interface WechatLoginRequest {
  code: string
  agreedTerms: boolean
  termsVersion: string
}

/** 登录成功回执 */
export interface LoginResponse {
  token: string
  expiresIn: number
  isNewUser: boolean
  user: UserProfileVO
}

/** 微信小程序快捷登录回执 */
export interface WechatLoginResponse {
  needBindPhone: boolean
  bindTicket?: string
  loginData?: LoginResponse
}

/** 微信首次登录绑定手机号入参 */
export interface WechatBindLoginRequest {
  bindTicket: string
  phone: string
  code: string
  agreedTerms: boolean
  termsVersion: string
}

/** 设置或修改登录密码方式 */
export type UpdatePasswordMode = 'SET_BY_SMS' | 'CHANGE_BY_OLD' | 'CHANGE_BY_SMS'

/** 设置或修改登录密码入参 */
export interface UpdatePasswordRequest {
  mode: UpdatePasswordMode
  oldPassword?: string
  smsCode?: string
  newPassword: string
}

/** 已登录绑定微信入参 */
export interface WechatBindRequest {
  code: string
}

/** 合规协议摘要视图（对齐后端 AgreementInfoVO） */
export interface AgreementInfoVO {
  type: 'TERMS' | 'PRIVACY' | 'CHILDREN_PRIVACY' | string
  version: string
  title: string
  summary: string
}
