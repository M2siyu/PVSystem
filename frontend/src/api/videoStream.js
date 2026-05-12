import request from '@/utils/request'

/** @param {{ fusionPlanId: number }} data */
export function startDistributionService(data) {
  return request({
    url: '/stream/start',
    method: 'post',
    data: data && typeof data === 'object' ? data : {}
  })
}

export function listFusionPanoramas() {
  return request({
    url: '/stream/fusion-panoramas',
    method: 'get'
  })
}

export function stopDistributionService() {
  return request({
    url: '/stream/stop',
    method: 'post'
  })
}

export function getDistributionStatus() {
  return request({
    url: '/stream/status',
    method: 'get'
  })
}

export function getCurrentConnections() {
  return request({
    url: '/stream/connections',
    method: 'get'
  })
}

export function getBandwidthUsage() {
  return request({
    url: '/stream/bandwidth',
    method: 'get'
  })
}

export function getBitrateConfig() {
  return request({
    url: '/stream/config/bitrate',
    method: 'get'
  })
}

export function updateBitrateConfig(data) {
  return request({
    url: '/stream/config/bitrate',
    method: 'put',
    data
  })
}
