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
    <el-container class="dist-layout">
      <el-aside width="280px" class="dist-aside">
        <div class="aside-brand">
          <el-icon class="aside-brand-icon"><VideoPlay /></el-icon>
          <div>
            <div class="aside-brand-title">全景视频流分发</div>
            <div class="aside-brand-sub">WebRTC · HTTP-FLV · HLS</div>
          </div>
        </div>
        <div class="aside-status" :class="{ on: serviceRunning }">
          <span class="dot" />
          {{ serviceRunning ? '分发服务运行中' : '分发服务未启动' }}
        </div>
        <div class="aside-field">
          <span class="aside-label">选择融合全景</span>
          <el-select
            v-model="selectedFusionPlanId"
            filterable
            clearable
            placeholder=""
            class="aside-select"
            :disabled="serviceRunning"
            :loading="fusionPanoramasLoading"
          >
            <el-option
              v-for="p in fusionPanoramaOptions"
              :key="p.fusionPlanId"
              :label="fusionPanoramaOptionLabel(p)"
              :value="p.fusionPlanId"
            />
          </el-select>
        </div>
        <el-button
          v-if="!serviceRunning"
          type="success"
          class="aside-primary-btn"
          size="large"
          :disabled="!selectedFusionPlanId || fusionPanoramasLoading"
          @click="toggleService"
        >
          启动分发服务
        </el-button>
        <el-button
          v-else
          type="danger"
          class="aside-primary-btn"
          size="large"
          @click="toggleService"
        >
          停止分发服务
        </el-button>
        <p v-if="serviceRunning && boundSummaryText" class="aside-bound">
          {{ boundSummaryText }}
        </p>
      </el-aside>
      <el-main class="dist-main">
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
      </template>
      <el-table :data="distributionOutputTableRows" size="small" border stripe max-height="380">
        <el-table-column prop="panoramaLabel" label="融合全景" min-width="200" show-overflow-tooltip />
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

    <el-card v-if="serviceRunning && fusionPanoramaTableRows.length" class="fusion-sources-card">
      <template #header>
        <span>各路融合全景流地址</span>
      </template>
      <p class="hint-text">下表为当前列表中的各融合方案对应的 HLS、WebRTC、HTTP-FLV 地址，可复制后拉流或建立连接。</p>
      <el-table :data="fusionPanoramaTableRows" size="small" border stripe max-height="420">
        <el-table-column prop="planName" label="融合方案" min-width="120" show-overflow-tooltip />
        <el-table-column prop="fusionPlanId" label="方案ID" width="88" />
        <el-table-column label="HLS" min-width="260">
          <template #default="{ row }">
            <div class="url-row">
              <el-tooltip :content="row.urls.hls" placement="top">
                <span class="url-ellipsis">{{ row.urls.hls }}</span>
              </el-tooltip>
              <el-button size="small" type="primary" link @click="copyStreamUrl(row.urls.hls)">复制</el-button>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="WebRTC" min-width="200">
          <template #default="{ row }">
            <div class="url-row">
              <el-tooltip :content="row.urls.webrtc" placement="top">
                <span class="url-ellipsis">{{ row.urls.webrtc }}</span>
              </el-tooltip>
              <el-button size="small" type="primary" link @click="copyStreamUrl(row.urls.webrtc)">复制</el-button>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="HTTP-FLV" min-width="200">
          <template #default="{ row }">
            <div class="url-row">
              <el-tooltip :content="row.urls.httpFlv" placement="top">
                <span class="url-ellipsis">{{ row.urls.httpFlv }}</span>
              </el-tooltip>
              <el-button size="small" type="primary" link @click="copyStreamUrl(row.urls.httpFlv)">复制</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

      </el-main>
    </el-container>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onUnmounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Monitor } from '@element-plus/icons-vue'
import {
  startDistributionService,
  stopDistributionService,
  getDistributionStatus,
  getBandwidthUsage,
  getBitrateConfig,
  updateBitrateConfig,
  listFusionPanoramas
} from '@/api/videoStream'
import { useAppStore } from '@/store'

const appStore = useAppStore()
const isAdmin = computed(() => appStore.userInfo?.role === 'admin')

const serviceRunning = ref(false)
const fusionPlanIdFromApi = ref(null)
const fusionPlanNameFromApi = ref('')
const fusionPanoramaOptions = ref([])
const fusionPanoramasLoading = ref(false)
const selectedFusionPlanId = ref(null)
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

