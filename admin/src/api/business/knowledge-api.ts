/**
 * RAG 医学知识库契约模型与管理端接口封装（/api/admin/knowledge-docs/**）
 */
import {
  deleteRequest,
  getRequest,
  putRequest,
  request,
} from '/@/lib/axios';
import type {
  KnowledgeCategory,
  KnowledgeIndexStatus,
  KnowledgeReviewStatus,
} from '/@/constants/business/knowledge-const';
import type { PageParamModel } from '/@/api/base-model/page-param-model';
import type { PageResultModel } from '/@/api/base-model/page-result-model';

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
  /** 关键词（标题 / 文件名 / 出处） */
  keyword?: string;
  /** 医学分类 */
  category?: KnowledgeCategory;
  /** 索引状态 */
  indexStatus?: KnowledgeIndexStatus;
  /** 审校状态 */
  reviewStatus?: KnowledgeReviewStatus;
}

/** 上传新建知识库文档请求载荷（携带原始文件） */
export interface CreateKnowledgeDocPayload {
  /** 待上传文档文件（PDF / TXT / MD，<= 10MB） */
  file: File;
  /** 文档标题 */
  title: string;
  /** 医学分类 */
  category: KnowledgeCategory;
  /** 权威出处 */
  source: string;
  /** 内容版本号 */
  version: string;
  /** 审校状态 */
  reviewStatus: KnowledgeReviewStatus;
  /** 上传后是否立即触发向量化入库 */
  autoIndex: boolean;
}

/** 编辑知识库文档元信息请求载荷 */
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

/**
 * 清理查询参数中的空字符串与未定义字段
 *
 * @param query 分页与筛选参数
 * @returns 规范化后的查询参数对象
 */
function buildQueryParams(query: RagKnowledgeDocQuery): Record<string, unknown> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
  };
  const trimmedKeyword = query.keyword?.trim();
  if (trimmedKeyword) {
    params.keyword = trimmedKeyword;
  }
  if (query.category) {
    params.category = query.category;
  }
  if (query.indexStatus) {
    params.indexStatus = query.indexStatus;
  }
  if (query.reviewStatus) {
    params.reviewStatus = query.reviewStatus;
  }
  return params;
}

export const knowledgeApi = {
  /**
   * 分页检索知识库文档
   *
   * @param query 查询与分页参数
   * @returns 知识库文档分页结果
   */
  pageDocs(query: RagKnowledgeDocQuery): Promise<PageResultModel<RagKnowledgeDoc>> {
    return getRequest<PageResultModel<RagKnowledgeDoc>>(
      '/admin/knowledge-docs',
      buildQueryParams(query)
    );
  },

  /**
   * 查看知识库文档详情
   *
   * @param id 文档主键 ID
   * @returns 文档详情视图
   */
  getDocDetail(id: number): Promise<RagKnowledgeDoc> {
    return getRequest<RagKnowledgeDoc>(`/admin/knowledge-docs/${id}`);
  },

  /**
   * 上传并创建知识库文档
   *
   * @param payload 文件与元数据表单载荷
   * @returns 新建后的文档视图
   */
  createDoc(payload: CreateKnowledgeDocPayload): Promise<RagKnowledgeDoc> {
    const formData = new FormData();
    formData.append('file', payload.file);
    formData.append('title', payload.title);
    formData.append('category', payload.category);
    formData.append('source', payload.source);
    formData.append('version', payload.version);
    formData.append('reviewStatus', payload.reviewStatus);
    formData.append('autoIndex', String(payload.autoIndex));
    // 不手动指定 Content-Type，由浏览器自动补充 multipart boundary
    return request<RagKnowledgeDoc>({
      url: '/admin/knowledge-docs',
      method: 'post',
      data: formData,
      timeout: 60000,
    });
  },

  /**
   * 编辑知识库文档元信息与审校状态
   *
   * @param id 文档主键 ID
   * @param payload 更新载荷
   * @returns 更新后的文档视图
   */
  updateDoc(id: number, payload: UpdateKnowledgeDocForm): Promise<RagKnowledgeDoc> {
    return putRequest<RagKnowledgeDoc>(`/admin/knowledge-docs/${id}`, payload);
  },

  /**
   * 触发入库或重建向量索引
   *
   * @param id 文档主键 ID
   * @returns 同步后的文档视图
   */
  reindexDoc(id: number): Promise<RagKnowledgeDoc> {
    return request<RagKnowledgeDoc>({
      url: `/admin/knowledge-docs/${id}/reindex`,
      method: 'post',
      timeout: 60000,
    });
  },

  /**
   * 逻辑删除知识库文档并清理对应向量索引
   *
   * @param id 文档主键 ID
   */
  deleteDoc(id: number): Promise<void> {
    return deleteRequest<void>(`/admin/knowledge-docs/${id}`);
  },
};
