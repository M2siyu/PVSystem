<template>
  <div class="fusion-switch">
    <el-alert
      title="RX-FR2.2 融合方案切换"
      type="info"
      show-icon
      :closable="false"
      class="mb-16"
      description="勾选方案后可批量「执行生效」或「执行失效」；允许多方案同时生效，也允许全部失效后无任何生效方案。未生效且已禁用的项不可勾选生效；仅已生效项可勾选失效。操作记录写入 fusion_switch_history。外部业务系统可通过下方 REST 接口按方案 ID 自动生效，无需管理员手动操作。"
    />

    <el-card v-if="externalApi" class="mb-16 external-api-card">
      <template #header>
        <div class="external-api-header">
          <span>外部系统对接（REST）</span>
          <el-tag :type="externalApi.apiEnabled ? 'success' : 'danger'" size="small">
            {{ externalApi.apiEnabled ? '管理服务已启用' : '未配置令牌' }}
          </el-tag>
        </div>
      </template>
      <p class="external-api-desc">
        外部系统向本服务发起 HTTP 请求即可对<strong>已激活</strong>的融合方案执行生效；历史记录中触发来源为 API。
      </p>
      <el-descriptions :column="1" border size="small" class="external-api-desc-table">
        <el-descriptions-item label="请求方式">POST</el-descriptions-item>
        <el-descriptions-item label="完整路径">
          <code>{{ externalApiBaseUrl }}{{ externalApi.switchEndpointPath }}</code>
        </el-descriptions-item>
        <el-descriptions-item :label="externalApi.tokenHeaderName">
          与配置项一致（{{ externalApi.tokenConfigHint }}）
        </el-descriptions-item>
        <el-descriptions-item :label="externalApi.callerIdHeaderName + '（可选）'">
          调用方标识，写入历史「操作人」
        </el-descriptions-item>
        <el-descriptions-item label="请求体 JSON">
          <code>{{ externalApi.requestBodyExample }}</code>
          <span class="hint-inline"> planId 为下表方案 ID；smoothDurationSeconds 为平滑秒数（1～120），传入后自动平滑生效</span>
        </el-descriptions-item>
      </el-descriptions>
      <div class="external-api-curl">
        <span class="label">示例（curl）</span>
        <el-input
          type="textarea"
          :model-value="externalCurlExample"
          readonly
          :autosize="{ minRows: 6, maxRows: 10 }"
        />
        <el-button size="small" class="copy-btn" @click="copyCurlExample">复制示例</el-button>
      </div>
    </el-card>

      <el-card>
        <template #header>
          <div class="card-header-row">
            <span>融合方案切换</span>
            <span class="auto-refresh-hint">每 5 秒自动刷新 · 外部 API 触发后自动更新</span>
            <el-button size="small" :loading="loading" :disabled="executing" @click="loadData">
              刷新
            </el-button>
          </div>
        </template>

      <el-row :gutter="20">
        <el-col :span="8">
          <el-card class="plan-card" shadow="hover">
            <template #header>
              <div class="plan-header">
                <span>已生效方案</span>
                <el-tag type="success">{{ effectivePlans.length }} 个</el-tag>
              </div>
            </template>
            <div v-if="effectivePlans.length" class="effective-list">
              <div
                v-for="p in effectivePlans"
                :key="p.id"
                class="effective-item"
              >
                <h4>{{ p.planName }}</h4>
                <p class="meta">{{ p.planType }} · {{ formatPlanSummary(p) }}</p>
              </div>
            </div>
            <el-empty v-else description="当前无生效方案（允许此状态），可在右侧勾选后执行生效" />
          </el-card>
        </el-col>

        <el-col :span="16">
          <el-card>
            <template #header>
              <span>全部已配置方案</span>
              <span class="sub-hint">可勾选未生效方案执行生效，或勾选已生效方案执行失效</span>
            </template>
            <el-table
              ref="planTableRef"
              :data="planList"
              stripe
              v-loading="loading"
              row-key="id"
              @selection-change="onSelectionChange"
            >
              <el-table-column type="selection" width="48" :selectable="rowSelectable" />
              <el-table-column prop="id" label="方案ID" width="80" />
              <el-table-column prop="planName" label="方案名称" min-width="140" />
              <el-table-column label="配置概要" min-width="180">
                <template #default="{ row }">
                  {{ formatPlanSummary(row) }}
                </template>
              </el-table-column>
              <el-table-column prop="planType" label="类型" width="100" />
              <el-table-column label="配置状态" width="92">
                <template #default="{ row }">
                  <el-tag :type="isPlanConfigAvailable(row) ? 'success' : 'info'" size="small">
                    {{ isPlanConfigAvailable(row) ? '已激活' : '禁用' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="生效状态" width="92">
                <template #default="{ row }">
                  <el-tag :type="row.isActive === 1 ? 'success' : 'warning'" size="small">
                    {{ row.isActive === 1 ? '已生效' : '未生效' }}
                  </el-tag>
                </template>
              </el-table-column>
            </el-table>

            <div class="switch-actions">
              <div class="switch-actions-row">
                <span class="label">已勾选</span>
                <span class="value">{{ selectionSummary }}</span>
              </div>
              <div class="switch-actions-row">
                <span class="label">生效模式</span>
                <el-radio-group v-model="switchMode">
                  <el-radio :label="0">立即生效</el-radio>
                  <el-radio :label="1">平滑生效（Demo 示意过渡）</el-radio>
                </el-radio-group>
              </div>
              <div v-if="switchMode === 1" class="switch-actions-row smooth-row">
                <span class="label">平滑时长（秒）</span>
                <el-input-number
                  v-model="smoothSeconds"
                  :min="1"
                  :max="120"
                  :step="1"
                  controls-position="right"
                />
                <span class="hint">批量生效时仅示意一次过渡；可覆盖（1～120）</span>
              </div>
              <div class="switch-actions-buttons">
                <el-button
                  type="primary"
                  :disabled="!canApplyEffective || executing"
                  :loading="executing"
                  @click="handleApplyEffective"
                >
                  执行生效
                </el-button>
                <el-button
                  type="danger"
                  plain
                  :disabled="!canApplyDeactivate || executing"
                  :loading="executing"
                  @click="handleApplyDeactivate"
                >
                  执行失效
                </el-button>
                <el-button :disabled="!selectedRows.length || executing" @click="clearSelection">
                  清空勾选
                </el-button>
              </div>
            </div>
          </el-card>
        </el-col>
      </el-row>

      <el-divider />

      <el-card>
        <template #header>
          <span>生效 / 失效历史记录</span>
        </template>
        <el-table :data="historyList" stripe max-height="420">
          <el-table-column prop="time" label="操作时间" width="178" />
          <el-table-column prop="triggerSource" label="触发" width="88">
            <template #default="{ row }">
              {{ row.triggerSource === 'API' ? 'API' : '手动' }}
            </template>
          </el-table-column>
          <el-table-column prop="operator" label="操作人/调用方" min-width="140" />
          <el-table-column prop="targetPlanId" label="方案ID" width="88" />
          <el-table-column prop="targetPlan" label="目标方案" min-width="140" />
          <el-table-column prop="switchMode" label="模式" width="100" />
          <el-table-column prop="smoothDurationSec" label="平滑秒数" width="92">
            <template #default="{ row }">
              {{ row.smoothDurationSec != null ? row.smoothDurationSec : '—' }}
            </template>
          </el-table-column>
          <el-table-column prop="result" label="结果" width="88">
            <template #default="{ row }">
              <el-tag :type="row.result === '成功' ? 'success' : 'danger'">{{ row.result }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="detail" label="说明" min-width="200" show-overflow-tooltip />
        </el-table>
      </el-card>
    </el-card>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, nextTick } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAppStore } from '@/store'
import {
  getFusionPlanList,
  getEffectiveFusionPlans,
  switchFusionPlansBatch,
  deactivateFusionPlansBatch,
  getSwitchHistory,
  getSwitchExternalIntegration
} from '@/api/fusionPlan'

const appStore = useAppStore()
const planTableRef = ref(null)
const effectivePlans = ref([])
const planList = ref([])
const historyList = ref([])
const loading = ref(false)
const executing = ref(false)
const selectedRows = ref([])
const switchMode = ref(0)
const smoothSeconds = ref(3)
const externalApi = ref(null)

const POLL_INTERVAL_MS = 5000
let pollTimer = null

const externalApiBaseUrl = computed(() => {
  const fromServer = externalApi.value?.apiBaseUrl
  if (fromServer) return String(fromServer).replace(/\/$/, '')
  return 'http://localhost:8080'
})

const externalCurlExample = computed(() => {
  if (!externalApi.value) return ''
  const path = externalApi.value.switchEndpointPath || '/api/v1/mgmt/fusion/plan/switch'
  const url = `${externalApiBaseUrl.value}${path}`
  const body = externalApi.value.requestBodyExample || '{"planId":1,"smoothDurationSeconds":5}'
  return `curl -X POST "${url}" \\
  -H "Content-Type: application/json" \\
  -H "${externalApi.value.tokenHeaderName}: <管理服务令牌>" \\
  -H "${externalApi.value.callerIdHeaderName}: 外部系统A" \\
  -d '${body}'`
})

async function copyCurlExample() {
  const text = externalCurlExample.value
  if (!text) return
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制 curl 示例')
  } catch {
    ElMessage.warning('复制失败，请手动选择文本复制')
  }
}