/** 下拉演示项（ID 段 99001+ 与真实方案区分）；启动分发须选真实已拼接方案 */
const MOCK_FUSION_PANORAMAS = [
  {
    fusionPlanId: 99001,
    planName: '同层双路融合-演示',
    streamKey: 'fusion-plan-99001',
    hlsUrl: '',
    running: true,
    demo: true
  },
  {
    fusionPlanId: 99002,
    planName: '跨层多路融合-演示',
    streamKey: 'fusion-plan-99002',
    hlsUrl: '',
    running: true,
    demo: true
  },
  {
    fusionPlanId: 99003,
    planName: '多区域四路宫格-演示',
    streamKey: 'fusion-plan-99003',
    hlsUrl: '',
    running: true,
    demo: true
  },
  {
    fusionPlanId: 99004,
    planName: '大厅全景-演示',
    streamKey: 'fusion-plan-99004',
    hlsUrl: '',
    running: true,
    demo: true
  }
]

const lastMetricsText = computed(() => {
  if (!lastMetricsAt.value) return '数据加载中…'
  try {
    return `数据刷新于 ${lastMetricsAt.value}`
  } catch {
    return ''
  }
})

const boundSummaryText = computed(() => {
  if (!serviceRunning.value) return ''
  const name = fusionPlanNameFromApi.value
  const id = fusionPlanIdFromApi.value
  const bits = ['已绑定：所选融合全景流']
  if (name) bits.push(`方案「${name}」`)
  if (id != null && id !== '') bits.push(`方案ID ${id}`)
  return bits.join('，')
})

const fusionPanoramaOptionLabel = (p) => {
  const demo = p?.demo === true
  const name = p?.planName || `方案 ${p?.fusionPlanId}`
  const sk = p?.streamKey ? ` · ${p.streamKey}` : ''
  const tag = demo ? '【演示假数据】' : ''
  return `${name}（ID ${p?.fusionPlanId}${sk}）${tag}`
}

/** 与后端 StreamDistributionOrchestrator 占位逻辑一致：全景 SRS 流名默认 panorama */
const PANORAMA_STREAM_ID = 'panorama'

function publicOrigin() {
  if (typeof window === 'undefined') return 'http://localhost:8080'
  return window.location.origin.replace(/\/$/, '')
}

function buildPanoramaRowUrls(p) {
  const base = publicOrigin()
  const host = typeof window !== 'undefined' ? window.location.host : 'localhost:8080'
  const sk = p?.streamKey || (p?.fusionPlanId != null ? `fusion-plan-${p.fusionPlanId}` : 'fusion-plan-0')
  const hls =
    p?.hlsUrl && String(p.hlsUrl).startsWith('http') ? String(p.hlsUrl) : `${base}/media/hls/${sk}/index.m3u8`
  const webrtc = `webrtc://${host}/live/${PANORAMA_STREAM_ID}`
  const httpFlv = `${base}/${PANORAMA_STREAM_ID}.flv`
  return { webrtc, httpFlv, hls }
}

/** 与左侧「选择融合全景」下拉同一数据源 fusionPanoramaOptions，文案与 el-option :label 一致 */
const distributionOutputTableRows = computed(() =>
  (fusionPanoramaOptions.value || []).map((p) => ({
    fusionPlanId: p.fusionPlanId,
    panoramaLabel: fusionPanoramaOptionLabel(p),
    urls: buildPanoramaRowUrls(p)
  }))
)

const fusionPanoramaTableRows = computed(() =>
  (fusionPanoramaOptions.value || []).map((p) => ({
    fusionPlanId: p.fusionPlanId,
    planName: p.planName || `方案 ${p.fusionPlanId}`,
    demo: !!p.demo,
    urls: buildPanoramaRowUrls(p)
  }))
)

let pollTimer = null

