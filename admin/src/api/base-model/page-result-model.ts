/**
 * 通用分页返回结构
 *
 * @param T 列表项类型
 */
export interface PageResultModel<T> {
  /** 当前页数据列表 */
  list: T[];
  /** 总条数 */
  total: number;
  /** 当前页码 */
  pageNum: number;
  /** 每页条数 */
  pageSize: number;
}
