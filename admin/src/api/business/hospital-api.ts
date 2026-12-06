/**
 * 附近医院管理契约模型与管理端接口封装（/api/admin/hospitals/**）
 */
import { deleteRequest, getRequest, postRequest, putRequest } from '/@/lib/axios';
import type { PageParamModel } from '/@/api/base-model/page-param-model';
import type { PageResultModel } from '/@/api/base-model/page-result-model';
import type { EnableStatus } from '/@/constants/business/warning-rule-const';

/** 附近医院视图模型 */
export interface AdminHospital {
  /** 医院主键 ID */
  id: number;
  /** 医院名称 */
  name: string;
  /** 等级标签（如 三级甲等） */
  levelTag: string;
  /** 省份 */
  province: string;
  /** 城市 */
  city: string;
  /** 详细地址 */
  address: string;
  /** 联系电话 */
  phone: string;
  /** 门诊/营业时间 */
  businessHours: string;
  /** 纬度（GCJ-02） */
  latitude: number;
  /** 经度（GCJ-02） */
  longitude: number;
  /** 第三方挂号跳转链接 */
  bookingUrl: string;
  /** 启停状态 */
  status: EnableStatus;
  /** 创建时间 */
  createdAt?: string;
  /** 更新时间 */
  updatedAt?: string;
}

/** 分页查询附近医院参数 */
export interface HospitalPageQuery extends PageParamModel {
  /** 关键词（医院名称 / 地址 / 电话） */
  keyword?: string;
  /** 所在城市 */
  city?: string;
  /** 启停状态 */
  status?: EnableStatus;
}

/** 新增/编辑医院表单载荷 */
export interface SaveHospitalForm {
  /** 医院名称 */
  name: string;
  /** 等级标签 */
  levelTag: string;
  /** 省份 */
  province: string;
  /** 城市 */
  city: string;
  /** 详细地址 */
  address: string;
  /** 联系电话 */
  phone: string;
  /** 门诊/营业时间 */
  businessHours: string;
  /** 纬度（GCJ-02） */
  latitude: number;
  /** 经度（GCJ-02） */
  longitude: number;
  /** 挂号跳转链接 */
  bookingUrl: string;
  /** 启停状态 */
  status: EnableStatus;
}

/**
 * 清理附近医院分页查询中的空白筛选字段
 *
 * @param query 分页与筛选条件
 * @returns 规范化后的查询参数对象
 */
function buildQueryParams(query: HospitalPageQuery): Record<string, unknown> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
  };
  const trimmedKeyword = query.keyword?.trim();
  if (trimmedKeyword) {
    params.keyword = trimmedKeyword;
  }
  if (query.city?.trim()) {
    params.city = query.city.trim();
  }
  if (query.status) {
    params.status = query.status;
  }
  return params;
}

export const hospitalApi = {
  /**
   * 分页查询附近医院列表
   *
   * @param query 查询与分页参数
   * @returns 附近医院分页结果
   */
  pageHospitals(query: HospitalPageQuery): Promise<PageResultModel<AdminHospital>> {
    return getRequest<PageResultModel<AdminHospital>>('/admin/hospitals', buildQueryParams(query));
  },

  /**
   * 新增附近医院信息
   *
   * @param payload 新增医院载荷
   * @returns 新建后的医院视图
   */
  createHospital(payload: SaveHospitalForm): Promise<AdminHospital> {
    return postRequest<AdminHospital>('/admin/hospitals', payload);
  },

  /**
   * 编辑附近医院信息
   *
   * @param id 医院主键 ID
   * @param payload 编辑医院载荷
   * @returns 更新后的医院视图
   */
  updateHospital(id: number, payload: SaveHospitalForm): Promise<AdminHospital> {
    return putRequest<AdminHospital>(`/admin/hospitals/${id}`, payload);
  },

  /**
   * 切换附近医院启停状态
   *
   * @param id 医院主键 ID
   * @param status 目标启停状态
   * @returns 更新后的医院视图
   */
  updateHospitalStatus(id: number, status: EnableStatus): Promise<AdminHospital> {
    return putRequest<AdminHospital>(`/admin/hospitals/${id}/status`, { status });
  },

  /**
   * 删除指定附近医院记录
   *
   * @param id 医院主键 ID
   * @returns 空响应
   */
  deleteHospital(id: number): Promise<null> {
    return deleteRequest<null>(`/admin/hospitals/${id}`);
  },
};
