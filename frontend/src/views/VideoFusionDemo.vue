<template>
  <div class="fusion-demo">
    <el-card class="trial-viewer-card mb">
      <template #header>
        <div class="fusion-card-header">
          <span>视频融合处理</span>
          <el-button
            type="primary"
            plain
            title="将融合全景 HLS 输出对接到视频流分发，便于持续推送到外部功能系统"
            @click="goStreamDistribution"
          >
            视频流分发
          </el-button>
        </div>
      </template>
      <div class="trial-label">选择已激活的融合方案</div>
      <el-select
        v-model="selectedPlanId"
        filterable
        clearable
        placeholder="请选择方案"
        style="width: 100%; max-width: 520px; margin-bottom: 12px"
        :loading="plansLoading"
      >
        <el-option
          v-for="p in activatedPlans"
          :key="p.id"
          :label="planOptionLabel(p)"
          :value="p.id"
        />
      </el-select>
      <el-descriptions v-if="selectedPlan" :column="1" border size="small" class="plan-preview-desc mb">
        <el-descriptions-item label="方案名称">{{ selectedPlan.planName }}</el-descriptions-item>
        <el-descriptions-item label="摄像机组合">
          <span v-if="selectedPlanCameraComboDisplay" class="cam-combo-names">{{ selectedPlanCameraComboDisplay }}</span>
          <code v-else-if="selectedPlan.cameraIds" class="cam-combo">{{ selectedPlan.cameraIds }}</code>
          <span v-else>—</span>
        </el-descriptions-item>
        <el-descriptions-item label="接缝策略">{{ selectedPlan.seamStrategy || '—' }}</el-descriptions-item>
      </el-descriptions>

      <div class="fusion-stitch-actions">
        <el-button
          type="primary"
          :loading="fusionStitchLoading"
          :disabled="!selectedPlanId"
          @click="onFusionStitchStart"
        >
          融合拼接
        </el-button>
        <el-button :disabled="!fusionStitchRunning || fusionStitchLoading" @click="onFusionStitchStop">
          停止拼接
        </el-button>
      </div>

      <div class="preview-single fusion-preview-wrap">
        <div class="preview-single-inner">
          <video
            ref="fusionVideoRef"
            class="preview-video preview-video-no-controls"
            muted
            playsinline
            @play="onFusionVideoPlay"
            @pause="onFusionVideoPause"
            @timeupdate="syncFusionPlaybackClockFromVideo"
            @progress="syncFusionPlaybackClockFromVideo"
            @loadedmetadata="syncFusionPlaybackClockFromVideo"
            @seeked="syncFusionPlaybackClockFromVideo"
          />
          <div class="preview-single-timebar" role="group" aria-label="融合预览控制">
            <el-button
              type="primary"
              circle
              size="small"
              class="preview-single-playbtn"
              :aria-label="fusionPreviewIsPlaying ? '暂停' : '播放'"
              @click="toggleFusionPreviewPlay"
            >
              <el-icon :size="18">
                <VideoPause v-if="fusionPreviewIsPlaying" />
                <VideoPlay v-else />
              </el-icon>
            </el-button>
            <span class="preview-single-time" role="status" aria-live="polite">{{ fusionPreviewTimeText }}</span>
          </div>
        </div>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted, onUnmounted, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { VideoPlay, VideoPause } from '@element-plus/icons-vue'
import Hls from 'hls.js'
import {
  getFusionPlansActivated,
  startFusionStitchByPlan,
  stopFusionStitch
} from '@/api/demoProcessing'
import { getDeviceList } from '@/api/videoDevice'

const router = useRouter()

function goStreamDistribution() {
  router.push('/stream/distribution')
}

const activatedPlans = ref([])
const allDevices = ref([])
const plansLoading = ref(false)
const selectedPlanId = ref(null)

const selectedPlan = computed(() => activatedPlans.value.find((p) => p.id === selectedPlanId.value) || null)

/** 与后端方案 cameraIds 解析一致：英文/中文逗号分隔的整数设备 ID */
function parseCameraIdsFromPlan(raw) {
  if (raw == null || String(raw).trim() === '') return []
  return String(raw)
    .split(/[,，]/)
    .map((s) => s.trim())
    .filter(Boolean)
    .map((s) => Number.parseInt(s, 10))
    .filter((n) => Number.isFinite(n))
}

const selectedPlanCameraComboDisplay = computed(() => {
  const p = selectedPlan.value
  if (!p?.cameraIds) return ''
  const ids = parseCameraIdsFromPlan(p.cameraIds)
  if (!ids.length) return ''
  const list = allDevices.value
  return ids
    .map((id) => {
      const d = list.find((x) => x.id === id)
      if (d && d.deviceName) {
        return `${d.deviceName}（ID:${id}）`
      }
      return `ID:${id}（未在视频采集中找到设备）`
    })
    .join('、')
})

