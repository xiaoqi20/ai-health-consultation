/** 附近医院查询参数 */
export interface QueryHospitalsParams {
  /** 当前纬度（可选） */
  latitude?: number
  /** 当前经度（可选） */
  longitude?: number
  /** 城市筛选条件 */
  city?: string
  /** 关键词筛选 */
  keyword?: string
  /** 当前页码 */
  page?: number
  /** 每页条数 */
  pageSize?: number
}

/** 附近医院卡片信息视图 */
export interface HospitalVO {
  /** 医院主键 ID */
  id: number
  /** 医院名称 */
  name: string
  /** 医院等级标签 */
  levelTag: string
  /** 所在省份 */
  province: string
  /** 所在城市 */
  city: string
  /** 详细地址 */
  address: string
  /** 联系电话 */
  phone: string
  /** 门诊与急诊营业时间 */
  businessHours: string
  /** 纬度坐标 */
  latitude: number
  /** 经度坐标 */
  longitude: number
  /** 距离（公里，定位不可用时为空） */
  distanceKm: number | null
  /** 距离展示文案 */
  distanceText: string
  /** 是否已接入在线预约挂号服务 */
  bookingAvailable: boolean
  /** 第三方挂号链接 */
  bookingUrl: string
  /** 未接入挂号时的明确替代说明 */
  bookingNotice: string
}

/** 附近医院分页列表视图 */
export interface HospitalListVO {
  /** 医院总数 */
  total: number
  /** 当前页码 */
  pageNum: number
  /** 每页条数 */
  pageSize: number
  /** 是否基于有效经纬度计算得出距离 */
  distanceAvailable: boolean
  /** 定位状态与距离提示文案 */
  locationHint: string
  /** 可选城市筛选项 */
  availableCities: string[]
  /** 当前页医院列表 */
  list: HospitalVO[]
}
