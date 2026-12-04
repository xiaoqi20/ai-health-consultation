/**
 * 每日健康小常识与推荐提问契约模型定义
 */
import type { DailyTipType } from '/@/constants/business/medical-const';
import type { EnableStatus } from '/@/constants/business/warning-rule-const';

/** 小常识与推荐提问视图模型 */
export interface DailyHealthTip {
  /** 主键 ID */
  id: number;
  /** 内容类型 */
  tipType: DailyTipType;
  /** 标题或推荐提问文案 */
  title: string;
  /** 常识正文或引导补充说明 */
  content: string;
  /** 内容出处 */
  source: string;
  /** 指定展示日期（YYYY-MM-DD，小常识用） */
  publishDate: string | null;
  /** 展示排序（越小越靠前） */
  sortOrder: number;
  /** 启停状态 */
  status: EnableStatus;
  /** 更新时间 */
  updatedAt: string;
}

/** 新增/编辑小常识或推荐提问载荷 */
export interface SaveDailyTipForm {
  /** 内容类型 */
  tipType: DailyTipType;
  /** 标题或推荐提问文案 */
  title: string;
  /** 正文或补充说明 */
  content: string;
  /** 内容出处 */
  source: string;
  /** 指定展示日期 */
  publishDate: string | null;
  /** 展示排序 */
  sortOrder: number;
  /** 启停状态 */
  status: EnableStatus;
}
