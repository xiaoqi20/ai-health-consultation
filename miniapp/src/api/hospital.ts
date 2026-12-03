import type { HospitalListVO, QueryHospitalsParams } from '@/types/hospital'
import { request } from '@/utils/http'

/** 查询附近医院列表与距离（支持无定位按城市或关键词回退筛选） */
export function getNearbyHospitals(params: QueryHospitalsParams = {}): Promise<HospitalListVO> {
  const queryData: Record<string, unknown> = {
    city: params.city ?? '',
    keyword: (params.keyword ?? '').trim(),
    page: params.page ?? 1,
    pageSize: params.pageSize ?? 10,
  }
  if (typeof params.latitude === 'number' && typeof params.longitude === 'number') {
    queryData.latitude = params.latitude
    queryData.longitude = params.longitude
  }
  return request<HospitalListVO>({
    url: '/api/app/hospitals',
    method: 'GET',
    data: queryData,
  })
}
