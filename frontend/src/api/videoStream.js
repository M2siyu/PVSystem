import request from '@/utils/request'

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