const pendingSelection = computed(() =>
  selectedRows.value.filter((row) => isPlanConfigAvailable(row) && row.isActive !== 1)
)

const effectiveSelection = computed(() =>
  selectedRows.value.filter((row) => row.isActive === 1)
)

const canApplyEffective = computed(() => pendingSelection.value.length > 0)
const canApplyDeactivate = computed(() => effectiveSelection.value.length > 0)

const selectionSummary = computed(() => {
  if (!selectedRows.value.length) {
    return '请勾选方案：未生效且已激活的可执行生效；已生效的可执行失效'
  }
  const parts = []
  const pending = pendingSelection.value
  const effective = effectiveSelection.value
  if (pending.length) {
    parts.push(`待生效 ${pending.length} 项：${pending.map((r) => r.planName).join('、')}`)
  }
  if (effective.length) {
    parts.push(`待失效 ${effective.length} 项：${effective.map((r) => r.planName).join('、')}`)
  }
  if (!parts.length) {
    return '当前勾选项无法执行生效或失效，请重新选择'
  }
  return parts.join('；')
})

function formatPlanSummary(row) {
  if (!row) return '-'
  const res = row.outputResolution || '-'
  const fps = row.outputFrameRate != null ? `${row.outputFrameRate}fps` : '-'
  const br = row.outputBitrate != null ? `${row.outputBitrate}kbps` : '-'
  return `${res} / ${fps} / ${br}`
}

