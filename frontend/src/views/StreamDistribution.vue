<template>
  <div class="stream-distribution">
    <div class="realtime-monitor-bar" aria-label="系统实时监控">
      <div class="realtime-monitor-head">
        <span class="realtime-monitor-title">
          <el-icon class="realtime-monitor-title-icon"><Monitor /></el-icon>
          实时监控
        </span>
        <span class="realtime-monitor-meta">本系统 · {{ lastMetricsText }}</span>
      </div>
      <div class="realtime-monitor-grid">
        <div class="realtime-metric">
          <div class="realtime-metric-label">当前连接数</div>
          <div class="realtime-metric-value">{{ connectionCount }}</div>
        </div>
        <div class="realtime-metric">
          <div class="realtime-metric-label">带宽使用</div>
          <div class="realtime-metric-value">{{ bandwidthUsage.currentMbps }} <span class="realtime-metric-unit">Mbps</span></div>
          <div class="realtime-metric-desc">
            峰值 {{ bandwidthUsage.peakMbps }} Mbps · 累计约 {{ bandwidthUsage.totalGB }} GB
          </div>
        </div>
        <div class="realtime-metric">
          <div class="realtime-metric-label">当前输出码率</div>
          <div class="realtime-metric-value">{{ effectiveBitrate }} <span class="realtime-metric-unit">kbps</span></div>
          <div class="realtime-metric-desc">
            <span v-if="bitrateMode === 'ABR'">ABR自适应</span>
            <span v-else>固定码率</span>
          </div>
        </div>
      </div>
    </div>
    <div class="dist-content">
      <el-card v-if="isAdmin" class="admin-card">
        <template #header>
          <span>码率策略</span>
        </template>
        <el-form inline>
          <el-form-item label="模式">
            <el-radio-group v-model="bitrateForm.bitrateMode">
              <el-radio-button label="ABR">ABR 自适应</el-radio-button>
              <el-radio-button label="FIXED">固定码率</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item v-if="bitrateForm.bitrateMode === 'FIXED'" label="固定码率 (kbps)">
            <el-input-number v-model="bitrateForm.fixedBitrateKbps" :min="500" :max="50000" :step="256" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="saveBitrateConfig">保存</el-button>
          </el-form-item>
        </el-form>
      </el-card>

      <el-card class="distribution-output-card">
        <template #header>
          <span>视频流分发地址</span>
          <el-tag v-if="serviceRunning" type="success" size="small" class="header-tag">对外输出中</el-tag>
        </template>
        <p v-if="!serviceRunning" class="hint-text">
          请先在「视频融合拼接」中点击「融合拼接」并等待出流；成功后将自动绑定分发并生成下列 WebRTC、HTTP-FLV、HLS 对外地址（实时流，非录像文件）。
        </p>
        <p v-else class="hint-text">
          下列地址对应当前绑定的融合全景。HLS 稳定别名（/panorama/hls.m3u8）在分发运行期间持续有效，直至对应方案拼接结束。
        </p>
        <el-table
          v-if="serviceRunning && distributionOutputTableRows.length"
          :data="distributionOutputTableRows"
          size="small"
          border
          stripe
          max-height="380"
        >
          <el-table-column prop="panoramaLabel" label="融合全景" min-width="200" show-overflow-tooltip />
          <el-table-column label="HLS稳定别名（推荐外部）" min-width="240">
            <template #default="{ row }">
              <span v-if="!row.urls.aliasHls" class="muted">—</span>
              <div v-else class="dist-url-row">
                <el-tooltip :content="row.urls.aliasHls" placement="top">
                  <span class="dist-url-ellipsis">{{ row.urls.aliasHls }}</span>
                </el-tooltip>
                <el-button size="small" type="primary" link @click="copyStreamUrl(row.urls.aliasHls)">复制</el-button>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="WebRTC地址" min-width="200">
            <template #default="{ row }">
              <div class="dist-url-row">
                <el-tooltip :content="row.urls.webrtc" placement="top">
                  <span class="dist-url-ellipsis">{{ row.urls.webrtc }}</span>
                </el-tooltip>
                <el-button size="small" type="primary" link @click="copyStreamUrl(row.urls.webrtc)">复制</el-button>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="HTTP-FLV地址" min-width="200">
            <template #default="{ row }">
              <div class="dist-url-row">
                <el-tooltip :content="row.urls.httpFlv" placement="top">
                  <span class="dist-url-ellipsis">{{ row.urls.httpFlv }}</span>
                </el-tooltip>
                <el-button size="small" type="primary" link @click="copyStreamUrl(row.urls.httpFlv)">复制</el-button>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="HLS地址" min-width="240">
            <template #default="{ row }">
              <div class="dist-url-row">
                <el-tooltip :content="row.urls.hls" placement="top">
                  <span class="dist-url-ellipsis">{{ row.urls.hls }}</span>
                </el-tooltip>
                <el-button size="small" type="primary" link @click="copyStreamUrl(row.urls.hls)">复制</el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </el-card>

    </div>
  </div>
