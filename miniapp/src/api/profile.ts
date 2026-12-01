import type {
  AllergyItemVO,
  BasicInfoVO,
  ChronicDiseaseVO,
  CreateAllergyRequest,
  FamilyHistoryVO,
  HealthArchiveVO,
  SaveChronicDiseaseRequest,
  SaveFamilyHistoryRequest,
  UpdateBasicInfoRequest,
} from '@/types/profile'
import { request } from '@/utils/http'

/** 获取当前用户完整健康档案总览 */
export function getHealthArchive(): Promise<HealthArchiveVO> {
  return request<HealthArchiveVO>({
    url: '/api/app/profile',
    method: 'GET',
  })
}

/** 增量更新健康档案基本信息或 AI 档案读取授权 */
export function updateBasicInfo(data: UpdateBasicInfoRequest): Promise<BasicInfoVO> {
  return request<BasicInfoVO, UpdateBasicInfoRequest>({
    url: '/api/app/profile/basic',
    method: 'PUT',
    data,
  })
}

/** 新增过敏史标签 */
export function addAllergy(data: CreateAllergyRequest): Promise<AllergyItemVO> {
  return request<AllergyItemVO, CreateAllergyRequest>({
    url: '/api/app/profile/allergies',
    method: 'POST',
    data,
  })
}

/** 删除指定过敏史标签 */
export function deleteAllergy(id: number): Promise<null> {
  return request<null>({
    url: `/api/app/profile/allergies/${id}`,
    method: 'DELETE',
  })
}

/** 新增慢性病史记录 */
export function addChronicDisease(data: SaveChronicDiseaseRequest): Promise<ChronicDiseaseVO> {
  return request<ChronicDiseaseVO, SaveChronicDiseaseRequest>({
    url: '/api/app/profile/chronic',
    method: 'POST',
    data,
  })
}

/** 编辑慢性病史记录 */
export function updateChronicDisease(
  id: number,
  data: SaveChronicDiseaseRequest,
): Promise<ChronicDiseaseVO> {
  return request<ChronicDiseaseVO, SaveChronicDiseaseRequest>({
    url: `/api/app/profile/chronic/${id}`,
    method: 'PUT',
    data,
  })
}

/** 删除慢性病史记录 */
export function deleteChronicDisease(id: number): Promise<null> {
  return request<null>({
    url: `/api/app/profile/chronic/${id}`,
    method: 'DELETE',
  })
}

/** 新增家族病史记录 */
export function addFamilyHistory(data: SaveFamilyHistoryRequest): Promise<FamilyHistoryVO> {
  return request<FamilyHistoryVO, SaveFamilyHistoryRequest>({
    url: '/api/app/profile/family',
    method: 'POST',
    data,
  })
}

/** 编辑家族病史记录 */
export function updateFamilyHistory(
  id: number,
  data: SaveFamilyHistoryRequest,
): Promise<FamilyHistoryVO> {
  return request<FamilyHistoryVO, SaveFamilyHistoryRequest>({
    url: `/api/app/profile/family/${id}`,
    method: 'PUT',
    data,
  })
}

/** 删除家族病史记录 */
export function deleteFamilyHistory(id: number): Promise<null> {
  return request<null>({
    url: `/api/app/profile/family/${id}`,
    method: 'DELETE',
  })
}