function isPlanConfigAvailable(row) {
  return row && row.enabled !== 0
}

function rowSelectable(row) {
  if (!row) return false
  if (row.isActive === 1) return true
  return isPlanConfigAvailable(row)
}

function onSelectionChange(rows) {
  selectedRows.value = rows || []
}

function clearSelection() {
  planTableRef.value?.clearSelection?.()
  selectedRows.value = []
}

const handleApplyEffective = async () => {
  const targets = pendingSelection.value
  if (!targets.length) return
  const modeName = switchMode.value === 0 ? '立即生效' : '平滑生效'
  const names = targets.map((r) => r.planName).join('、')
  let extra = ''
  if (switchMode.value === 1) {
    extra = `；平滑过渡约 ${smoothSeconds.value} 秒（批量仅示意一次）`
  }
  try {
    await ElMessageBox.confirm(
      `确认对以下 ${targets.length} 个方案执行「${modeName}」吗？\n${names}\n\n生效后可在视频融合拼接模块选用。${extra}`,
      '批量融合方案生效',
      {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    executing.value = true
    const operator = appStore.userInfo?.username || 'admin'
    const smoothParam = switchMode.value === 1 ? smoothSeconds.value : undefined
    const res = await switchFusionPlansBatch(
      targets.map((r) => r.id),
      switchMode.value,
      operator,
      smoothParam
    )
    const data = res.data || {}
    const msg = data.message || '批量生效完成'
    if (data.failedCount > 0) {
      ElMessage.warning(msg)
    } else {
      ElMessage.success(msg)
    }
    clearSelection()
    await loadData()
  } catch (error) {
    if (error !== 'cancel') {
      console.error(error)
    }
  } finally {
    executing.value = false
  }
}

const handleApplyDeactivate = async () => {
  const targets = effectiveSelection.value
  if (!targets.length) return
  const names = targets.map((r) => r.planName).join('、')
  const willEmpty =
    effectivePlans.value.length > 0 &&
    targets.length >= effectivePlans.value.length &&
    targets.every((t) => effectivePlans.value.some((p) => p.id === t.id))
  let emptyHint = ''
  if (willEmpty && targets.length === effectivePlans.value.length) {
    emptyHint = '\n\n失效后将无任何生效方案（系统允许此状态）。'
  }
  try {
    await ElMessageBox.confirm(
      `确认对以下 ${targets.length} 个方案执行「失效」吗？\n${names}\n\n失效后将无法在视频融合拼接模块选用。${emptyHint}`,
      '批量融合方案失效',
      {
        confirmButtonText: '确定失效',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    executing.value = true
    const operator = appStore.userInfo?.username || 'admin'
    const res = await deactivateFusionPlansBatch(
      targets.map((r) => r.id),
      operator
    )
    const data = res.data || {}
    const msg = data.message || '批量失效完成'
    if (data.failedCount > 0) {
      ElMessage.warning(msg)
    } else {
      ElMessage.success(msg)
    }
    clearSelection()
    await loadData()
  } catch (error) {
    if (error !== 'cancel') {
      console.error(error)
    }
  } finally {
    executing.value = false
  }
}

const defaultExternalApi = () => ({
  apiEnabled: false,
  apiBaseUrl: 'http://localhost:8080',
  switchEndpointPath: '/api/v1/mgmt/fusion/plan/switch',
  tokenHeaderName: 'X-PV-Mgmt-Token',
  callerIdHeaderName: 'X-External-Caller-Id',
  requestBodyExample: '{"planId":1,"smoothDurationSeconds":5}',
  tokenConfigHint: 'pv.management.api-token / PV_MGMT_TOKEN'
})

/**
 * @param {{ silent?: boolean, includeIntegration?: boolean }} options
 * silent：轮询时不全屏 loading、不清空勾选
 */
const refreshSwitchData = async (options = {}) => {
  const { silent = false, includeIntegration = false } = options
  if (executing.value) return
  if (!silent) loading.value = true
  try {
    const requests = [
      getFusionPlanList({}),
      getSwitchHistory(),
      getEffectiveFusionPlans()
    ]
    if (includeIntegration) {
      requests.push(getSwitchExternalIntegration().catch(() => ({ data: null })))
    }
    const results = await Promise.all(requests)
    const planRes = results[0]
    const historyRes = results[1]
    const effectiveRes = results[2]
    if (includeIntegration) {
      const integrationRes = results[3]
      externalApi.value = integrationRes?.data || defaultExternalApi()
    }
    planList.value = planRes.data || []
    historyList.value = historyRes.data || []
    effectivePlans.value = effectiveRes.data || []
    if (!silent) {
      await nextTick()
      clearSelection()
    }
  } catch (error) {
    console.error(error)
  } finally {
    if (!silent) loading.value = false
  }
}

const loadData = () => refreshSwitchData({ includeIntegration: true })

function onVisibilityRefresh() {
  if (document.visibilityState === 'visible') {
    refreshSwitchData({ silent: true })
  }
}

onMounted(() => {
  loadData()
  pollTimer = window.setInterval(() => {
    if (document.visibilityState === 'visible') {
      refreshSwitchData({ silent: true })
    }
  }, POLL_INTERVAL_MS)
  document.addEventListener('visibilitychange', onVisibilityRefresh)
})

onUnmounted(() => {
  if (pollTimer != null) {
    clearInterval(pollTimer)
    pollTimer = null
  }
  document.removeEventListener('visibilitychange', onVisibilityRefresh)
})
</script>

<style scoped>
.mb-16 {
  margin-bottom: 16px;
}

.card-header-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}

.auto-refresh-hint {
  flex: 1;
  font-size: 12px;
  color: rgba(200, 212, 232, 0.5);
  font-weight: normal;
}

.sub-hint {
  margin-left: 12px;
  font-size: 12px;
  color: rgba(200, 212, 232, 0.5);
}

.plan-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.effective-list {
  max-height: 360px;
  overflow-y: auto;
}

.effective-item {
  padding: 10px 0;
  border-bottom: 1px solid rgba(0, 180, 224, 0.1);
}

.effective-item:last-child {
  border-bottom: none;
}

.effective-item h4 {
  margin: 0 0 6px;
  color: #00e5ff;
  font-size: 15px;
}

.effective-item .meta {
  margin: 0;
  font-size: 12px;
  color: rgba(200, 212, 232, 0.5);
}

.switch-actions {
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid rgba(0, 180, 224, 0.12);
}

.switch-actions-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 14px;
}

.switch-actions-row .label {
  width: 88px;
  color: rgba(200, 212, 232, 0.6);
  flex-shrink: 0;
}

.switch-actions-row .value {
  flex: 1;
  color: #c8d4e8;
  font-weight: 500;
  line-height: 1.5;
}

.switch-actions-buttons {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.smooth-row .hint {
  font-size: 12px;
  color: rgba(200, 212, 232, 0.5);
}

.external-api-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.external-api-desc {
  margin: 0 0 12px;
  font-size: 13px;
  color: rgba(200, 212, 232, 0.6);
  line-height: 1.6;
}

.external-api-desc-table {
  margin-bottom: 16px;
}

.external-api-desc-table code,
.external-api-curl code {
  font-size: 12px;
  word-break: break-all;
}

.hint-inline {
  display: block;
  margin-top: 6px;
  font-size: 12px;
  color: rgba(200, 212, 232, 0.5);
}

.external-api-curl .label {
  display: block;
  margin-bottom: 8px;
  color: rgba(200, 212, 232, 0.6);
  font-size: 13px;
}

.external-api-curl .copy-btn {
  margin-top: 8px;
}
</style>