</template>

<script>
export default { name: 'StreamDistribution' }
</script>

<script setup>
import { ref, reactive, computed, onMounted, onUnmounted, onActivated, onDeactivated } from 'vue'
import { ElMessage } from 'element-plus'
import { Monitor } from '@element-plus/icons-vue'
import {
  getDistributionStatus,
  getBandwidthUsage,
  getBitrateConfig,
  updateBitrateConfig
} from '@/api/videoStream'
import { useAppStore } from '@/store'
import { sameOriginZlmPlayIfLocalHost } from '@/utils/zlmPlayUrl'

const appStore = useAppStore()
const isAdmin = computed(() => appStore.userInfo?.role === 'admin')

const serviceRunning = ref(false)
const fusionPlanIdFromApi = ref(null)
const fusionPlanNameFromApi = ref('')
const connectionCount = ref(0)
const effectiveBitrate = ref(0)
const bitrateMode = ref('ABR')

const lastMetricsAt = ref(null)

const bandwidthUsage = reactive({
  currentMbps: 0,
  peakMbps: 0,
  totalGB: 0
})

const bitrateForm = reactive({
  bitrateMode: 'ABR',
  fixedBitrateKbps: 6144
})

/** 分发服务绑定方案的对外播放地址（来自 /stream/status） */
const distributionOutputUrls = ref(null)

const lastMetricsText = computed(() => {
  if (!lastMetricsAt.value) return '数据加载中…'
  try {
    return `数据刷新于 ${lastMetricsAt.value}`
  } catch {
    return ''
  }
})

const boundPlanLabel = computed(() => {
  const id = fusionPlanIdFromApi.value
  const name = fusionPlanNameFromApi.value
  if (id == null) return ''
  return name ? `${name}（ID ${id}）` : `方案 ${id}`
})

function publicOrigin() {
  if (typeof window === 'undefined') return 'http://localhost:8080'
  return window.location.origin.replace(/\/$/, '')
}

function normalizePlayUrl(url) {
  if (!url || typeof url !== 'string') return ''
  const t = url.trim()
  if (!t) return ''
  if (t.startsWith('webrtc://')) return t
  if (t.startsWith('rtsp://')) return t
  if (t.startsWith('http://') || t.startsWith('https://')) {
    return sameOriginZlmPlayIfLocalHost(t)
  }
  if (t.startsWith('/')) return `${publicOrigin()}${t}`
  return t
}

function buildDistributionUrls(outputOverride) {
  const o = outputOverride || {}
  const base = publicOrigin()
  const id = fusionPlanIdFromApi.value
  const sk = id != null ? `fusion-plan-${id}` : 'fusion-plan-0'
  let aliasHls = ''
  if (o.aliasHls) {
    try {
      const u = new URL(String(o.aliasHls).trim())
      aliasHls = `${publicOrigin()}${u.pathname}${u.search}${u.hash}`
    } catch {
      aliasHls = normalizePlayUrl(o.aliasHls)
    }
  }
  return {
    webrtc: normalizePlayUrl(o.webrtc),
    httpFlv: normalizePlayUrl(o.httpFlv),
    hls: normalizePlayUrl(o.hls) || `${base}/media/hls/${sk}/index.m3u8`,
    rtsp: normalizePlayUrl(o.rtsp),
    aliasHls
  }
}

/** 分发运行中：展示当前绑定方案及对外输出地址 */
const distributionOutputTableRows = computed(() => {
  if (!serviceRunning.value || fusionPlanIdFromApi.value == null) return []
  return [
    {
      fusionPlanId: fusionPlanIdFromApi.value,
      panoramaLabel: boundPlanLabel.value,
      urls: buildDistributionUrls(distributionOutputUrls.value || {})
    }
  ]
})

let pollTimer = null

const copyStreamUrl = (url) => {
  if (!url) return
  navigator.clipboard.writeText(url)
  ElMessage.success('已复制到剪贴板')
}

const loadBitrateConfig = async () => {
  if (!isAdmin.value) return
  try {
    const res = await getBitrateConfig()
    const d = res.data
    if (d) {
      bitrateForm.bitrateMode = d.bitrateMode || 'ABR'
      bitrateForm.fixedBitrateKbps = d.fixedBitrateKbps || 6144
    }
  } catch {
    /* ignore */
  }
}

