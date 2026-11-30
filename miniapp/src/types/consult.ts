/** 每日药物小常识卡片 */
export interface DailyTipVO {
  id: number
  title: string
  content: string
  source: string
}

/** 问一问首页初始化数据 */
export interface ConsultHomeVO {
  warningText: string
  dailyTip: DailyTipVO
  quickPrompts: string[]
}
