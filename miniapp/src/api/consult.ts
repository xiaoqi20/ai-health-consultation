import type { ConsultHomeVO } from '@/types/consult'
import { request } from '@/utils/http'

/** 获取问一问首页推荐提问、预警摘要与每日药物小常识 */
export function getConsultHome(): Promise<ConsultHomeVO> {
  return request<ConsultHomeVO>({
    url: '/api/app/consult/home',
    method: 'GET',
  })
}
