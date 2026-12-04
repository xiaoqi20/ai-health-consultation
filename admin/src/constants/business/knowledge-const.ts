/**
 * RAG 医学知识库枚举常量与标签映射
 */

/** 医学分类值类型 */
export type KnowledgeCategory = '内科' | '慢病' | '用药安全' | '急诊提示';

/** 向量索引状态 */
export type KnowledgeIndexStatus = 'PENDING' | 'INDEXING' | 'INDEXED' | 'FAILED';

/** 内容审校状态 */
export type KnowledgeReviewStatus = 'DRAFT' | 'APPROVED' | 'ARCHIVED';

/** 下拉选项结构 */
export interface SelectOptionItem<T extends string = string> {
  /** 选项值 */
  value: T;
  /** 显示文本 */
  label: string;
}

/** 状态标签元数据 */
export interface StatusMeta {
  /** 中文展示标签 */
  label: string;
  /** Ant Design Vue Tag 颜色 */
  color: string;
}

/** 医学分类选项 */
export const KNOWLEDGE_CATEGORY_OPTIONS: SelectOptionItem<KnowledgeCategory>[] = [
  { value: '内科', label: '内科' },
  { value: '慢病', label: '慢病' },
  { value: '用药安全', label: '用药安全' },
  { value: '急诊提示', label: '急诊提示' },
];

/** 向量索引状态下拉选项 */
export const KNOWLEDGE_INDEX_STATUS_OPTIONS: SelectOptionItem<KnowledgeIndexStatus>[] = [
  { value: 'PENDING', label: '待入库' },
  { value: 'INDEXING', label: '入库中' },
  { value: 'INDEXED', label: '已入库' },
  { value: 'FAILED', label: '入库失败' },
];

/** 索引状态展示映射 */
export const KNOWLEDGE_INDEX_STATUS_META: Record<KnowledgeIndexStatus, StatusMeta> = {
  PENDING: { label: '待入库', color: 'default' },
  INDEXING: { label: '入库中', color: 'processing' },
  INDEXED: { label: '已入库', color: 'success' },
  FAILED: { label: '入库失败', color: 'error' },
};

/** 审校状态下拉选项 */
export const KNOWLEDGE_REVIEW_STATUS_OPTIONS: SelectOptionItem<KnowledgeReviewStatus>[] = [
  { value: 'DRAFT', label: '草稿' },
  { value: 'APPROVED', label: '已审校生效' },
  { value: 'ARCHIVED', label: '已归档' },
];

/** 审校状态展示映射 */
export const KNOWLEDGE_REVIEW_STATUS_META: Record<KnowledgeReviewStatus, StatusMeta> = {
  DRAFT: { label: '草稿', color: 'default' },
  APPROVED: { label: '已审校生效', color: 'blue' },
  ARCHIVED: { label: '已归档', color: 'warning' },
};
