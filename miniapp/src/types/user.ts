/** 个人中心健康资料库分类统计标签 */
export interface LibraryTagSummary {
  docType: string
  label: string
  count: number
}

/** 当前登录用户信息（对应 UserProfileVO） */
export interface UserProfileVO {
  userId: number
  phoneMasked: string
  nickname: string
  avatarUrl: string
  /** 会员状态：FREE / VIP */
  memberStatus: 'FREE' | 'VIP'
  pointsBalance: number
  libraryTags: LibraryTagSummary[]
}

/** 修改头像或昵称入参 */
export interface UpdateUserProfileRequest {
  nickname?: string
  avatarUrl?: string
}
