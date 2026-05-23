import request from '@/utils/request'

export function uploadCalibration(deviceId, file) {
  const form = new FormData()
  form.append('file', file)
  return request({
    url: '/demo/processing/calibration/upload',
    method: 'post',
    params: { deviceId },
    data: form
  })
}

export function getCalibrationStatus(deviceId) {
  return request({
    url: `/demo/processing/calibration/${deviceId}`,
    method: 'get'
  })
}

export function getBoundCalibrationDeviceIds() {
  return request({
    url: '/demo/processing/calibration/bound-device-ids',
    method: 'get'
  })
}

export function unbindCalibration(deviceId) {
  return request({
    url: `/demo/processing/calibration/${deviceId}`,
    method: 'delete'
  })
}

/** 已在「融合方案切换」中执行生效（isActive=1）且未禁用的方案，供视频融合页下拉选用 */
export function getFusionPlansActivated() {
  return request({
    url: '/demo/processing/fusion/plans-activated',
    method: 'get'
  })
}

/** 按方案前两路摄像机 FFmpeg 左右拼接 HLS；FFmpeg 冷启动较慢，单独放宽超时 */
export function startFusionStitchByPlan(data) {
  return request({
    url: '/demo/processing/fusion-stitch/start-by-plan',
    method: 'post',
    data,
    timeout: 120000
  })
}

export function stopFusionStitch() {
  return request({
    url: '/demo/processing/fusion-stitch/stop',
    method: 'post'
  })
}

/** 仅停止指定方案的融合拼接（其它方案继续出流，便于多方案 + 分发） */
export function stopFusionStitchByPlan(planId) {
  return request({
    url: '/demo/processing/fusion-stitch/stop-by-plan',
    method: 'post',
    params: { planId }
  })
}

/** 查询指定方案融合 FFmpeg 是否仍在运行（前端保活轮询） */
export function getFusionStitchStatus(planId) {
  return request({
    url: '/demo/processing/fusion-stitch/status',
    method: 'get',
    params: { planId }
  })
}
