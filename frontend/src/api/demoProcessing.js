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

/** 融合方案配置中已激活（未禁用）的方案列表，供视频融合页选择 */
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
