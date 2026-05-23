import axios from 'axios'
import request from '@/utils/request'
import { useAppStore } from '@/store'

export function getDeviceList(params) {
  return request({
    url: '/video/device/list',
    method: 'get',
    params
  })
}

export function getDeviceById(id) {
  return request({
    url: `/video/device/${id}`,
    method: 'get'
  })
}

export function addDevice(data) {
  return request({
    url: '/video/device',
    method: 'post',
    data
  })
}

export function updateDevice(data) {
  return request({
    url: '/video/device',
    method: 'put',
    data
  })
}

export function deleteDevice(id) {
  return request({
    url: `/video/device/${id}`,
    method: 'delete'
  })
}

export function batchImportDevices(data) {
  return request({
    url: '/video/device/batch',
    method: 'post',
    data
  })
}

/** 上传 CSV 批量导入（与后端模板列一致） */
export function batchImportCsv(file) {
  const formData = new FormData()
  formData.append('file', file)
  return request({
    url: '/video/device/batch/csv',
    method: 'post',
    data: formData
  })
}

/** 下载 CSV 模板（绕过 JSON 响应拦截器，使用 Blob） */
export async function downloadDeviceImportTemplate() {
  const appStore = useAppStore()
  const headers = {}
  if (appStore.token) {
    const t = appStore.token.trim()
    headers.Authorization = t.startsWith('Bearer ') ? t : `Bearer ${t}`
  }
  const res = await axios.get('/api/v1/video/device/import/template', {
    responseType: 'blob',
    headers
  })
  const blob = res.data
  const url = window.URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = '设备导入模板.csv'
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  window.URL.revokeObjectURL(url)
}

export function getDeviceStatusSummary() {
  return request({
    url: '/video/device/status/summary',
    method: 'get'
  })
}

export function deviceHeartbeat(id) {
  return request({
    url: `/video/device/${id}/heartbeat`,
    method: 'post'
  })
}

/**
 * @param {number|string} id
 * @param {{ disableDistortionRemap?: boolean }} [options] 为 true 时预览不应用畸变 remap（该设备无有效绑定标定时使用）。
 */
export function startDevicePreview(id, options = {}) {
  const params = {}
  if (options.disableDistortionRemap === true) {
    params.disableDistortionRemap = true
  }
  return request({
    url: `/video/device/${id}/preview/start`,
    method: 'post',
    params,
    // 后端需等 FFmpeg 推流 + ZLM 出 m3u8，可能超过默认 30s
    timeout: 120000
  })
}

export function stopDevicePreview(id) {
  return request({
    url: `/video/device/${id}/preview/stop`,
    method: 'post'
  })
}

export function getDevicePreviewStatus(id) {
  return request({
    url: `/video/device/${id}/preview/status`,
    method: 'get'
  })
}
