/**
 * 在线专家管理契约模型定义
 */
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
