/**
 * 医疗运营、专家、医院、反馈与后台账号通用枚举常量
 */
import type { SelectOptionItem, StatusMeta } from './knowledge-const';

/** 每日健康小常识内容类型 */
export type DailyTipType = 'DAILY_TIP' | 'QUICK_PROMPT';

/** 在线专家接诊状态 */
export type ExpertStatus = 'ONLINE' | 'OFFLINE' | 'DISABLED';

/** 用户反馈处理状态 */
export type FeedbackStatus = 'PENDING' | 'PROCESSING' | 'RESOLVED';

/** 管理员角色编码 */
export type AdminRoleCode = 'SUPER_ADMIN' | 'CONTENT_ADMIN';

/** 管理员账号状态 */
export type AdminAccountStatus = 'ACTIVE' | 'DISABLED';

/** 专家在线状态映射 */
export const EXPERT_STATUS_META: Record<ExpertStatus, StatusMeta> = {
  ONLINE: { label: '在线接诊', color: 'success' },
  OFFLINE: { label: '暂离线', color: 'warning' },
  DISABLED: { label: '已停诊', color: 'default' },
};

/** 专家状态下拉选项 */
export const EXPERT_STATUS_OPTIONS: SelectOptionItem<ExpertStatus>[] = [
  { value: 'ONLINE', label: '在线接诊' },
  { value: 'OFFLINE', label: '暂离线' },
  { value: 'DISABLED', label: '已停诊' },
];

/** 常见临床科室选项 */
export const DEPARTMENT_OPTIONS: SelectOptionItem[] = [
  { value: '内科', label: '内科' },
  { value: '外科', label: '外科' },
  { value: '妇产科', label: '妇产科' },
  { value: '儿科', label: '儿科' },
  { value: '皮肤科', label: '皮肤科' },
  { value: '眼科', label: '眼科' },
  { value: '口腔科', label: '口腔科' },
  { value: '中医科', label: '中医科' },
  { value: '心血管内科', label: '心血管内科' },
  { value: '内分泌科', label: '内分泌科' },
  { value: '呼吸内科', label: '呼吸内科' },
  { value: '全科医学科', label: '全科医学科' },
];

/** 医师职称选项 */
export const EXPERT_TITLE_OPTIONS: SelectOptionItem[] = [
  { value: '主任医师', label: '主任医师' },
  { value: '副主任医师', label: '副主任医师' },
  { value: '主治医师', label: '主治医师' },
];

/** 常用执业城市选项 */
export const CITY_OPTIONS: SelectOptionItem[] = [
  { value: '北京', label: '北京' },
  { value: '上海', label: '上海' },
  { value: '广州', label: '广州' },
  { value: '深圳', label: '深圳' },
  { value: '杭州', label: '杭州' },
];

/** 医院等级选项 */
export const HOSPITAL_LEVEL_OPTIONS: SelectOptionItem[] = [
  { value: '三级甲等', label: '三级甲等' },
  { value: '三级乙等', label: '三级乙等' },
  { value: '二级甲等', label: '二级甲等' },
  { value: '专科医院', label: '专科医院' },
];

/** 用户反馈状态映射 */
export const FEEDBACK_STATUS_META: Record<FeedbackStatus, StatusMeta> = {
  PENDING: { label: '待处理', color: 'error' },
  PROCESSING: { label: '处理中', color: 'processing' },
  RESOLVED: { label: '已处理', color: 'success' },
};

/** 用户反馈状态选项 */
export const FEEDBACK_STATUS_OPTIONS: SelectOptionItem<FeedbackStatus>[] = [
  { value: 'PENDING', label: '待处理' },
  { value: 'PROCESSING', label: '处理中' },
  { value: 'RESOLVED', label: '已处理' },
];

/** 管理员角色选项 */
export const ADMIN_ROLE_OPTIONS: SelectOptionItem<AdminRoleCode>[] = [
  { value: 'SUPER_ADMIN', label: '超级管理员' },
  { value: 'CONTENT_ADMIN', label: '内容管理员' },
];

/** 管理员角色标签映射 */
export const ADMIN_ROLE_META: Record<AdminRoleCode, StatusMeta> = {
  SUPER_ADMIN: { label: '超级管理员', color: 'blue' },
  CONTENT_ADMIN: { label: '内容管理员', color: 'default' },
};

/** 管理员账号状态选项 */
export const ADMIN_ACCOUNT_STATUS_OPTIONS: SelectOptionItem<AdminAccountStatus>[] = [
  { value: 'ACTIVE', label: '正常启用' },
  { value: 'DISABLED', label: '已禁用' },
];