const saveBitrateConfig = async () => {
  try {
    await updateBitrateConfig({
      bitrateMode: bitrateForm.bitrateMode,
      fixedBitrateKbps: bitrateForm.fixedBitrateKbps
    })
    ElMessage.success('已保存')
    await refreshAll()
  } catch {
    /* 拦截器 */
  }
}

const loadStatus = async () => {
  try {
    const [statusRes, bwRes] = await Promise.all([getDistributionStatus(), getBandwidthUsage()])
    serviceRunning.value = statusRes.data?.isRunning || false
    fusionPlanIdFromApi.value =
      statusRes.data?.boundFusionPlanId !== undefined && statusRes.data?.boundFusionPlanId !== null
        ? statusRes.data.boundFusionPlanId
        : null
    fusionPlanNameFromApi.value = statusRes.data?.boundFusionPlanName || ''
    distributionOutputUrls.value = statusRes.data?.outputUrls || null
    if (!serviceRunning.value) {
      distributionOutputUrls.value = null
    }
    connectionCount.value = statusRes.data?.connections ?? 0
    bitrateMode.value = statusRes.data?.bitrateMode || 'ABR'
    effectiveBitrate.value = statusRes.data?.effectiveBitrateKbps ?? bwRes.data?.effectiveBitrateKbps ?? 0
    Object.assign(bandwidthUsage, bwRes.data || {})
    lastMetricsAt.value = new Date().toLocaleTimeString('zh-CN', { hour12: false })
  } catch (error) {
    console.error(error)
  }
}

const refreshAll = async () => {
  await loadStatus()
  await loadBitrateConfig()
}

onMounted(() => {
  refreshAll()
  pollTimer = window.setInterval(() => loadStatus(), 2000)
})

onActivated(() => {
  if (!pollTimer) {
    pollTimer = window.setInterval(() => loadStatus(), 2000)
  }
  void refreshAll()
})

onDeactivated(() => {
  // 页面缓存时保留轮询与分发绑定状态，切回融合页也不断开对外分发
})

onUnmounted(() => {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
})
</script>

<style scoped>
.stream-distribution {
  color: #c8d4e8;
}

.dist-content {
  min-height: calc(100vh - 120px);
}

.realtime-monitor-bar {
  margin-bottom: 16px;
  padding: 14px 18px;
  border-radius: 10px;
  background: linear-gradient(135deg, #081424 0%, #040d18 100%);
  border: 1px solid rgba(0, 180, 224, 0.18);
  box-shadow: 0 4px 14px rgba(0, 0, 0, 0.25);
}

.realtime-monitor-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
  padding-bottom: 10px;
  border-bottom: 1px solid rgba(0, 180, 224, 0.12);
}

.realtime-monitor-title {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  font-weight: 600;
  color: #fff;
}

.realtime-monitor-title-icon {
  font-size: 18px;
  color: #00b4e0;
}

.realtime-monitor-meta {
  font-size: 12px;
  color: rgba(200, 212, 232, 0.5);
}

.realtime-monitor-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
}

@media (max-width: 960px) {
  .realtime-monitor-grid {
    grid-template-columns: 1fr;
  }
}

.realtime-metric {
  padding: 10px 12px;
  border-radius: 8px;
  background: rgba(0, 0, 0, 0.3);
  border: 1px solid rgba(0, 180, 224, 0.1);
}

.realtime-metric-label {
  font-size: 12px;
  color: rgba(200, 212, 232, 0.5);
  margin-bottom: 6px;
}

.realtime-metric-value {
  font-size: 22px;
  font-weight: 700;
  color: #fff;
  letter-spacing: 0.02em;
}

.realtime-metric-unit {
  font-size: 13px;
  font-weight: 500;
  color: rgba(200, 212, 232, 0.6);
  margin-left: 2px;
}

.realtime-metric-desc {
  margin-top: 6px;
  font-size: 11px;
  color: rgba(200, 212, 232, 0.4);
  line-height: 1.4;
}

.distribution-output-card {
  margin-bottom: 20px;
}

.distribution-output-card .dist-url-row {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.distribution-output-card .dist-url-ellipsis {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: rgba(200, 212, 232, 0.8);
}

.admin-card {
  margin-bottom: 20px;
}

.hint-text {
  font-size: 12px;
  color: rgba(200, 212, 232, 0.5);
  margin: 0 0 12px;
  line-height: 1.5;
}

.header-tag {
  margin-left: 10px;
  vertical-align: middle;
}

.distribution-output-card .muted {
  color: rgba(200, 212, 232, 0.4);
  font-size: 12px;
}

.distribution-output-card .inline-code {
  font-size: 12px;
  color: #00b4e0;
}
</style>
