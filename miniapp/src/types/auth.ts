import type { UserProfileVO } from './user'

/** 发送短信验证码入参 */
export interface SendSmsRequest {
  phone: string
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

/** 登录成功回执 */
export interface LoginResponse {
  token: string
  expiresIn: number
  isNewUser: boolean
  user: UserProfileVO
}

/** 合规协议摘要视图（对齐后端 AgreementInfoVO） */
export interface AgreementInfoVO {
  type: 'TERMS' | 'PRIVACY' | 'CHILDREN_PRIVACY' | string
  version: string
  title: string
  summary: string
}
