<template>
  <div class="device-monitor">
    <el-alert
      title="RX-FR3.1 设备状态监控：管理员专属；定时心跳与告警评估周期可在「告警规则」中查看说明。"
      type="info"
      show-icon
      :closable="false"
      class="top-banner"
    />

    <el-tabs v-model="activeTab" class="main-tabs">
      <el-tab-pane label="实时监控" name="live">
        <el-row :gutter="16" class="stat-row">
          <el-col :xs="12" :sm="8" :md="4">
            <div class="stat-card">
              <span class="dot dot-online" />
              <div class="stat-info">
                <div class="stat-value">{{ summary.online }}</div>
                <div class="stat-label">在线</div>
              </div>
            </div>
          </el-col>
          <el-col :xs="12" :sm="8" :md="4">
            <div class="stat-card">
              <span class="dot dot-degrade" />
              <div class="stat-info">
                <div class="stat-value">{{ summary.degrade }}</div>
                <div class="stat-label">降级</div>
              </div>
            </div>
          </el-col>
          <el-col :xs="12" :sm="8" :md="4">
            <div class="stat-card">
              <span class="dot dot-offline" />
              <div class="stat-info">
                <div class="stat-value">{{ summary.offline }}</div>
                <div class="stat-label">离线</div>
              </div>
            </div>
          </el-col>
          <el-col :xs="12" :sm="8" :md="4">
            <div class="stat-card">
              <span class="dot dot-total" />
              <div class="stat-info">
                <div class="stat-value">{{ summary.total }}</div>
                <div class="stat-label">设备总数</div>
              </div>
            </div>
          </el-col>
          <el-col :xs="12" :sm="8" :md="4">
            <div class="stat-card warn">
              <el-icon class="bell-icon"><Bell /></el-icon>
              <div class="stat-info">
                <div class="stat-value">{{ summary.openAlarmCount }}</div>
                <div class="stat-label">未确认告警</div>
              </div>
            </div>
          </el-col>
          <el-col :xs="12" :sm="8" :md="4">
            <div class="stat-card">
              <el-icon class="bell-icon"><Cpu /></el-icon>
              <div class="stat-info">
                <div class="stat-value text-sm">{{ healthLabel }}</div>
                <div class="stat-label">整体健康度</div>
              </div>
            </div>
          </el-col>
        </el-row>

        <el-row :gutter="16">
          <el-col :xs="24" :lg="16">
            <el-card shadow="never">
              <template #header>
                <div class="card-header">
                  <span>摄像机设备（与「视频采集与管理」同步）</span>
                  <div class="header-actions">
                    <span class="hint">每 10 秒自动刷新 · 异常行标红</span>
                    <el-button size="small" @click="manualHeartbeat">立即心跳检测</el-button>
                  </div>
                </div>
              </template>
              <el-table
                :data="deviceList"
                stripe
                v-loading="loading"
                :row-class-name="deviceRowClass"
                style="width: 100%"
              >
                <el-table-column prop="deviceName" label="设备名称" min-width="120" />
                <el-table-column prop="deviceType" label="类型" width="90" />
                <el-table-column label="状态" width="100">
                  <template #default="{ row }">
                    <el-tag :type="statusTagType(row.status)" size="small">{{ row.status }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="信号" width="130">
                  <template #default="{ row }">
                    <el-progress
                      v-if="row.status !== '离线'"
                      :percentage="Math.round(row.signalStrength || 0)"
                      :color="signalColor(row.signalStrength)"
                    />
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column label="帧率(fps)" width="90">
                  <template #default="{ row }">
                    {{ row.frameRate != null ? row.frameRate : '—' }}
                  </template>
                </el-table-column>
                <el-table-column prop="resolution" label="分辨率" width="120" />
                <el-table-column label="健康度" width="120">
                  <template #default="{ row }">
                    <span>{{ row.healthScoreNumeric ?? '—' }}</span>
                    <span class="sub-label"> / {{ row.healthScoreLabel || '' }}</span>
                  </template>
                </el-table-column>
                <el-table-column label="最近心跳" width="170">
                  <template #default="{ row }">
                    {{ formatTime(row.lastHeartbeatAt) }}
                  </template>
                </el-table-column>
                <el-table-column label="远程操作" width="120" fixed="right">
                  <template #default="{ row }">
                    <el-button type="danger" link size="small" @click="openReboot(row)">
                      远程重启
                    </el-button>
                  </template>
                </el-table-column>
              </el-table>
            </el-card>
          </el-col>
          <el-col :xs="24" :lg="8">
            <el-card shadow="never" class="server-card">
              <template #header>
                <span>系统服务器资源（本机 JVM/OS 采样 + Demo 派生指标）</span>
              </template>
              <div ref="serverChartRef" class="server-chart" />
              <div class="server-metrics">
                <div class="metric-line">
                  <span>CPU</span>
                  <strong>{{ serverStatus.cpuUsage }}%</strong>
                </div>
                <div class="metric-line">
                  <span>内存</span>
                  <strong>{{ serverStatus.memoryUsage }}%</strong>
                </div>
                <div class="metric-line">
                  <span>GPU 使用率</span>
                  <strong>{{ serverStatus.gpuUsage }}%</strong>
                </div>
                <div class="metric-line">
                  <span>GPU 负载</span>
                  <strong>{{ serverStatus.gpuLoad }}%</strong>
                </div>
                <div class="metric-line">
                  <span>网络带宽（估算）</span>
                  <strong>{{ serverStatus.networkBandwidth }} Mbps</strong>
                </div>
                <div class="metric-line">
                  <span>丢包率（估算）</span>
                  <strong>{{ serverStatus.packetLossRate }}%</strong>
                </div>
                <div class="metric-line">
                  <span>磁盘占用</span>
                  <strong>{{ serverStatus.diskUsage }}%</strong>
                </div>
              </div>
            </el-card>
          </el-col>
        </el-row>
      </el-tab-pane>

      <el-tab-pane label="告警与处置" name="alarm">
        <el-row :gutter="16">
          <el-col :span="24">
            <el-card shadow="never">
              <template #header>
                <span>待处理告警（未确认）</span>
              </template>
              <el-table :data="openAlarms" stripe>
                <el-table-column prop="deviceName" label="对象" width="140" />
                <el-table-column label="类型" width="160">
                  <template #default="{ row }">{{ alarmTypeLabel(row.alarmType) }}</template>
                </el-table-column>
                <el-table-column prop="alarmLevel" label="级别" width="90" />
                <el-table-column prop="description" label="描述" min-width="220" show-overflow-tooltip />
                <el-table-column label="发生时间" width="170">
                  <template #default="{ row }">{{ formatTime(row.occurredAt) }}</template>
                </el-table-column>
                <el-table-column label="操作" width="120">
                  <template #default="{ row }">
                    <el-button type="primary" link size="small" @click="handleConfirm(row)">
                      确认告警
                    </el-button>
                  </template>
                </el-table-column>
              </el-table>
            </el-card>
          </el-col>
          <el-col :span="24" style="margin-top: 16px">
            <el-card shadow="never">
              <template #header>
                <span>告警历史（含未确认与已确认）</span>
              </template>
              <el-table :data="alarmHistory" stripe max-height="360">
                <el-table-column prop="deviceName" label="对象" width="140" />
                <el-table-column label="类型" width="160">
                  <template #default="{ row }">{{ alarmTypeLabel(row.alarmType) }}</template>
                </el-table-column>
                <el-table-column prop="status" label="状态" width="90" />
                <el-table-column prop="description" label="描述" min-width="200" show-overflow-tooltip />
                <el-table-column label="发生时间" width="170">
                  <template #default="{ row }">{{ formatTime(row.occurredAt) }}</template>
                </el-table-column>
                <el-table-column label="确认信息" width="200">
                  <template #default="{ row }">
                    <span v-if="row.status === 'CONFIRMED'">
                      {{ formatTime(row.confirmedAt) }} · {{ row.confirmedBy }}
                    </span>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
              </el-table>
            </el-card>
          </el-col>
        </el-row>
      </el-tab-pane>

      <el-tab-pane label="告警规则" name="rules">
        <el-card shadow="never">
          <el-form :model="ruleForm" label-width="200px" class="rule-form">
            <el-form-item label="信号强度下限 (%)">
              <el-input-number v-model="ruleForm.minSignalStrength" :min="0" :max="100" :step="1" />
            </el-form-item>
            <el-form-item label="最低帧率 (fps)">
              <el-input-number v-model="ruleForm.minFrameRate" :min="1" :max="60" />
            </el-form-item>
            <el-form-item label="服务器 CPU 上限 (%)">
              <el-input-number v-model="ruleForm.maxServerCpuPercent" :min="50" :max="100" :step="1" />
            </el-form-item>
            <el-form-item label="服务器内存上限 (%)">
              <el-input-number v-model="ruleForm.maxServerMemoryPercent" :min="50" :max="100" :step="1" />
            </el-form-item>
            <el-form-item label="丢包率上限 (%)">
              <el-input-number v-model="ruleForm.maxPacketLossPercent" :min="0" :max="100" :precision="2" :step="0.5" />
            </el-form-item>
            <el-form-item label="系统弹窗通知">
              <el-switch v-model="ruleForm.notifyPopup" />
            </el-form-item>
            <el-form-item label="站内消息提示">
              <el-switch v-model="ruleForm.notifyMessage" />
            </el-form-item>
            <el-form-item label="心跳周期说明（秒）">
              <el-input-number v-model="ruleForm.heartbeatIntervalSeconds" :min="10" :max="600" />
              <span class="form-tip">与后端调度默认 30s 对齐展示；修改间隔需同步调整配置文件中的 pv.monitor.heartbeat-fixed-delay-ms</span>
            </el-form-item>
            <el-form-item>
              <el-button type="primary" @click="saveRules">保存规则</el-button>
            </el-form-item>
          </el-form>
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="追溯与导出" name="audit">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <span>操作日志（远程重启 / 告警确认 / 规则变更）</span>
              <div>
                <el-button size="small" @click="loadLogs">刷新</el-button>
                <el-button size="small" type="primary" @click="doExportAlarms">导出告警 CSV</el-button>
                <el-button size="small" type="primary" @click="doExportRules">导出规则 JSON</el-button>
              </div>
            </div>
          </template>
          <el-table :data="operationLogs" stripe max-height="420">
            <el-table-column prop="actionType" label="动作" width="140" />
            <el-table-column prop="operatorName" label="操作者" width="100" />
            <el-table-column prop="detail" label="详情" min-width="260" show-overflow-tooltip />
            <el-table-column label="时间" width="170">
              <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="rebootVisible" title="远程重启确认" width="420px" @closed="rebootPwd = ''">
      <p class="dialog-tip">将向设备下发重启指令（Demo：模拟等待后执行一次 RTSP 重探）。请输入管理员密码。</p>
      <el-input v-model="rebootPwd" type="password" placeholder="管理员密码" show-password />
      <template #footer>
        <el-button @click="rebootVisible = false">取消</el-button>
        <el-button type="danger" :loading="rebootLoading" @click="submitReboot">确认重启</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onUnmounted } from 'vue'
