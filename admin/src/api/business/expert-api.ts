/**
 * 在线专家管理契约模型与管理端接口封装（/api/admin/experts/**）
 */
import { deleteRequest, getRequest, postRequest, putRequest } from '/@/lib/axios';
import type { PageParamModel } from '/@/api/base-model/page-param-model';
import type { PageResultModel } from '/@/api/base-model/page-result-model';
import type { ExpertStatus } from '/@/constants/business/medical-const';

/** 在线专家视图模型 */
export interface AdminExpert {
  /** 专家主键 ID */
  id: number;
  /** 专家姓名 */
  name: string;
  /** 头像地址 */
  avatarUrl: string;
  /** 职称 */
  title: string;
  /** 所属科室 */
  department: string;
  /** 执业医院 */
  hospitalName: string;
  /** 省份 */
  province: string;
  /** 城市 */
  city: string;
  /** 综合评分 */
  rating: number;
  /** 累计问诊量 */
  consultCount: number;
  /** 擅长领域标签 */
  specialtyTags: string[];
  /** 个人简介 */
  bio: string;
  /** 文字咨询每次消耗积分 */
  textConsultPoints: number;
  /** 是否开放语音咨询 */
  voiceEnabled: boolean;
  /** 是否开放视频咨询 */
  videoEnabled: boolean;
  /** 接诊状态 */
  status: ExpertStatus;
  /** 创建时间 */
  createdAt?: string;
  /** 更新时间 */
  updatedAt?: string;
}

/** 分页查询在线专家参数 */
export interface ExpertPageQuery extends PageParamModel {
  /** 关键词（姓名 / 医院 / 科室 / 简介） */
  keyword?: string;
  /** 所属科室 */
  department?: string;
  /** 所在城市 */
  city?: string;
  /** 接诊状态 */
  status?: ExpertStatus;
}

/** 新增/编辑在线专家表单载荷 */
export interface SaveExpertForm {
  /** 专家姓名 */
  name: string;
  /** 头像地址 */
  avatarUrl: string;
  /** 职称 */
  title: string;
  /** 所属科室 */
  department: string;
  /** 执业医院 */
  hospitalName: string;
  /** 省份 */
  province: string;
  /** 城市 */
  city: string;
  /** 擅长领域标签 */
  specialtyTags: string[];
  /** 个人简介 */
  bio: string;
  /** 文字咨询积分 */
  textConsultPoints: number;
  /** 是否开放语音 */
  voiceEnabled: boolean;
  /** 是否开放视频 */
  videoEnabled: boolean;
  /** 接诊状态 */
  status: ExpertStatus;
}

/**
 * 清理在线专家分页查询中的空白筛选字段
 *
 * @param query 分页与筛选条件
 * @returns 规范化后的查询参数对象
 */
function buildQueryParams(query: ExpertPageQuery): Record<string, unknown> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
  };
  const trimmedKeyword = query.keyword?.trim();
  if (trimmedKeyword) {
    params.keyword = trimmedKeyword;
  }
  if (query.department?.trim()) {
    params.department = query.department.trim();
  }
  if (query.city?.trim()) {
    params.city = query.city.trim();
  }
  if (query.status) {
    params.status = query.status;
  }
  return params;
}

export const expertApi = {
  /**
   * 分页查询在线专家列表
   *
   * @param query 查询与分页参数
   * @returns 在线专家分页结果
   */
  pageExperts(query: ExpertPageQuery): Promise<PageResultModel<AdminExpert>> {
    return getRequest<PageResultModel<AdminExpert>>('/admin/experts', buildQueryParams(query));
  },

  /**
   * 获取指定在线专家详情
   *
   * @param id 专家主键 ID
   * @returns 在线专家视图
   */
  getExpertDetail(id: number): Promise<AdminExpert> {
    return getRequest<AdminExpert>(`/admin/experts/${id}`);
  },

  /**
   * 新增在线专家资料
   *
   * @param payload 新增专家载荷
   * @returns 新建后的在线专家视图
   */
  createExpert(payload: SaveExpertForm): Promise<AdminExpert> {
    return postRequest<AdminExpert>('/admin/experts', payload);
  },

  /**
   * 编辑在线专家资料
   *
   * @param id 专家主键 ID
   * @param payload 编辑专家载荷
   * @returns 更新后的在线专家视图
   */
  updateExpert(id: number, payload: SaveExpertForm): Promise<AdminExpert> {
    return putRequest<AdminExpert>(`/admin/experts/${id}`, payload);
  },

  /**
   * 切换在线专家接诊状态
   *
   * @param id 专家主键 ID
   * @param status 目标接诊状态
   * @returns 更新后的在线专家视图
   */
  updateExpertStatus(id: number, status: ExpertStatus): Promise<AdminExpert> {
    return putRequest<AdminExpert>(`/admin/experts/${id}/status`, { status });
  },

  /**
   * 逻辑删除在线专家资料
   *
   * @param id 专家主键 ID
   * @returns 空响应
   */
  deleteExpert(id: number): Promise<null> {
    return deleteRequest<null>(`/admin/experts/${id}`);
  },
};
