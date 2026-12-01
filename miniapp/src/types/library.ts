/** 健康资料类型编码（与后端 health_doc.doc_type 对齐） */
export type HealthDocType =
  | 'OUTPATIENT'
  | 'INPATIENT'
  | 'EXAM_REPORT'
  | 'LAB_REPORT'
  | 'PRESCRIPTION'
  | 'OTHER'

/** OCR 解析状态编码（与后端 health_doc.ocr_status 对齐） */
export type OcrStatus = 'NONE' | 'PENDING' | 'SUCCESS' | 'FAILED'

/** 资料库类型选项 */
export interface HealthDocTypeOption {
  value: HealthDocType
  label: string
}

/** 资料库可选类型清单 */
export const HEALTH_DOC_TYPE_OPTIONS: HealthDocTypeOption[] = [
  { value: 'OUTPATIENT', label: '门诊病历' },
  { value: 'INPATIENT', label: '住院病历' },
  { value: 'EXAM_REPORT', label: '检查报告' },
  { value: 'LAB_REPORT', label: '检验报告' },
  { value: 'PRESCRIPTION', label: '处方单' },
  { value: 'OTHER', label: '其他资料' },
]

/** 附件文件视图（对应后端 HealthFileVO） */
export interface HealthFileVO {
  fileId: number
  fileName: string
  fileType: 'pdf' | 'jpg' | 'png'
  mimeType: string
  fileSize: number
  previewUrl: string
}

/** 健康资料列表项视图（对应后端 HealthDocVO） */
export interface HealthDocVO {
  id: number
  title: string
  docType: HealthDocType
  docTypeLabel: string
  visitDate: string
  remark: string
  ocrStatus: OcrStatus
  createdAt: string
  files: HealthFileVO[]
}

/** 健康资料详情视图（对应后端 HealthDocDetailVO） */
export interface HealthDocDetailVO extends HealthDocVO {
  ocrText: string
  ocrDisclaimer: string
}

/** 分页检索资料查询参数 */
export interface QueryHealthDocsParams {
  keyword?: string
  docType?: HealthDocType
  recentMonths?: number
  pageNum?: number
  pageSize?: number
}

/** 新建健康资料请求入参（对应后端 CreateHealthDocDTO） */
export interface CreateHealthDocRequest {
  docType: HealthDocType
  visitDate: string
  title?: string
  remark?: string
  fileIds: number[]
}

const DOC_TYPE_LABEL_MAP: Record<HealthDocType, string> = {
  OUTPATIENT: '门诊病历',
  INPATIENT: '住院病历',
  EXAM_REPORT: '检查报告',
  LAB_REPORT: '检验报告',
  PRESCRIPTION: '处方单',
  OTHER: '其他资料',
}

const OCR_STATUS_LABEL_MAP: Record<OcrStatus, string> = {
  NONE: '未提取文本',
  PENDING: '文本提取中',
  SUCCESS: '已提取辅助文本',
  FAILED: '文本提取失败',
}

/** 获取资料类型中文名称 */
export function getDocTypeLabel(docType: HealthDocType | string): string {
  return DOC_TYPE_LABEL_MAP[docType as HealthDocType] || '其他资料'
}

/** 获取 OCR 状态中文说明 */
export function getOcrStatusLabel(status: OcrStatus | string): string {
  return OCR_STATUS_LABEL_MAP[status as OcrStatus] || '未提取文本'
}

/** 格式化文件大小 */
export function formatFileSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
}

/** 汇总资料卡底部展示的附件描述 */
export function summarizeFiles(files: HealthFileVO[]): string {
  if (!files || files.length === 0) return '暂无附件'
  const pdfCount = files.filter((f) => f.fileType === 'pdf').length
  const imgCount = files.length - pdfCount
  if (pdfCount > 0 && imgCount > 0) {
    return `图片 x${imgCount} · PDF x${pdfCount}`
  }
  if (pdfCount > 0) {
    return `PDF 文档 x${pdfCount}`
  }
  return `图片文件 x${imgCount}`
}
