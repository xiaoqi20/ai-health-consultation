/** 专家排序方式编码 */
export type ExpertSortCode = 'COMPREHENSIVE' | 'CONSULT_COUNT' | 'RATING'

/** 专家咨询订单状态编码 */
export type ExpertOrderStatus = 'ACTIVE' | 'COMPLETED' | 'CANCELLED'

/** 专家咨询消息发送方角色 */
export type ExpertMessageSenderRole = 'USER' | 'EXPERT' | 'SYSTEM'

/** 专家排序可选项 */
export interface ExpertSortOptionVO {
  /** 排序规则编码 */
  code: ExpertSortCode
  /** 排序规则中文名称 */
  label: string
}

/** 专家列表筛选可选项视图 */
export interface ExpertFilterOptionsVO {
  /** 可选城市列表（首位固定为全国） */
  cities: string[]
  /** 可选科室列表（首位固定为全部科室） */
  departments: string[]
  /** 可选排序规则列表 */
  sorts: ExpertSortOptionVO[]
}

/** 专家列表筛选查询参数 */
export interface QueryExpertsParams {
  /** 所在城市筛选 */
  city?: string
  /** 所属科室筛选 */
  department?: string
  /** 排序方式编码 */
  sort?: ExpertSortCode
  /** 搜索关键词 */
  keyword?: string
  /** 当前页码 */
  page?: number
  /** 每页条数 */
  pageSize?: number
}

/** 在线专家列表摘要视图 */
export interface ExpertSummaryVO {
  /** 专家主键 ID */
  id: number
  /** 专家姓名 */
  name: string
  /** 姓名首字占位 */
  initial: string
  /** 专家头像地址 */
  avatarUrl: string
  /** 专家职称 */
  title: string
  /** 所属科室 */
  department: string
  /** 执业医院名称 */
  hospitalName: string
  /** 所在省份 */
  province: string
  /** 所在城市 */
  city: string
  /** 综合评分 */
  rating: number
  /** 累计问诊量 */
  consultCount: number
  /** 累计问诊量友好展示文案 */
  consultCountText: string
  /** 擅长领域标签数组 */
  specialtyTags: string[]
  /** 文字咨询每次消耗积分 */
  textConsultPoints: number
  /** 是否开放语音咨询 */
  voiceEnabled: boolean
  /** 是否开放视频咨询 */
  videoEnabled: boolean
  /** 在线服务状态 */
  status: string
}

/** 在线专家详情视图 */
export interface ExpertDetailVO extends ExpertSummaryVO {
  /** 专家履历与简介 */
  bio: string
  /** 当前登录用户可用积分余额 */
  userPointsBalance: number
  /** 若存在与该专家的进行中会话则为对应订单 ID，否则为空 */
  activeOrderId: number | null
  /** 发起咨询前展示的服务规则列表 */
  serviceRules: string[]
  /** 语音/视频开放状态说明 */
  voiceVideoNotice: string
}

/** 创建专家咨询订单请求体 */
export interface CreateExpertOrderRequest {
  /** 咨询形式（默认 TEXT） */
  consultType: 'TEXT'
  /** 客户端防重复提交幂等标识 */
  clientRequestId: string
  /** 是否已确认积分扣除与服务规则 */
  confirmConsume: boolean
}

/** 专家咨询订单视图 */
export interface ExpertOrderVO {
  /** 订单主键 ID */
  id: number
  /** 咨询业务单号 */
  orderNo: string
  /** 专家主键 ID */
  expertId: number
  /** 专家姓名 */
  expertName: string
  /** 专家姓名首字占位 */
  expertInitial: string
  /** 专家头像地址 */
  expertAvatarUrl: string
  /** 专家职称 */
  expertTitle: string
  /** 专家科室 */
  expertDepartment: string
  /** 执业医院名称 */
  expertHospitalName: string
  /** 咨询服务形式 */
  consultType: string
  /** 本次消耗积分数 */
  pointsCost: number
  /** 关联积分流水 ID */
  ledgerId: number | null
  /** 会话状态编码 */
  status: ExpertOrderStatus
  /** 会话状态中文标签 */
  statusLabel: string
  /** 开始时间 */
  startedAt: string
  /** 结束时间 */
  endedAt: string
  /** 当前用户最新可用积分余额 */
  userPointsBalance: number
}

/** 专家咨询对话消息视图 */
export interface ExpertMessageVO {
  /** 消息主键 ID */
  id: number
  /** 所属咨询订单 ID */
  orderId: number
  /** 发送方角色 */
  senderRole: ExpertMessageSenderRole
  /** 消息内容类型 */
  msgType: string
  /** 消息正文 */
  content: string
  /** 消息发送状态（含本地发送中/发送失败态） */
  sendStatus: 'SENT' | 'SENDING' | 'FAILED'
  /** 发送时间 */
  createdAt: string
}

/** 专家咨询会话详情上下文视图 */
export interface ExpertOrderDetailVO {
  /** 当前咨询订单 */
  order: ExpertOrderVO
  /** 咨询专家摘要信息 */
  expert: ExpertSummaryVO
  /** 消息记录列表 */
  messages: ExpertMessageVO[]
  /** 快捷咨询问题列表 */
  quickQuestions: string[]
  /** 服务提示文案 */
  serviceNotice: string
  /** 当前用户最新可用积分余额 */
  userPointsBalance: number
}

/** 发送专家咨询消息请求体 */
export interface SendExpertMessageRequest {
  /** 消息正文 */
  content: string
}

/** 发送消息回执视图 */
export interface SendExpertMessageResultVO {
  /** 患者消息 */
  userMessage: ExpertMessageVO
  /** 专家回复消息 */
  expertMessage: ExpertMessageVO
}
