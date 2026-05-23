import request from '@/utils/request'

export function getFusionPlanList(params) {
  return request({
    url: '/fusion/plan/list',
    method: 'get',
    params
  })
}

export function getFusionPlanById(id) {
  return request({
    url: `/fusion/plan/${id}`,
    method: 'get'
  })
}

export function getActivePlan() {
  return request({
    url: '/fusion/plan/active',
    method: 'get'
  })
}

export function getEffectiveFusionPlans() {
  return request({
    url: '/fusion/plan/effective',
    method: 'get'
  })
}

export function addFusionPlan(data, operator) {
  const params = {}
  if (operator) params.operator = operator
  return request({
    url: '/fusion/plan',
    method: 'post',
    data,
    params
  })
}

export function updateFusionPlan(data, operator) {
  const params = {}
  if (operator) params.operator = operator
  return request({
    url: '/fusion/plan',
    method: 'put',
    data,
    params
  })
}

export function deleteFusionPlan(id, operator) {
  const params = {}
  if (operator) params.operator = operator
  return request({
    url: `/fusion/plan/${id}`,
    method: 'delete',
    params
  })
}

/** newName 可省略，由后端生成「原名+副本」唯一名称 */
/** @param {boolean} available true=已激活 false=禁用 */
export function setFusionPlanActivation(id, available, operator) {
  const params = { available }
  if (operator) params.operator = operator
  return request({
    url: `/fusion/plan/${id}/activation`,
    method: 'post',
    params
  })
}

export function copyFusionPlan(id, newName, operator) {
  const params = {}
  if (newName != null && String(newName).trim() !== '') params.newName = String(newName).trim()
  if (operator) params.operator = operator
  return request({
    url: `/fusion/plan/copy/${id}`,
    method: 'post',
    params
  })
}

/**
 * @param {number} planId
 * @param {number} switchMode 0 立即 / 1 平滑
 * @param {string} [operator]
 * @param {number} [smoothDurationSeconds] 平滑过渡秒数，省略则用方案配置或默认 3
 */
export function switchFusionPlan(planId, switchMode, operator, smoothDurationSeconds) {
  const params = { planId, switchMode }
  if (operator) params.operator = operator
  if (smoothDurationSeconds != null && smoothDurationSeconds !== '') {
    params.smoothDurationSeconds = smoothDurationSeconds
  }
  return request({
    url: '/fusion/plan/switch',
    method: 'post',
    params,
    timeout: 130000
  })
}

/**
 * @param {number[]} planIds
 * @param {number} switchMode 0 立即 / 1 平滑
 * @param {string} [operator]
 * @param {number} [smoothDurationSeconds]
 */
/**
 * @param {number[]} planIds
 * @param {string} [operator]
 */
export function deactivateFusionPlansBatch(planIds, operator) {
  const params = { planIds: (planIds || []).join(',') }
  if (operator) params.operator = operator
  return request({
    url: '/fusion/plan/switch/deactivate/batch',
    method: 'post',
    params
  })
}

export function switchFusionPlansBatch(planIds, switchMode, operator, smoothDurationSeconds) {
  const params = {
    planIds: (planIds || []).join(','),
    switchMode
  }
  if (operator) params.operator = operator
  if (smoothDurationSeconds != null && smoothDurationSeconds !== '') {
    params.smoothDurationSeconds = smoothDurationSeconds
  }
  return request({
    url: '/fusion/plan/switch/batch',
    method: 'post',
    params,
    timeout: 130000
  })
}

export function getSwitchHistory() {
  return request({
    url: '/fusion/plan/switch/history',
    method: 'get'
  })
}

/** 外部 REST 对接说明（管理员页展示，不含令牌） */
export function getSwitchExternalIntegration() {
  return request({
    url: '/fusion/plan/switch/external-integration',
    method: 'get'
  })
}

export function getFusionPlanOperationLogs() {
  return request({
    url: '/fusion/plan/operation/logs',
    method: 'get'
  })
}