import { ElMessage, ElNotification } from 'element-plus'
import * as echarts from 'echarts'
import {
  getMonitorSummary,
  getDeviceStatusList,
  getServerResourceStatus,
  getHealthScore,
  getAlarmList,
  getAlarmHistory,
  confirmAlarm,
  remoteReboot,
  triggerHeartbeat,
  getAlertRules,
  saveAlertRules,
  getOperationLogs,
  exportAlarmsCsv,
  exportRulesJson
} from '@/api/deviceMonitor'

const activeTab = ref('live')
const loading = ref(false)
const deviceList = ref([])
const summary = reactive({
  total: 0,
  online: 0,
  degrade: 0,
  offline: 0,
  openAlarmCount: 0
})
const healthLabel = ref('—')
const serverChartRef = ref(null)
let serverChart = null

const serverStatus = reactive({
  cpuUsage: 0,
  memoryUsage: 0,
  gpuUsage: 0,
  gpuLoad: 0,
  diskUsage: 0,
  networkBandwidth: 0,
  packetLossRate: 0
})

const openAlarms = ref([])
const alarmHistory = ref([])
/** 已知晓的告警 ID，避免重复弹窗；首轮加载仅入库不提示 */
const seenAlarmIds = ref(new Set())
let alarmPollCount = 0

