/**
 * RAG 医学知识库契约模型定义（对齐后台知识库接口契约）
 */
import type {
  KnowledgeCategory,
  KnowledgeIndexStatus,
  KnowledgeReviewStatus,
} from '/@/constants/business/knowledge-const';
import type { PageParamModel } from '/@/api/base-model/page-param-model';

/** 知识库文档视图模型 */
export interface RagKnowledgeDoc {
  /** 文档主键 ID */
  id: number;
  /** 文档标题 */
  title: string;
  /** 医学分类 */
  category: KnowledgeCategory;
  /** 权威出处或参考指南 */
  source: string;
  /** 内容版本号 */
  version: string;
  /** 原始文件名 */
  fileName: string;
  /** 文件格式（pdf / txt / md） */
  fileExt: string;
  /** 切片总数 */
  chunkCount: number;
  /** 向量索引状态 */
  indexStatus: KnowledgeIndexStatus;
  /** 失败原因描述 */
  errorMsg: string;
  /** 内容审校状态 */
  reviewStatus: KnowledgeReviewStatus;
  /** 审校人编号 */
  reviewerId: number | null;
  /** 生效时间 */
  effectiveAt: string | null;
  /** 创建时间 */
  createdAt: string;
  /** 更新时间 */
  updatedAt: string;
}

/** 知识库列表查询参数 */
export interface RagKnowledgeDocQuery extends PageParamModel {
  /** 关键词（标题/文件名/出处） */
  keyword?: string;
  /** 医学分类 */
  category?: KnowledgeCategory;
  /** 索引状态 */
  indexStatus?: KnowledgeIndexStatus;
  /** 审校状态 */
  reviewStatus?: KnowledgeReviewStatus;
}

/** 新建知识库表单载荷 */
export interface CreateKnowledgeDocForm {
  /** 文档标题 */
  title: string;
  /** 医学分类 */
  category: KnowledgeCategory;
  /** 权威出处 */
  source: string;
  /** 版本号 */
  version: string;
  /** 审校状态 */
  reviewStatus: KnowledgeReviewStatus;
  /** 上传后是否立即触发入库 */
  autoIndex: boolean;
  /** 待上传文件名（静态演示用） */
  fileName: string;
  /** 文件格式 */
  fileExt: string;
}

/** 编辑知识库表单载荷 */
export interface UpdateKnowledgeDocForm {
  /** 文档标题 */
  title: string;
  /** 医学分类 */
  category: KnowledgeCategory;
  /** 权威出处 */
  source: string;
  /** 版本号 */
  version: string;
  /** 审校状态 */
  reviewStatus: KnowledgeReviewStatus;
}
