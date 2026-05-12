import request from '@/utils/request'

/** 管理员：分页查询融合点坐标 API 调用日志 */
export function getFusionCoordinateCallLogs(params) {
  return request({
    url: '/fusion/point/coordinate-call-logs',
    method: 'get',
    params
  })
}