const ruleForm = reactive({
  minSignalStrength: 35,
  minFrameRate: 12,
  maxServerCpuPercent: 90,
  maxServerMemoryPercent: 92,
  maxPacketLossPercent: 3,
  notifyPopup: true,
  notifyMessage: true,
  heartbeatIntervalSeconds: 30
})

const operationLogs = ref([])
const rebootVisible = ref(false)
const rebootPwd = ref('')
const rebootLoading = ref(false)
const rebootTarget = ref(null)

let refreshTimer = null

const statusTagType = (status) => {
  if (status === '在线') return 'success'
  if (status === '降级') return 'warning'
  if (status === '离线') return 'danger'
  return 'info'
}

const signalColor = (v) => {
  const n = v || 0
  if (n >= 70) return '#67c23a'
  if (n >= 45) return '#e6a23c'
  return '#f56c6c'
}

const formatTime = (t) => {
  if (!t) return '—'
  return String(t).replace('T', ' ')
}

const alarmTypeLabel = (t) => {
  const map = {
    DEVICE_OFFLINE: '设备掉线 / 视频流丢失',
    DEVICE_DEGRADED: '降级运行',
    SIGNAL_LOW: '信号强度偏低',
    FPS_LOW: '帧率偏低',
    SERVER_CPU_HIGH: '服务器 CPU 过高',
    SERVER_MEMORY_HIGH: '服务器内存过高',
    SERVER_PACKET_LOSS_HIGH: '网络丢包偏高'
  }
  return map[t] || t
}

