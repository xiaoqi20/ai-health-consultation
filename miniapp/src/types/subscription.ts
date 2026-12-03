/** 模拟支付渠道编码 */
export type SubscriptionPayChannel = 'MOCK_WECHAT' | 'MOCK_ALIPAY' | 'MOCK_BANK' | 'MOCK_PAY'

/** 积分流水筛选方向参数 */
export type PointsLedgerDirection = 'ALL' | 'GRANT' | 'CONSUME'

/** 订阅会员方案视图（对应 SubscriptionPlanVO） */
export interface SubscriptionPlanVO {
  /** 方案主键 ID */
  id: number
  /** 方案唯一编码 */
  planCode: string
  /** 方案展示名称 */
  planName: string
  /** 当前优惠售价（元） */
  priceAmount: number
  /** 划线原价（元） */
  originPriceAmount: number
  /** 单期有效天数（月度 30 天） */
  durationDays: number
  /** 每月赠送积分数量（统一 300 积分） */
  monthlyPointsGrant: number
  /** 是否连续订阅方案 */
  autoRenew: boolean
  /** 会员权益文案列表 */
  benefits: string[]
  /** 促销角标文案 */
  promoTag: string
}

/** 用户订阅订单记录视图（对应 UserSubscriptionVO） */
export interface UserSubscriptionVO {
  /** 订阅记录主键 ID */
  id: number
  /** 业务唯一订阅单号 */
  subNo: string
  /** 关联订阅方案主键 ID */
  planId: number
  /** 订阅方案编码 */
  planCode: string
  /** 订阅方案名称 */
  planName: string
  /** 实付金额（元） */
  payAmount: number
  /** 支付渠道编码 */
  payChannel: SubscriptionPayChannel
  /** 支付渠道中文标签 */
  payChannelLabel: string
  /** 支付状态编码 */
  payStatus: string
  /** 会员权益状态编码 */
  status: 'ACTIVE' | 'EXPIRED' | 'CANCELLED' | string
  /** 会员权益状态中文标签 */
  statusLabel: string
  /** 权益生效起始时间 */
  startAt: string
  /** 权益到期时间 */
  expireAt: string
  /** 支付确认时间 */
  paidAt: string
  /** 订单创建时间 */
  createdAt: string
}

/** 会员订阅总览视图（对应 SubscriptionOverviewVO） */
export interface SubscriptionOverviewVO {
  /** 当前会员状态编码 */
  memberStatus: 'FREE' | 'VIP'
  /** 当前是否存在未过期的有效会员权益 */
  isVipActive: boolean
  /** 当前会员到期时间（未开通或已过期时为 null） */
  memberExpireAt: string | null
  /** 当前可用积分余额 */
  pointsBalance: number
  /** 开通账号脱敏展示文案 */
  accountDisplay: string
  /** 最近一条未过期的有效订阅订单 */
  activeSubscription: UserSubscriptionVO | null
  /** 可开通的订阅方案列表 */
  plans: SubscriptionPlanVO[]
  /** 自动续费与取消规则说明 */
  renewNotice: string
  /** 本地模拟支付说明 */
  mockPayNotice: string
  /** 会员服务与自动续费协议摘要 */
  agreementSummary: string
}

/** 创建订阅订单请求参数（对应 CreateSubscriptionOrderDTO） */
export interface CreateSubscriptionOrderRequest {
  /** 所选订阅方案编码 */
  planCode: string
  /** 所选支付方式编码 */
  payChannel: SubscriptionPayChannel
  /** 是否已阅读并同意会员服务与自动续费协议 */
  agreedTerms: boolean
  /** 防重复提交唯一请求标识 */
  clientRequestId: string
}

/** 订阅支付开通结果视图（对应 SubscriptionOrderResultVO） */
export interface SubscriptionOrderResultVO {
  /** 本次开通或幂等命中的订阅订单详情 */
  subscription: UserSubscriptionVO
  /** 本次同步发放的积分数（300 积分） */
  grantedPoints: number
  /** 最新可用积分余额 */
  pointsBalance: number
  /** 最新会员状态 */
  memberStatus: 'FREE' | 'VIP'
  /** 最新会员到期时间 */
  memberExpireAt: string
  /** 是否命中防重复提交幂等保护 */
  idempotentHit: boolean
}

/** 恢复购买核验结果视图（对应 RestoreSubscriptionResultVO） */
export interface RestoreSubscriptionResultVO {
  /** 是否核验并恢复有效会员状态 */
  restored: boolean
  /** 向用户展示的核验说明文案 */
  message: string
  /** 核验同步后的最新会员状态 */
  memberStatus: 'FREE' | 'VIP'
  /** 核验同步后的最新到期时间 */
  memberExpireAt: string | null
  /** 当前可用积分余额 */
  pointsBalance: number
  /** 核验到的最新有效订阅记录 */
  activeSubscription: UserSubscriptionVO | null
}

/** 用户积分汇总与权益视图（对应 PointsSummaryVO） */
export interface PointsSummaryVO {
  /** 当前可用积分余额 */
  pointsBalance: number
  /** 历史累计发放积分数 */
  totalGranted: number
  /** 历史累计消耗积分数 */
  totalConsumed: number
  /** 当前会员状态 */
  memberStatus: 'FREE' | 'VIP'
  /** 当前会员到期时间 */
  memberExpireAt: string | null
  /** 连续包月订阅每月赠送积分标准（300 积分） */
  monthlyGrantPoints: number
  /** 积分获取与消耗规则说明 */
  rulesNotice: string
}

/** 单条权威积分流水明细视图（对应 PointsLedgerItemVO） */
export interface PointsLedgerItemVO {
  /** 流水主键 ID */
  id: number
  /** 积分变动类型编码 */
  changeType: string
  /** 积分变动类型中文标签 */
  changeTypeLabel: string
  /** 本次变动积分值（发放为正数，扣减为负数） */
  pointsDelta: number
  /** 本次变动后的结余积分 */
  balanceAfter: number
  /** 关联业务类型编码 */
  bizType: string
  /** 关联业务记录主键 ID */
  bizId: number | null
  /** 流水摘要说明 */
  remark: string
  /** 流水发生时间 */
  createdAt: string
}

/** 分页查询积分流水的入参 */
export interface QueryPointsLedgerParams {
  /** 筛选方向：ALL 全部 / GRANT 获取 / CONSUME 消耗 */
  direction?: PointsLedgerDirection
  /** 当前页码 */
  page?: number
  /** 每页条数 */
  pageSize?: number
}
