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
  a.download = 'video-device-import-template.csv'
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
 * @param {{ disableDistortionRemap?: boolean }} [options] 畸变页切换设备后未本会话上传时传 true，预览不应用 remap。
 */
export function startDevicePreview(id, options = {}) {
  const params = {}
  if (options.disableDistortionRemap === true) {
    params.disableDistortionRemap = true
  }
  return request({
    url: `/video/device/${id}/preview/start`,
    method: 'post',
    params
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
