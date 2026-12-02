import type {
  BindDeviceRequest,
  DeviceCatalogTabKey,
  DeviceCatalogVO,
  DeviceSyncResultVO,
  RenameDeviceRequest,
  SyncDeviceRequest,
  UpdateDeviceConnectionRequest,
  UserDeviceVO,
} from '@/types/device'
import { request } from '@/utils/http'

/** 检索兼容智能监测设备目录 */
export function getDeviceCatalog(
  category: DeviceCatalogTabKey | 'ALL' = 'RECOMMENDED',
  keyword = '',
): Promise<DeviceCatalogVO[]> {
  return request<DeviceCatalogVO[]>({
    url: '/api/app/devices/catalog',
    method: 'GET',
    data: {
      category,
      keyword: keyword.trim(),
    },
  })
}

/** 查询当前用户已绑定的监测设备列表 */
export function getUserDevices(): Promise<UserDeviceVO[]> {
  return request<UserDeviceVO[]>({
    url: '/api/app/devices',
    method: 'GET',
  })
}

/** 查询当前用户单个监测设备详情 */
export function getUserDeviceDetail(id: number): Promise<UserDeviceVO> {
  return request<UserDeviceVO>({
    url: `/api/app/devices/${id}`,
    method: 'GET',
  })
}

/** 绑定并尝试连接兼容智能监测设备 */
export function bindDevice(data: BindDeviceRequest): Promise<UserDeviceVO> {
  return request<UserDeviceVO>({
    url: '/api/app/devices/bind',
    method: 'POST',
    data: data as unknown as Record<string, unknown>,
  })
}

/** 重命名已绑定监测设备 */
export function renameDevice(id: number, data: RenameDeviceRequest): Promise<UserDeviceVO> {
  return request<UserDeviceVO>({
    url: `/api/app/devices/${id}/rename`,
    method: 'PUT',
    data: data as unknown as Record<string, unknown>,
  })
}

/** 切换已绑定监测设备的连接状态（连接或断开） */
export function updateDeviceConnection(
  id: number,
  data: UpdateDeviceConnectionRequest,
): Promise<UserDeviceVO> {
  return request<UserDeviceVO>({
    url: `/api/app/devices/${id}/connection`,
    method: 'PUT',
    data: data as unknown as Record<string, unknown>,
  })
}

/** 同步已连接设备最新数据并评估健康预警 */
export function syncDeviceData(
  id: number,
  data: SyncDeviceRequest = {},
): Promise<DeviceSyncResultVO> {
  return request<DeviceSyncResultVO>({
    url: `/api/app/devices/${id}/sync`,
    method: 'POST',
    data: data as unknown as Record<string, unknown>,
  })
}

/** 删除已绑定监测设备（可选是否同步删除关联历史指标记录） */
export function deleteDevice(id: number, deleteHistoryData = false): Promise<void> {
  return request<void>({
    url: `/api/app/devices/${id}?deleteHistoryData=${deleteHistoryData ? 'true' : 'false'}`,
    method: 'DELETE',
  })
}
