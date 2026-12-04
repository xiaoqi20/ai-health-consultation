/**
 * 附近医院管理契约模型定义
 */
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
  /** 纬度 */
  latitude: number;
  /** 经度 */
  longitude: number;
  /** 挂号跳转链接 */
  bookingUrl: string;
  /** 启停状态 */
  status: EnableStatus;
}
