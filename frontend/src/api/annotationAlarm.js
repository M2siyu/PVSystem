import request from '@/utils/request'
import axios from 'axios'
import { useAppStore } from '@/store'

function bearerHeaders() {
  const store = useAppStore()
  const headers = {}
  if (store.token) {
    const t = store.token.trim()
    headers.Authorization = t.startsWith('Bearer ') ? t : `Bearer ${t}`
  }
  return headers
}

/** 开发环境走 Vite 代理：同源 /api/v1 */
function apiBase() {
  return `${window.location.origin}/api/v1`
}

export function getAnnotationList() {
  return request({
    url: '/annotation/list',
    method: 'get'
  })
}

export function getAnnotationById(id) {
  return request({
    url: `/annotation/${id}`,
    method: 'get'
  })
}

export function refreshAnnotationDynamicDemo(id) {
  return request({
    url: `/annotation/${id}/dynamic-demo`,
    method: 'get'
  })
}

export function addAnnotation(data) {
  return request({
    url: '/annotation',
    method: 'post',
    data
  })
}

export function updateAnnotation(data) {
  return request({
    url: '/annotation',
    method: 'put',
    data
  })
}

export function deleteAnnotation(id) {
  return request({
    url: `/annotation/${id}`,
    method: 'delete'
  })
}

export function batchImportAnnotations(data) {
  return request({
    url: '/annotation/batch',
    method: 'post',
    data
  })
}

export function batchDeleteAnnotations(ids) {
  return request({
    url: '/annotation/batch-delete',
    method: 'post',
    data: ids
  })
}

export function importAnnotationsCsv(file) {
  const fd = new FormData()
  fd.append('file', file)
  return request({
    url: '/annotation/import/csv',
    method: 'post',
    data: fd
  })
}

export function importAnnotationsXlsx(file) {
  const fd = new FormData()
  fd.append('file', file)
  return request({
    url: '/annotation/import/xlsx',
    method: 'post',
    data: fd
  })
}

export async function downloadAnnotationsCsv() {
  const res = await axios.get(`${apiBase()}/annotation/export/csv`, {
    responseType: 'blob',
    headers: bearerHeaders()
  })
  triggerBlobDownload(res.data, 'annotations_export.csv')
}

export async function downloadAnnotationsXlsx() {
  const res = await axios.get(`${apiBase()}/annotation/export/xlsx`, {
    responseType: 'blob',
    headers: bearerHeaders()
  })
  triggerBlobDownload(res.data, 'annotations_export.xlsx')
}

function triggerBlobDownload(blob, filename) {
  const url = window.URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  window.URL.revokeObjectURL(url)
}

export function receiveExternalAlarm(data) {
  return request({
    url: '/annotation/alarm/receive',
    method: 'post',
    data
  })
}

export function getActiveAlarms() {
  return request({
    url: '/annotation/alarm/active',
    method: 'get'
  })
}

export function pageAlarms(params) {
  return request({
    url: '/annotation/alarm/page',
    method: 'get',
    params
  })
}

export function confirmAlarm(alarmId, user, handleResult) {
  return request({
    url: `/annotation/alarm/${alarmId}/confirm`,
    method: 'post',
    data: { user, handleResult }
  })
}

export function pageAnnotationLogs(params) {
  return request({
    url: '/annotation/logs/page',
    method: 'get',
    params
  })
}

export function createAnnotationLog(data) {
  return request({
    url: '/annotation/logs',
    method: 'post',
    data
  })
}

export function updateAnnotationLog(data) {
  return request({
    url: '/annotation/logs',
    method: 'put',
    data
  })
}

export function deleteAnnotationLog(id) {
  return request({
    url: `/annotation/logs/${id}`,
    method: 'delete'
  })
}

export async function downloadAnnotationLogsTsv(params) {
  const res = await axios.get(`${apiBase()}/annotation/logs/export`, {
    responseType: 'blob',
    headers: bearerHeaders(),
    params
  })
  triggerBlobDownload(res.data, 'annotation_alarm_logs.tsv')
}

export function importAnnotationLogsTsv(file) {
  const fd = new FormData()
  fd.append('file', file)
  return request({
    url: '/annotation/logs/import',
    method: 'post',
    data: fd
  })
}
