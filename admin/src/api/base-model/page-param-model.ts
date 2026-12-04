/**
 * 通用分页查询参数
 */
export interface PageParamModel {
  /** 当前页码（从 1 开始） */
  pageNum: number;
  /** 每页条数 */
  pageSize: number;
}