watch(selectedPlanId, (newVal, oldVal) => {
  if (newVal == null && oldVal != null) {
    void onFusionStitchStop()
  }
})

const fusionStitchLoading = ref(false)
const fusionStitchRunning = ref(false)
const fusionVideoRef = ref(null)
const fusionPreviewTimeText = ref('00:00')
const fusionPreviewIsPlaying = ref(false)
let fusionPreviewHls = null
let fusionPlaybackRafId = null

function pickPlaylistFromFusionRes(res) {
  const d = res?.data
  const pid = selectedPlanId.value
  const fallbackKey = pid != null ? `fusion-plan-${pid}` : 'fusion-plan-0'
  if (!d) return `/media/hls/${fallbackKey}/index.m3u8`
  if (d.hlsUrl && String(d.hlsUrl).startsWith('http')) return d.hlsUrl
  const key = d.streamKey || fallbackKey
  return `/media/hls/${key}/index.m3u8`
}

const formatPlaybackClock = (sec) => {
  const s = Math.max(0, Math.floor(Number(sec) || 0))
  const h = Math.floor(s / 3600)
  const m = Math.floor((s % 3600) / 60)
  const r = s % 60
  if (h > 0) {
    return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`
  }
  return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`
}

const formatAbsoluteClockFromDate = (d) => {
  if (!(d instanceof Date) || Number.isNaN(d.getTime())) return null
  const h = d.getHours()
  const m = d.getMinutes()
  const s = d.getSeconds()
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
}

const updateFusionPlaybackDisplayTime = () => {
  const v = fusionVideoRef.value
  if (!v) return
  let next = null
  if (fusionPreviewHls) {
    try {
      const pd = fusionPreviewHls.playingDate
      if (pd instanceof Date && !Number.isNaN(pd.getTime())) {
        next = formatAbsoluteClockFromDate(pd)
      }
    } catch (e) {
      /* ignore */
    }
  }
  if (next == null) {
    next = formatPlaybackClock(v.currentTime)
  }
  if (next !== fusionPreviewTimeText.value) {
    fusionPreviewTimeText.value = next
  }
}

const cancelFusionPlaybackRafLoop = () => {
  if (fusionPlaybackRafId != null) {
    cancelAnimationFrame(fusionPlaybackRafId)
    fusionPlaybackRafId = null
  }
}

const stepFusionPlaybackRafLoop = () => {
  fusionPlaybackRafId = null
  const v = fusionVideoRef.value
  if (!v || v.paused || v.ended || !fusionStitchRunning.value) {
    return
  }
  updateFusionPlaybackDisplayTime()
  fusionPlaybackRafId = requestAnimationFrame(stepFusionPlaybackRafLoop)
}

const startFusionPlaybackRafLoop = () => {
  cancelFusionPlaybackRafLoop()
  fusionPlaybackRafId = requestAnimationFrame(stepFusionPlaybackRafLoop)
}

const resetFusionPreviewPlaybackUi = () => {
  cancelFusionPlaybackRafLoop()
  fusionPreviewTimeText.value = '00:00'
  fusionPreviewIsPlaying.value = false
}

const syncFusionPlaybackClockFromVideo = () => {
  updateFusionPlaybackDisplayTime()
}

const onFusionVideoPlay = () => {
  fusionPreviewIsPlaying.value = true
  syncFusionPlaybackClockFromVideo()
  startFusionPlaybackRafLoop()
}

const onFusionVideoPause = () => {
  cancelFusionPlaybackRafLoop()
  fusionPreviewIsPlaying.value = false
  syncFusionPlaybackClockFromVideo()
}

const toggleFusionPreviewPlay = () => {
  const v = fusionVideoRef.value
  if (!v) return
  if (v.paused) {
    void v.play().catch(() => {})
  } else {
    v.pause()
  }
}

const destroyFusionHls = () => {
  if (fusionPreviewHls) {
    try {
      fusionPreviewHls.destroy()
    } catch (e) {
      /* ignore */
    }
    fusionPreviewHls = null
  }
}

const attachFusionHls = (videoEl, playlistSrc) => {
  if (!videoEl || !playlistSrc) return
  destroyFusionHls()
  const onFatal = (msg) => {
    ElMessage.error(msg)
    destroyFusionHls()
    if (videoEl) {
      videoEl.removeAttribute('src')
      videoEl.load?.()
    }
  }
  if (Hls.isSupported()) {
    const hls = new Hls({
      enableWorker: true,
      // 常规 HLS（2s 切片）用 LL 模式易反复追帧导致观感卡顿
      lowLatencyMode: false,
      liveSyncDurationCount: 3,
      maxBufferLength: 30
    })
    fusionPreviewHls = hls
    hls.loadSource(playlistSrc)
    hls.attachMedia(videoEl)
    hls.on(Hls.Events.ERROR, (_, data) => {
      if (data.fatal) {
        onFatal('融合预览播放失败：' + (data.type || '') + ' ' + (data.details || ''))
      }
    })
  } else if (videoEl.canPlayType('application/vnd.apple.mpegurl')) {
    videoEl.src = playlistSrc
  } else {
    onFatal('当前浏览器不支持 HLS 解码，请使用 Chrome / Edge')
  }
}

async function onFusionStitchStart() {
  if (!selectedPlanId.value) return
  const planIdStarted = selectedPlanId.value
  fusionStitchLoading.value = true
  try {
    const res = await startFusionStitchByPlan({ planId: planIdStarted })
    if (selectedPlanId.value == null) {
      try {
        await stopFusionStitch()
      } catch (e) {
        /* ignore */
      }
      resetFusionPreviewPlaybackUi()
      destroyFusionHls()
      const v0 = fusionVideoRef.value
      if (v0) {
        v0.removeAttribute('src')
        v0.load?.()
      }
      fusionStitchRunning.value = false
      return
    }
    await nextTick()
    const v = fusionVideoRef.value
    if (!v) {
      ElMessage.warning('播放器未就绪，请重试')
      return
    }
    resetFusionPreviewPlaybackUi()
    destroyFusionHls()
    attachFusionHls(v, pickPlaylistFromFusionRes(res))
    fusionStitchRunning.value = true
    void v.play().catch(() => {})
    if (res.data?.degradedFusion) {
      ElMessage.warning(res.data.degradedFusionSummary || '部分摄像机故障，已自动降级拼接')
    }
  } catch (e) {
    fusionStitchRunning.value = false
    console.error(e)
  } finally {
    fusionStitchLoading.value = false
  }
}

async function onFusionStitchStop() {
  fusionStitchLoading.value = true
  try {
    await stopFusionStitch()
  } catch (e) {
    console.error(e)
  } finally {
    fusionStitchLoading.value = false
  }
  resetFusionPreviewPlaybackUi()
  destroyFusionHls()
  const v = fusionVideoRef.value
  if (v) {
    v.removeAttribute('src')
    v.load?.()
  }
  fusionStitchRunning.value = false
}

function planOptionLabel(p) {
  const tag = p.isActive === 1 ? '【当前全景采用】' : ''
  return `${tag}${p.planName} (ID:${p.id})`
}

function ensureSelectedPlanStillValid() {
  const list = activatedPlans.value
  if (!list.length) {
    selectedPlanId.value = null
    return
  }
  if (selectedPlanId.value != null && !list.some((p) => p.id === selectedPlanId.value)) {
    selectedPlanId.value = null
  }
}

async function loadAllDevices() {
  try {
    const res = await getDeviceList({})
    allDevices.value = res.data || []
  } catch (e) {
    console.error(e)
    allDevices.value = []
  }
}

async function loadActivatedPlans() {
  plansLoading.value = true
  try {
    const res = await getFusionPlansActivated()
    activatedPlans.value = res.data || []
    ensureSelectedPlanStillValid()
  } catch (e) {
    console.error(e)
    activatedPlans.value = []
    selectedPlanId.value = null
  } finally {
    plansLoading.value = false
  }
}

onMounted(() => {
  void loadAllDevices()
  loadActivatedPlans()
})

onUnmounted(async () => {
  resetFusionPreviewPlaybackUi()
  destroyFusionHls()
  try {
    await stopFusionStitch()
  } catch (e) {
    /* ignore */
  }
})
</script>

<style scoped>
.fusion-demo {
  padding: 0;
}
.mb {
  margin-bottom: 16px;
}
.trial-label {
  font-size: 12px;
  color: #8b9dc3;
  margin-bottom: 6px;
}
.cam-combo {
  color: #79bbff;
  font-size: 12px;
  word-break: break-all;
}
.cam-combo-names {
  color: #000000;
  font-size: 13px;
  line-height: 1.6;
  word-break: break-word;
}
.fusion-card-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.plan-preview-desc {
  max-width: 720px;
}
.fusion-stitch-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}
.fusion-preview-wrap {
  max-width: 960px;
}
.preview-single-inner {
  position: relative;
  border-radius: 8px;
  overflow: hidden;
  background: #000;
}
.preview-single-timebar {
  position: absolute;
  left: 0;
  bottom: 0;
  right: auto;
  padding: 10px 12px 12px 12px;
  background: linear-gradient(to top, rgba(0, 0, 0, 0.82), transparent);
  display: flex;
  flex-direction: row;
  align-items: center;
  justify-content: flex-start;
  gap: 10px;
  pointer-events: auto;
}
.preview-single-playbtn {
  flex-shrink: 0;
}
.preview-single-time {
  font-variant-numeric: tabular-nums;
  font-size: 15px;
  color: #fff;
  letter-spacing: 0.04em;
  text-shadow: 0 1px 2px rgba(0, 0, 0, 0.9);
}
.preview-video-no-controls {
  cursor: default;
  display: block;
}
.preview-video {
  width: 100%;
  max-height: 480px;
  background: #000;
  border-radius: 8px;
}
</style>