const toggleService = async () => {
  try {
    if (serviceRunning.value) {
      await stopDistributionService()
      ElMessage.success('分发服务已停止')
    } else {
      const picked = fusionPanoramaOptions.value.find((x) => x.fusionPlanId === selectedFusionPlanId.value)
      if (picked?.demo) {
        ElMessage.warning('演示条目无法启动分发，请在「视频融合处理」中完成真实融合拼接后，选择列表中带真实方案名的条目')
        return
      }
      await startDistributionService({ fusionPlanId: selectedFusionPlanId.value })
      ElMessage.success('分发服务已启动')
    }
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

const copyStreamUrl = (url) => {
  if (!url) return
  navigator.clipboard.writeText(url)
  ElMessage.success('已复制到剪贴板')
}

const loadFusionPanoramas = async () => {
  fusionPanoramasLoading.value = true
  try {
    const res = await listFusionPanoramas()
    const real = res.data || []
    const ids = new Set(real.map((r) => r.fusionPlanId))
    const extras = MOCK_FUSION_PANORAMAS.filter((m) => !ids.has(m.fusionPlanId))
    fusionPanoramaOptions.value = [...real, ...extras]
    if (!serviceRunning.value && selectedFusionPlanId.value != null) {
      const ok = fusionPanoramaOptions.value.some((x) => x.fusionPlanId === selectedFusionPlanId.value)
      if (!ok) selectedFusionPlanId.value = null
    }
  } catch {
    fusionPanoramaOptions.value = [...MOCK_FUSION_PANORAMAS]
    if (!serviceRunning.value && selectedFusionPlanId.value != null) {
      const ok = fusionPanoramaOptions.value.some((x) => x.fusionPlanId === selectedFusionPlanId.value)
      if (!ok) selectedFusionPlanId.value = null
    }
  } finally {
    fusionPanoramasLoading.value = false
  }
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

const refreshAll = async () => {
  await loadStatus()
  await Promise.all([loadBitrateConfig(), loadFusionPanoramas()])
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
    if (serviceRunning.value && fusionPlanIdFromApi.value != null) {
      selectedFusionPlanId.value = fusionPlanIdFromApi.value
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

onMounted(() => {
  refreshAll()
  pollTimer = window.setInterval(async () => {
    await loadStatus()
    await loadFusionPanoramas()
  }, 2000)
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
  color: #e0e6ed;
}

.dist-layout {
  align-items: stretch;
  min-height: calc(100vh - 120px);
}

.dist-aside {
  background: linear-gradient(180deg, #152238 0%, #0d1829 100%);
  border-right: 1px solid rgba(64, 158, 255, 0.15);
  padding: 20px 16px;
  box-sizing: border-box;
}

.dist-main {
  background: transparent;
  padding: 0 0 0 20px;
}

.aside-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.aside-brand-icon {
  font-size: 28px;
  color: #409eff;
}

.aside-brand-title {
  font-size: 16px;
  font-weight: 600;
  color: #fff;
}

.aside-brand-sub {
  font-size: 12px;
  color: #8b9dc3;
  margin-top: 2px;
}

.aside-status {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: #f56c6c;
  margin-bottom: 16px;
}

.aside-status.on {
  color: #67c23a;
}

.aside-status .dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: currentColor;
  box-shadow: 0 0 8px currentColor;
}

.aside-field {
  margin-bottom: 16px;
}

.aside-label {
  display: block;
  font-size: 12px;
  color: #8b9dc3;
  margin-bottom: 6px;
}

.aside-select {
  width: 100%;
}

.aside-primary-btn {
  width: 100%;
  margin-bottom: 12px;
}

.aside-bound {
  font-size: 12px;
  color: #67c23a;
  margin: 0;
  word-break: break-all;
}

.realtime-monitor-bar {
  margin-bottom: 16px;
  padding: 14px 18px;
  border-radius: 10px;
  background: linear-gradient(135deg, #1a2d4d 0%, #122038 100%);
  border: 1px solid rgba(64, 158, 255, 0.2);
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
  border-bottom: 1px solid rgba(64, 158, 255, 0.12);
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
  color: #409eff;
}

.realtime-monitor-meta {
  font-size: 12px;
  color: #8b9dc3;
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
  background: rgba(13, 26, 45, 0.55);
  border: 1px solid rgba(255, 255, 255, 0.06);
}

.realtime-metric-label {
  font-size: 12px;
  color: #8b9dc3;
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
  color: #a8b8d8;
  margin-left: 2px;
}

.realtime-metric-desc {
  margin-top: 6px;
  font-size: 11px;
  color: #7a8bad;
  line-height: 1.4;
}

.fusion-sources-card {
  margin-bottom: 20px;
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
  color: #c0d0e8;
}

.fusion-sources-card .url-row {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.fusion-sources-card .url-ellipsis {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: #c0d0e8;
}

.admin-card {
  margin-bottom: 20px;
}

.hint-text {
  font-size: 12px;
  color: #8b9dc3;
  margin: 0 0 12px;
  line-height: 1.5;
}
</style>
