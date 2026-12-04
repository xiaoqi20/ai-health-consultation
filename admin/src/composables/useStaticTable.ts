/**
 * 静态列表分页封装：统一处理过滤数组的分页切片与 AntDV Table 分页变更
 */
import { computed, shallowRef, type Ref } from 'vue';
import type { TablePaginationConfig } from 'ant-design-vue';
import { PAGE_SIZE } from '/@/constants/common-const';

/**
 * 根据传入的已过滤列表提供分页切片与标准 AntDV pagination 配置
 *
 * @param filteredList 过滤后的完整数组引用
 * @param defaultPageSize 默认每页条数
 * @returns 分页状态、当前页数据切片、分页配置及重置页码方法
 */
export function useStaticTable<T>(filteredList: Readonly<Ref<readonly T[]>>, defaultPageSize = PAGE_SIZE) {
  /** 当前页码 */
  const pageNum = shallowRef(1);
  /** 每页条数 */
  const pageSize = shallowRef(defaultPageSize);

  /** 当前页展示的数据切片 */
  const pagedList = computed(() => {
    const start = (pageNum.value - 1) * pageSize.value;
    return filteredList.value.slice(start, start + pageSize.value);
  });

  /** 绑定至 a-table 的分页配置 */
  const pagination = computed<TablePaginationConfig>(() => ({
    current: pageNum.value,
    pageSize: pageSize.value,
    total: filteredList.value.length,
    showSizeChanger: true,
    pageSizeOptions: ['10', '20', '50'],
    showTotal: (total: number) => `共 ${total} 条`,
  }));

  /**
   * 响应 AntDV Table 分页变化
   *
   * @param nextPagination 表格回传分页信息
   */
  function handleTableChange(nextPagination: TablePaginationConfig): void {
    pageNum.value = nextPagination.current ?? 1;
    pageSize.value = nextPagination.pageSize ?? defaultPageSize;
  }

  /**
   * 查询条件变更或重置时回到第一页
   */
  function resetPage(): void {
    pageNum.value = 1;
  }

  return {
    pageNum,
    pageSize,
    pagedList,
    pagination,
    handleTableChange,
    resetPage,
  };
}