const deviceRowClass = ({ row }) => {
  if (row.alertHighlight || row.status === '离线') {
    return 'row-alert'
  }
  return ''
}

const loadSummary = async () => {
  try {
    const res = await getMonitorSummary()
    const d = res.data || {}
    summary.total = d.total ?? 0
    summary.online = d.online ?? 0
    summary.degrade = d.degrade ?? 0
    summary.offline = d.offline ?? 0
    summary.openAlarmCount = d.openAlarmCount ?? 0
  } catch {
    /* 拦截器已提示 */
  }
}

const loadDevices = async () => {
  loading.value = true
  try {
    const res = await getDeviceStatusList()
    deviceList.value = res.data || []
  } finally {
    loading.value = false
  }
}

const loadServer = async () => {
  try {
    const res = await getServerResourceStatus()
    Object.assign(serverStatus, res.data || {})
    if (serverChart) {
      serverChart.setOption({
        series: [{ data: [{ value: serverStatus.cpuUsage, name: 'CPU' }] }]
      })
    }
  } catch {
    /* ignore */
  }
}

const loadHealth = async () => {
  try {
    const res = await getHealthScore()
    healthLabel.value = res.data ?? '—'
  } catch {
    /* ignore */
  }
}

const notifyNewAlarms = (list, rules) => {
  const popup = rules?.notifyPopup !== false
  const msg = rules?.notifyMessage !== false
  for (const a of list || []) {
    if (seenAlarmIds.value.has(a.id)) {
      continue
    }
    seenAlarmIds.value.add(a.id)
    if (popup) {
      ElNotification({
        title: '设备监控告警',
        message: `${a.deviceName || ''} — ${alarmTypeLabel(a.alarmType)}`,
        type: a.alarmLevel === 'CRITICAL' ? 'error' : 'warning',
        duration: 6000
      })
    } else if (msg) {
      ElMessage.warning(`${a.deviceName} ${alarmTypeLabel(a.alarmType)}`)
    }
  }
}

const loadAlarms = async () => {
  try {
    const res = await getAlarmList()
    const list = res.data || []
    alarmPollCount += 1
    if (alarmPollCount === 1) {
      list.forEach((a) => seenAlarmIds.value.add(a.id))
    } else {
      notifyNewAlarms(list, ruleForm)
    }
    openAlarms.value = list
  } catch {
    /* ignore */
  }
}

const loadHistory = async () => {
  try {
    const res = await getAlarmHistory()
    alarmHistory.value = res.data || []
  } catch {
    /* ignore */
  }
}

const loadRules = async () => {
  try {
    const res = await getAlertRules()
    const d = res.data
    if (!d) return
    Object.assign(ruleForm, d)
  } catch {
    /* ignore */
  }
}

const loadLogs = async () => {
  try {
    const res = await getOperationLogs()
    operationLogs.value = res.data || []
  } catch {
    /* ignore */
  }
}

const manualHeartbeat = async () => {
  try {
    await triggerHeartbeat()
    ElMessage.success('已触发心跳检测与告警评估')
    await refreshAll()
  } catch {
    /* ignore */
  }
}

const refreshAll = async () => {
  await Promise.all([
    loadSummary(),
    loadDevices(),
    loadServer(),
    loadHealth(),
    loadAlarms(),
    loadHistory()
  ])
}

const handleConfirm = async (row) => {
  try {
    await confirmAlarm(row.id)
    ElMessage.success('告警已确认并归档')
    await refreshAll()
    await loadLogs()
  } catch {
    /* ignore */
  }
}

const openReboot = (row) => {
  rebootTarget.value = row
  rebootPwd.value = ''
  rebootVisible.value = true
}

