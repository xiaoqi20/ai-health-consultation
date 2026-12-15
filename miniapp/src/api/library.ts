import type { PageResult } from '@/types/common'
import type {
  CreateHealthDocRequest,
  HealthDocDetailVO,
  HealthDocVO,
  HealthFileVO,
  QueryHealthDocsParams,
} from '@/types/library'
import { downloadAuthorizedFile, request, uploadFile } from '@/utils/http'

/** 分页查询健康资料列表 */
export function getHealthDocs(params: QueryHealthDocsParams = {}): Promise<PageResult<HealthDocVO>> {
  const query: Record<string, string | number> = {
    pageNum: params.pageNum ?? 1,
    pageSize: params.pageSize ?? 10,
  }
  const keyword = params.keyword?.trim()
  if (keyword) {
    query.keyword = keyword
  }
  if (params.docType) {
    query.docType = params.docType
  }
  if (params.recentMonths && params.recentMonths > 0) {
    query.recentMonths = params.recentMonths
  }
  return request<PageResult<HealthDocVO>, Record<string, string | number>>({
    url: '/api/app/library/docs',
    method: 'GET',
    data: query,
    hideErrorToast: true,
  })
}

/** 上传单个资料附件（PDF / JPG / PNG，最大 10MB） */
export function uploadLibraryFile(filePath: string, originalName?: string): Promise<HealthFileVO> {
  return uploadFile<HealthFileVO>({
    url: '/api/app/library/files/upload',
    filePath,
    name: 'file',
    formData: originalName ? { originalName } : undefined,
    hideErrorToast: true,
  })
}

/** 新建健康资料记录并绑定已上传附件 */
export function createHealthDoc(payload: CreateHealthDocRequest): Promise<HealthDocVO> {
  return request<HealthDocVO, CreateHealthDocRequest>({
    url: '/api/app/library/docs',
    method: 'POST',
    data: payload,
    showLoading: true,
  })
}

/** 查看健康资料详情 */
export function getHealthDocDetail(docId: number): Promise<HealthDocDetailVO> {
  return request<HealthDocDetailVO>({
    url: `/api/app/library/docs/${docId}`,
    method: 'GET',
    showLoading: true,
  })
}

/** 重新触发健康资料的多模态文本解析 */
export function reparseHealthDoc(docId: number): Promise<HealthDocDetailVO> {
  return request<HealthDocDetailVO>({
    url: `/api/app/library/docs/${docId}/reparse`,
    method: 'POST',
    showLoading: true,
  })
}

/** 删除健康资料及关联附件 */
export function deleteHealthDoc(docId: number): Promise<void> {
  return request<void>({
    url: `/api/app/library/docs/${docId}`,
    method: 'DELETE',
    showLoading: true,
  })
}

/** 通过鉴权下载接口获取临时文件路径用于本地预览或打开 */
export function downloadLibraryFile(previewUrl: string): Promise<string> {
  return downloadAuthorizedFile(previewUrl, true)
}
