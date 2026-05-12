import request from '@/utils/request'
import axios from 'axios'
import { useAppStore } from '@/store'

function blobHeaders() {
  const appStore = useAppStore()
  const t = appStore.token?.trim()
  const headers = {}
  if (t) {
    headers.Authorization = t.startsWith('Bearer ') ? t : `Bearer ${t}`
  }
  return headers
}

export function getMonitorSummary() {
  return request({ url: '/monitor/device/summary', method: 'get' })
}

export function getDeviceStatusList() {
  return request({
    url: '/monitor/device/list',
    method: 'get'
  })
}

export function getDeviceStatusById(deviceId) {
  return request({
    url: `/monitor/device/detail/${deviceId}`,
    method: 'get'
  })
}

export function getServerResourceStatus() {
  return request({
    url: '/monitor/device/server/status',
    method: 'get'
  })
}

export function triggerHeartbeat() {
  return request({
    url: '/monitor/device/heartbeat',
    method: 'post'
  })
}

export function remoteReboot(deviceId, confirmPassword) {
  return request({
    url: `/monitor/device/${deviceId}/reboot`,
    method: 'post',
    data: { confirmPassword }
  })
}

export function getHealthScore() {
  return request({
    url: '/monitor/device/health',
    method: 'get'
  })
}

export function getAlarmList() {
  return request({
    url: '/monitor/device/alarm/list',
    method: 'get'
  })
}

export function confirmAlarm(alarmId) {
  return request({
    url: `/monitor/device/alarm/${alarmId}/confirm`,
    method: 'post'
  })
}

export function getAlarmHistory() {
  return request({
    url: '/monitor/device/alarm/history',
    method: 'get'
  })
}

export function getAlertRules() {
  return request({
    url: '/monitor/device/rules',
    method: 'get'
  })
}

export function saveAlertRules(data) {
  return request({
    url: '/monitor/device/rules',
    method: 'put',
    data
  })
}

export function getOperationLogs() {
  return request({
    url: '/monitor/device/operation-logs',
    method: 'get'
  })
}

function downloadBlob(blob, filename) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  URL.revokeObjectURL(url)
}

export async function exportAlarmsCsv() {
  const res = await axios.get('/api/v1/monitor/device/export/alarms', {
    responseType: 'blob',
    headers: blobHeaders()
  })
  downloadBlob(res.data, 'monitor-alarms.csv')
}

export async function exportRulesJson() {
  const res = await axios.get('/api/v1/monitor/device/export/rules', {
    responseType: 'blob',
    headers: blobHeaders()
  })
  downloadBlob(res.data, 'alert-rules.json')
}