const submitReboot = async () => {
  if (!rebootTarget.value) return
  rebootLoading.value = true
  try {
    await remoteReboot(rebootTarget.value.deviceId, rebootPwd.value)
    ElMessage.success('远程重启流程已完成')
    rebootVisible.value = false
    await refreshAll()
    await loadLogs()
  } catch {
    /* ignore */
  } finally {
    rebootLoading.value = false
  }
}

const saveRules = async () => {
  try {
    await saveAlertRules({ ...ruleForm })
    ElMessage.success('告警规则已保存')
    await loadLogs()
  } catch {
    /* ignore */
  }
}

const doExportAlarms = async () => {
  try {
    await exportAlarmsCsv()
    ElMessage.success('已开始下载')
  } catch {
    ElMessage.error('导出失败')
  }
}

const doExportRules = async () => {
  try {
    await exportRulesJson()
    ElMessage.success('已开始下载')
  } catch {
    ElMessage.error('导出失败')
  }
}

const initServerChart = () => {
  if (!serverChartRef.value) return
  serverChart = echarts.init(serverChartRef.value)
  serverChart.setOption({
    tooltip: { trigger: 'item' },
    series: [
      {
        type: 'gauge',
        startAngle: 180,
        endAngle: 0,
        min: 0,
        max: 100,
        splitNumber: 4,
        axisLine: {
          lineStyle: {
            width: 18,
            color: [
              [0.35, '#67c23a'],
              [0.75, '#e6a23c'],
              [1, '#f56c6c']
            ]
          }
        },
        pointer: { width: 5 },
        detail: { valueAnimation: true, formatter: '{value}%', color: '#e0e6ed' },
        data: [{ value: 0, name: 'CPU' }]
      }
    ]
  })
}

onMounted(async () => {
  initServerChart()
  await loadRules()
  alarmPollCount = 0
  seenAlarmIds.value = new Set()
  await refreshAll()
  await loadLogs()

  refreshTimer = window.setInterval(() => {
    loadSummary()
    loadDevices()
    loadServer()
    loadHealth()
    loadAlarms()
    if (activeTab.value === 'alarm') {
      loadHistory()
    }
  }, 10000)

  window.addEventListener('resize', () => serverChart?.resize())
})

onUnmounted(() => {
  if (refreshTimer != null) clearInterval(refreshTimer)
})
</script>

<style scoped>
.device-monitor {
  padding: 0 4px 24px;
}

.top-banner {
  margin-bottom: 12px;
}

.main-tabs :deep(.el-tabs__content) {
  padding-top: 12px;
}

.stat-row {
  margin-bottom: 16px;
}

.stat-card {
  background: linear-gradient(135deg, #1a2a4a 0%, #0d1a2d 100%);
  border-radius: 8px;
  padding: 16px;
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 72px;
}

.stat-card.warn {
  border: 1px solid rgba(245, 108, 108, 0.35);
}

.dot {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  flex-shrink: 0;
}

.dot-online {
  background: #67c23a;
  box-shadow: 0 0 8px #67c23a;
}

.dot-degrade {
  background: #e6a23c;
  box-shadow: 0 0 8px #e6a23c;
}

.dot-offline {
  background: #f56c6c;
  box-shadow: 0 0 8px #f56c6c;
}

.dot-total {
  background: #409eff;
}

.bell-icon {
  font-size: 22px;
  color: #409eff;
}

.stat-info {
  flex: 1;
}

.stat-value {
  font-size: 22px;
  font-weight: bold;
  color: #fff;
}

.stat-value.text-sm {
  font-size: 14px;
  font-weight: 600;
  line-height: 1.3;
}

.stat-label {
  font-size: 13px;
  color: #8b9dc3;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.hint {
  font-size: 12px;
  color: #909399;
}

.sub-label {
  font-size: 12px;
  color: #909399;
}

.server-chart {
  height: 200px;
}

.server-metrics {
  margin-top: 12px;
}

.metric-line {
  display: flex;
  justify-content: space-between;
  padding: 6px 0;
  color: #8b9dc3;
  font-size: 13px;
}

.metric-line strong {
  color: #e0e6ed;
}

.rule-form {
  max-width: 720px;
}

.form-tip {
  margin-left: 12px;
  font-size: 12px;
  color: #909399;
}

.dialog-tip {
  margin-bottom: 12px;
  color: #606266;
  font-size: 13px;
}

:deep(.row-alert) > td {
  background-color: rgba(245, 108, 108, 0.12) !important;
  border-left: 3px solid #f56c6c;
}
</style>
