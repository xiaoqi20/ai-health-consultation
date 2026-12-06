/**
 * 每日健康小常识与推荐提问契约模型与管理端接口封装（/api/admin/daily-tips/**）
 */
import { deleteRequest, getRequest, postRequest, putRequest } from '/@/lib/axios';
import type { PageParamModel } from '/@/api/base-model/page-param-model';
import type { PageResultModel } from '/@/api/base-model/page-result-model';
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
  /** 维护管理员编号 */
  createdBy?: number;
  /** 创建时间 */
  createdAt?: string;
  /** 更新时间 */
  updatedAt: string;
}

/** 分页查询每日小常识与推荐提问参数 */
export interface DailyTipQuery extends PageParamModel {
  /** 关键词（标题 / 正文 / 出处） */
  keyword?: string;
  /** 内容类型 */
  tipType?: DailyTipType;
  /** 启停状态 */
  status?: EnableStatus;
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

/**
 * 清理查询参数中的空字符串与未定义字段
 *
 * @param query 分页与筛选参数
 * @returns 规范化后的查询参数对象
 */
function buildQueryParams(query: DailyTipQuery): Record<string, unknown> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
  };
  const trimmedKeyword = query.keyword?.trim();
  if (trimmedKeyword) {
    params.keyword = trimmedKeyword;
  }
  if (query.tipType) {
    params.tipType = query.tipType;
  }
  if (query.status) {
    params.status = query.status;
  }
  return params;
}

export const dailyTipApi = {
  /**
   * 分页查询每日小常识或推荐提问
   *
   * @param query 查询与分页参数
   * @returns 运营内容分页结果
   */
  pageTips(query: DailyTipQuery): Promise<PageResultModel<DailyHealthTip>> {
    return getRequest<PageResultModel<DailyHealthTip>>('/admin/daily-tips', buildQueryParams(query));
  },

  /**
   * 新增每日小常识或推荐提问
   *
   * @param payload 新增内容载荷
   * @returns 新建后的运营内容视图
   */
  createTip(payload: SaveDailyTipForm): Promise<DailyHealthTip> {
    return postRequest<DailyHealthTip>('/admin/daily-tips', payload);
  },

  /**
   * 编辑指定每日小常识或推荐提问
   *
   * @param id 条目主键 ID
   * @param payload 编辑内容载荷
   * @returns 更新后的运营内容视图
   */
  updateTip(id: number, payload: SaveDailyTipForm): Promise<DailyHealthTip> {
    return putRequest<DailyHealthTip>(`/admin/daily-tips/${id}`, payload);
  },

  /**
   * 切换指定条目启停状态
   *
   * @param id 条目主键 ID
   * @param status 目标启停状态
   * @returns 更新后的运营内容视图
   */
  updateStatus(id: number, status: EnableStatus): Promise<DailyHealthTip> {
    return putRequest<DailyHealthTip>(`/admin/daily-tips/${id}/status`, { status });
  },

  /**
   * 删除指定每日小常识或推荐提问
   *
   * @param id 条目主键 ID
   * @returns 空响应
   */
  deleteTip(id: number): Promise<null> {
    return deleteRequest<null>(`/admin/daily-tips/${id}`);
  },
};
