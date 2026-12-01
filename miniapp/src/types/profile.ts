/** 性别枚举（与数据库 health_profile.gender 对齐） */
export type GenderCode = 'UNKNOWN' | 'MALE' | 'FEMALE'

/** 血型枚举（与数据库 health_profile.blood_type 对齐） */
export type BloodTypeCode = 'UNKNOWN' | 'A' | 'B' | 'AB' | 'O'

/** 家庭成员关系枚举（与数据库 health_family_history.relation 对齐） */
export type FamilyRelationCode = 'FATHER' | 'MOTHER' | 'SIBLING' | 'GRANDPARENT' | 'OTHER'

/** 性别中文标签映射 */
export const GENDER_LABELS: Record<GenderCode, string> = {
  UNKNOWN: '未填写',
  MALE: '男',
  FEMALE: '女',
}

/** 血型中文标签映射 */
export const BLOOD_TYPE_LABELS: Record<BloodTypeCode, string> = {
  UNKNOWN: '未填写',
  A: 'A型',
  B: 'B型',
  AB: 'AB型',
  O: 'O型',
}

/** 家庭成员关系中文标签映射 */
export const FAMILY_RELATION_LABELS: Record<FamilyRelationCode, string> = {
  FATHER: '父亲',
  MOTHER: '母亲',
  SIBLING: '兄弟姐妹',
  GRANDPARENT: '祖父母/外祖父母',
  OTHER: '其他',
}

/** 家庭成员关系选项列表（用于滚轮选择器） */
export const FAMILY_RELATION_OPTIONS: Array<{ code: FamilyRelationCode; label: string }> = [
  { code: 'FATHER', label: '父亲' },
  { code: 'MOTHER', label: '母亲' },
  { code: 'SIBLING', label: '兄弟姐妹' },
  { code: 'GRANDPARENT', label: '祖父母/外祖父母' },
  { code: 'OTHER', label: '其他' },
]

/** 健康档案基本信息视图 */
export interface BasicInfoVO {
  realName: string
  gender: GenderCode
  bloodType: BloodTypeCode
  heightCm: number | null
  weightKg: number | null
  aiReadAuthorized: boolean
}

/** 更新健康档案基本信息请求体 */
export interface UpdateBasicInfoRequest {
  realName?: string
  gender?: GenderCode
  bloodType?: BloodTypeCode
  heightCm?: number
  weightKg?: number
  aiReadAuthorized?: boolean
}

/** 过敏史标签视图 */
export interface AllergyItemVO {
  id: number
  allergenName: string
}

/** 新增过敏史请求体 */
export interface CreateAllergyRequest {
  allergenName: string
}

/** 慢性病史视图 */
export interface ChronicDiseaseVO {
  id: number
  diseaseName: string
  diagnosedYear: number
  remark: string
}

/** 新增或编辑慢性病史请求体 */
export interface SaveChronicDiseaseRequest {
  diseaseName: string
  diagnosedYear: number
  remark?: string
}

/** 家族病史视图 */
export interface FamilyHistoryVO {
  id: number
  relation: FamilyRelationCode
  diseaseName: string
  note: string
}

/** 新增或编辑家族病史请求体 */
export interface SaveFamilyHistoryRequest {
  relation: FamilyRelationCode
  diseaseName: string
  note?: string
}

/** 完整健康档案总览视图 */
export interface HealthArchiveVO {
  basicInfo: BasicInfoVO
  allergies: AllergyItemVO[]
  chronicDiseases: ChronicDiseaseVO[]
  familyHistories: FamilyHistoryVO[]
}

/** 格式化性别文案 */
export function formatGender(gender?: GenderCode | null): string {
  if (!gender) return '未填写'
  return GENDER_LABELS[gender] ?? '未填写'
}

/** 格式化血型文案 */
export function formatBloodType(bloodType?: BloodTypeCode | null): string {
  if (!bloodType) return '未填写'
  return BLOOD_TYPE_LABELS[bloodType] ?? '未填写'
}

/** 格式化身高文案（cm） */
export function formatHeight(heightCm?: number | null): string {
  if (heightCm === null || heightCm === undefined) return '未填写'
  return `${Number(heightCm)}cm`
}

/** 格式化体重文案（kg） */
export function formatWeight(weightKg?: number | null): string {
  if (weightKg === null || weightKg === undefined) return '未填写'
  return `${Number(weightKg)}kg`
}

/** 格式化家庭成员关系文案 */
export function formatRelation(relation?: FamilyRelationCode | null): string {
  if (!relation) return '其他'
  return FAMILY_RELATION_LABELS[relation] ?? '其他'
}
