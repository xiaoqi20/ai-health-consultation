/**
 * 语音医疗热词契约模型与管理端接口封装（/api/admin/voice-hotwords/**）
 */
import { deleteRequest, getRequest, postRequest, putRequest } from '/@/lib/axios';
import type { PageParamModel } from '/@/api/base-model/page-param-model';
import type { PageResultModel } from '/@/api/base-model/page-result-model';
import type { EnableStatus } from '/@/constants/business/warning-rule-const';
import type { VoiceHotwordCategory } from '/@/constants/business/voice-hotword-const';

/** 语音医疗热词视图模型 */
export interface VoiceHotword {
  /** 热词主键 ID */
  id: number;
  /** 标准医学术语 */
  term: string;
  /** 常见误识变体词组列表 */
  aliases: string[];
  /** 医学分类编码 */
  category: VoiceHotwordCategory;
  /** 云端热词权重（1~5） */
  weight: number;
  /** 启停状态 */
  status: EnableStatus;
  /** 最近维护管理员 ID */
  updatedBy?: number | null;
  /** 创建时间 */
  createdAt?: string;
  /** 更新时间 */
  updatedAt: string;
}

/** 分页查询语音热词参数 */
export interface VoiceHotwordQuery extends PageParamModel {
  /** 关键词（标准术语或误识变体） */
  keyword?: string;
  /** 医学分类编码 */
  category?: VoiceHotwordCategory;
  /** 启停状态 */
  status?: EnableStatus;
}

/** 新增或编辑语音热词提交载荷 */
export interface SaveVoiceHotwordForm {
  /** 标准医学术语 */
  term: string;
  /** 常见误识变体词组列表 */
  aliases: string[];
  /** 医学分类编码 */
  category: VoiceHotwordCategory;
  /** 云端热词权重（1~5） */
  weight: number;
  /** 启停状态 */
  status: EnableStatus;
}

/** 批量导入语音热词结果 */
export interface VoiceHotwordImportResult {
  /** 新增热词条数 */
  created: number;
  /** 更新已有热词条数 */
  updated: number;
  /** 本次处理总条数 */
  total: number;
}

/** 云端热词表同步结果 */
export interface VoiceHotwordSyncResult {
  /** 是否同步成功 */
  synced: boolean;
  /** 云端热词表标识 */
  vocabularyId: string | null;
  /** 同步服务提供方标识 */
  provider: string;
  /** 同步结果说明 */
  message: string;
  /** 本次同步热词条数 */
  count: number;
  /** 是否处于降级状态 */
  degraded: boolean;
  /** 最近一次同步成功时间 */
  lastSyncAt: string | null;
  /** 当前启用热词条数 */
  enabledCount: number;
}

/** 云端热词表同步状态 */
export interface VoiceHotwordSyncState {
  /** 当前生效的云端热词表标识 */
  vocabularyId: string | null;
  /** 最近一次同步成功时间 */
  lastSyncAt: string | null;
  /** 当前启用热词条数 */
  enabledCount: number;
}

/**
 * 清理查询参数中的空字符串与未定义字段
 *
 * @param query 分页与筛选参数
 * @returns 规范化后的查询参数对象
 */
function buildQueryParams(query: VoiceHotwordQuery): Record<string, unknown> {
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
  if (query.status) {
    params.status = query.status;
  }
  return params;
}

export const voiceHotwordApi = {
  /**
   * 分页查询语音医疗热词
   *
   * @param query 查询与分页参数
   * @returns 语音热词分页结果
   */
  pageHotwords(query: VoiceHotwordQuery): Promise<PageResultModel<VoiceHotword>> {
    return getRequest<PageResultModel<VoiceHotword>>(
      '/admin/voice-hotwords',
      buildQueryParams(query)
    );
  },

  /**
   * 新增语音医疗热词
   *
   * @param payload 新增热词载荷
   * @returns 新建后的热词视图
   */
  createHotword(payload: SaveVoiceHotwordForm): Promise<VoiceHotword> {
    return postRequest<VoiceHotword>('/admin/voice-hotwords', payload);
  },

  /**
   * 编辑指定语音医疗热词
   *
   * @param id 热词主键 ID
   * @param payload 编辑热词载荷
   * @returns 更新后的热词视图
   */
  updateHotword(id: number, payload: SaveVoiceHotwordForm): Promise<VoiceHotword> {
    return putRequest<VoiceHotword>(`/admin/voice-hotwords/${id}`, payload);
  },

  /**
   * 切换指定语音热词启停状态
   *
   * @param id 热词主键 ID
   * @param status 目标启停状态
   * @returns 更新后的热词视图
   */
  updateStatus(id: number, status: EnableStatus): Promise<VoiceHotword> {
    return putRequest<VoiceHotword>(`/admin/voice-hotwords/${id}/status`, { status });
  },

  /**
   * 删除指定语音热词
   *
   * @param id 热词主键 ID
   * @returns 空成功响应
   */
  deleteHotword(id: number): Promise<void> {
    return deleteRequest<void>(`/admin/voice-hotwords/${id}`);
  },

  /**
   * 批量导入语音热词
   *
   * @param items 待导入的热词载荷列表
   * @returns 导入结果统计
   */
  importHotwords(items: SaveVoiceHotwordForm[]): Promise<VoiceHotwordImportResult> {
    return postRequest<VoiceHotwordImportResult>('/admin/voice-hotwords/import', { items });
  },

  /**
   * 将已启用热词同步至百炼云端热词表
   *
   * @returns 云端热词表同步结果
   */
  syncCloudVocabulary(): Promise<VoiceHotwordSyncResult> {
    return postRequest<VoiceHotwordSyncResult>('/admin/voice-hotwords/sync');
  },

  /**
   * 查询云端热词表同步状态
   *
   * @returns 云端热词表同步状态
   */
  getSyncState(): Promise<VoiceHotwordSyncState> {
    return getRequest<VoiceHotwordSyncState>('/admin/voice-hotwords/sync-state');
  },
};
