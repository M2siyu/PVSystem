<template>
  <div class="fusion-demo">
    <el-card class="trial-viewer-card mb">
      <template #header>
        <div class="fusion-card-header">
          <span>视频融合拼接</span>
          <el-button
            type="primary"
            plain
            :disabled="!canGoStreamDistribution"
            :title="goStreamDistributionTitle"
            @click="goStreamDistribution"
          >
            视频流分发
          </el-button>
        </div>
      </template>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        class="fusion-flow-tip"
        title="① 选方案并「融合拼接」→ ② 本页预览并调参数（改后点「应用几何并重启拼接」）→ ③ 可在「视频流分发」查看分发状态。切换页面时后端 FFmpeg/ZLM 持续推流不断开，仅本页播放器暂停/恢复；拼接成功后将自动绑定分发。"
      />

      <div class="fusion-page-shell">
        <aside class="fusion-aside" aria-label="融合方案">
          <div class="fusion-aside-inner">
            <section class="fusion-aside-section">
              <div class="fusion-aside-h">融合方案</div>
              <div class="trial-label">选择已生效的融合方案</div>
              <el-select
                v-model="selectedPlanId"
                filterable
                clearable
                placeholder="请选择方案"
                class="fusion-aside-select"
                :loading="plansLoading"
              >
                <el-option
                  v-for="p in activatedPlans"
                  :key="p.id"
                  :label="planOptionLabel(p)"
                  :value="p.id"
                />
              </el-select>
              <el-descriptions v-if="selectedPlan" :column="1" border size="small" class="plan-preview-desc fusion-aside-desc">
                <el-descriptions-item label="方案名称">{{ selectedPlan.planName }}</el-descriptions-item>
                <el-descriptions-item label="摄像机组合">
                  <span v-if="selectedPlanCameraComboDisplay" class="cam-combo-names">{{ selectedPlanCameraComboDisplay }}</span>
                  <code v-else-if="selectedPlan.cameraIds" class="cam-combo">{{ selectedPlan.cameraIds }}</code>
                  <span v-else>—</span>
                </el-descriptions-item>
                <el-descriptions-item label="接缝策略">{{ selectedPlan.seamStrategy || '—' }}</el-descriptions-item>
                <el-descriptions-item label="标定就绪">
                  <el-tag :type="selectedPlan.calibrationReady ? 'success' : 'warning'" size="small">
                    {{ selectedPlan.calibrationSummary || '—' }}
                  </el-tag>
                  <span v-if="selectedPlan.requireCalibration === 0" class="fusion-calib-hint">（方案未强制全部标定）</span>
                </el-descriptions-item>
              </el-descriptions>
              <el-alert
                v-if="selectedPlan && selectedPlan.requireCalibration !== 0 && !selectedPlan.calibrationReady"
                type="warning"
                :closable="false"
                show-icon
                class="fusion-calib-warn"
                title="当前方案要求全部摄像机已完成畸变标定，请先在「畸变校正处理」完成绑定后再启动拼接。"
              />

              <div class="fusion-stitch-actions">
                <el-button
                  type="primary"
                  :loading="fusionStitchLoading"
                  :disabled="!selectedPlanId || !canStartFusionStitch"
                  @click="onFusionStitchStart"
                >
                  融合拼接
                </el-button>
                <el-button :disabled="!fusionStitchRunning || fusionStitchLoading" @click="onFusionStitchStop">
                  停止拼接
                </el-button>
              </div>

              <div v-if="showFusionStitchTuning" class="fusion-geo-panel">
                <div class="fusion-aside-h fusion-geo-subh">双路横拼接缝微调</div>
                <p class="fusion-geo-tip">
                  适用于<strong>两路「同层」</strong>方案（非跨层、非多区域）。接缝处景物「双影」时：增大<strong>右路左裁</strong>或<strong>左路右裁</strong>；左/右路略歪时分别调<strong>左路旋转</strong>、<strong>右路旋转</strong>（旋转后服务端会裁掉四角黑边并将有效画面缩放铺满原分辨率，再参与羽化拼接）。仍发虚时可关闭羽化「自动」并略减小手动带宽。修改后需重新编码，请点击「应用几何并重启拼接」。
                </p>
                <div class="fusion-geo-row">
                  <div class="fusion-geo-label">左路右裁（接缝往右移） {{ stitchLeftTrim }} px</div>
                  <el-slider v-model="stitchLeftTrim" :min="0" :max="400" :step="2" show-input :show-input-controls="false" />
                </div>
                <div class="fusion-geo-row">
                  <div class="fusion-geo-label">左路旋转（度，水平微调） {{ stitchLeftRotate.toFixed(2) }}°</div>
                  <el-slider v-model="stitchLeftRotate" :min="-15" :max="15" :step="0.1" show-input :show-input-controls="false" />
                </div>
                <div class="fusion-geo-row">
                  <div class="fusion-geo-label">右路左裁（减轻重叠双影） {{ stitchRightTrim }} px</div>
                  <el-slider v-model="stitchRightTrim" :min="0" :max="400" :step="2" show-input :show-input-controls="false" />
                </div>
                <div class="fusion-geo-row">
                  <div class="fusion-geo-label">右路旋转（度，水平微调） {{ stitchRightRotate.toFixed(2) }}°</div>
                  <el-slider v-model="stitchRightRotate" :min="-15" :max="15" :step="0.1" show-input :show-input-controls="false" />
                </div>
                <div class="fusion-geo-row">
                  <div class="fusion-geo-label fusion-geo-label-row">
                    <span>羽化带宽</span>
                    <el-switch v-model="stitchOverlapAuto" active-text="自动" inactive-text="手动" />
                  </div>
                  <el-slider
                    v-if="!stitchOverlapAuto"
                    v-model="stitchOverlap"
                    :min="16"
                    :max="240"
                    :step="2"
                    show-input
                    :show-input-controls="false"
                  />
                </div>
                <el-button
                  type="warning"
                  plain
                  class="fusion-geo-apply"
                  :disabled="!fusionStitchRunning || fusionStitchLoading || !selectedPlanId"
                  @click="onApplyFusionStitchGeometry"
                >
                  应用几何并重启拼接
                </el-button>
              </div>
            </section>

            <section class="fusion-aside-section fusion-aside-section-divider">
              <div class="fusion-aside-h">操作说明</div>
              <ul class="fusion-twin-tips">
                <li><strong>左键拖动</strong>：旋转视角</li>
                <li><strong>右键拖动</strong>：平移场景</li>
                <li><strong>滚轮</strong>：缩放</li>
              </ul>
              <p class="fusion-twin-note fusion-aside-note">WebGL 视频纹理绑定本页隐藏 video，与 HLS 解码同源、无第二路拉流。</p>
            </section>
          </div>
        </aside>

        <div class="fusion-main">
          <div class="fusion-twin-card">
            <!-- 隐藏：同一路解码供 HLS.js 与 3D VideoTexture 共用，不在页面上再画一遍平面视频 -->
            <video
              ref="fusionVideoRef"
              class="fusion-hidden-source-video"
              muted
              playsinline
              @play="onFusionVideoPlay"
              @pause="onFusionVideoPause"
            />
            <div class="fusion-twin-head">
              <div class="fusion-twin-head-text">
                <span class="fusion-twin-title">融合全景 · 数字孪生示意</span>
                <span class="fusion-twin-sub">厂房场景中正门与侧窗映射融合 HLS；启动「融合拼接」后在此预览与操控播放。</span>
              </div>
            </div>
            <div class="fusion-twin-body fusion-twin-body-main-only">
              <div class="fusion-twin-view-col">
                <div ref="fusionTwinContainerRef" class="fusion-twin-viewport" />
                <div class="fusion-twin-playbar" role="group" aria-label="融合预览控制">
                  <el-button
                    type="primary"
                    circle
                    size="small"
                    class="fusion-twin-playbtn"
                    :disabled="!fusionStitchRunning"
                    :aria-label="fusionPreviewIsPlaying ? '暂停' : '播放'"
                    @click="toggleFusionPreviewPlay"
                  >
                    <el-icon :size="18">
                      <VideoPause v-if="fusionPreviewIsPlaying" />
                      <VideoPlay v-else />
                    </el-icon>
                  </el-button>
                  <span class="fusion-twin-time" role="status" aria-live="polite">{{ fusionPreviewTimeText }}</span>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </el-card>
  </div>
</template>

<script>
export default { name: 'FusionDemo' }
</script>

<script setup>
import { ref, computed, watch, onMounted, onUnmounted, onActivated, onDeactivated, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { VideoPlay, VideoPause } from '@element-plus/icons-vue'
import Hls from 'hls.js'
import {
  getFusionPlansActivated,
  startFusionStitchByPlan,
  stopFusionStitch,
  stopFusionStitchByPlan,
  getFusionStitchStatus
} from '@/api/demoProcessing'
import { getDeviceList } from '@/api/videoDevice'
import { sameOriginZlmHlsIfLocalHost } from '@/utils/zlmPlayUrl'
import { createFusionDigitalTwinScene } from '@/utils/fusionDigitalTwinThree'
import { useFusionStreamStore } from '@/store/fusionStream'

const route = useRoute()
const fusionStreamStore = useFusionStreamStore()
const router = useRouter()

const FUSION_ACTIVE_PLAN_KEY = 'pv.fusion.activePlanId'

const canGoStreamDistribution = computed(
  () => fusionStitchRunning.value && !!(fusionHlsUrl.value || fusionStreamStore.streamKey)
)

const goStreamDistributionTitle = computed(() => {
  if (canGoStreamDistribution.value) {
    return '当前全景实时流已在输出，前往「视频流分发」查看状态'
  }
  if (!selectedPlanId.value) return '请先选择融合方案'
  if (!fusionStitchRunning.value) return '请先点击「融合拼接」并等待出流后再前往分发'
  return '全景流尚未就绪，请稍候'
})

function goStreamDistribution() {
  if (!canGoStreamDistribution.value) {
    ElMessage.warning(goStreamDistributionTitle.value)
    return
  }
  const q = selectedPlanId.value != null ? { fusionPlanId: String(selectedPlanId.value) } : {}
  router.push({ path: '/stream/distribution', query: q })
}

const activatedPlans = ref([])
const allDevices = ref([])
const plansLoading = ref(false)
const selectedPlanId = ref(null)

const selectedPlan = computed(() => activatedPlans.value.find((p) => p.id === selectedPlanId.value) || null)

const canStartFusionStitch = computed(() => {
  const p = selectedPlan.value
  if (!p) return false
  if (p.requireCalibration === 0) return true
  return p.calibrationReady !== false
})

/** 与后端一致：仅「同层」双路走羽化接缝（HORIZONTAL_FEATHER）；「多区域」双路为普通 hstack */
const showFusionStitchTuning = computed(() => {
  const p = selectedPlan.value
  if (!p?.cameraIds) return false
  const ft = String(p.fusionType || '').trim()
  if (ft.includes('跨层') || ft.includes('多区域')) return false
  const ids = parseCameraIdsFromPlan(p.cameraIds)
  return ids.length === 2
})

const stitchLeftTrim = ref(0)
const stitchRightTrim = ref(0)
const stitchOverlapAuto = ref(true)
const stitchOverlap = ref(64)
const stitchLeftRotate = ref(0)
const stitchRightRotate = ref(0)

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
  // 不在下拉清空/重进页面时自动 stop，避免误停正在供「视频流分发」使用的后端拼接流
  if (newVal !== oldVal) {
    stitchLeftTrim.value = 0
    stitchRightTrim.value = 0
    stitchOverlapAuto.value = true
    stitchOverlap.value = 64
    stitchLeftRotate.value = 0
    stitchRightRotate.value = 0
  }
})

const fusionStitchLoading = ref(false)
const fusionStitchRunning = ref(false)
const fusionHlsUrl = ref('')
const fusionVideoRef = ref(null)
const fusionTwinContainerRef = ref(null)
let fusionTwinSceneHandle = null
const fusionPreviewTimeText = ref('00:00')
const fusionPreviewIsPlaying = ref(false)
let fusionPreviewHls = null
let fusionPlaybackRafId = null
let fusionPlayFallbackTimer = null
let fusionStallCheckTimer = null
let fusionLastPlayPos = 0
let fusionStallTicks = 0

/** 后端 FFmpeg 保活：进程退出后自动再次 start-by-plan，实现长时间实时预览 */
let fusionBackendWatchId = null
let fusionReconnectInFlight = false
let fusionRestartEpochStart = 0
let fusionRestartCountInEpoch = 0
let fusionLastAutoRestartAt = 0
let fusionStartupGraceUntil = 0
/** 连续若干次状态接口均返回「未运行」才判定为真掉线，避免偶发抖动导致整段重拼 */
let fusionConsecutiveBackendDownPolls = 0
const FUSION_BACKEND_POLL_MS = 4000
/** 与 POLL 配合：默认约 4×4s≈16s 确认掉线后再自动重连（启动宽限期之后） */
const FUSION_BACKEND_DOWN_CONFIRM_TICKS = 4
const FUSION_RESTART_EPOCH_MS = 5 * 60 * 1000
const FUSION_RESTART_MAX_PER_EPOCH = 15
const FUSION_RESTART_COOLDOWN_MS = 18000
const FUSION_STARTUP_GRACE_MS = 12000

/** @param {number | null} [planIdOverride] 自动重连等场景下显式传入方案 ID */
function buildFusionStitchStartPayload(planIdOverride) {
  const pid = planIdOverride != null ? planIdOverride : selectedPlanId.value
  const base = { planId: pid }
  if (pid == null) return base
  if (!showFusionStitchTuning.value) return base
  return {
    ...base,
    leftTrimPixels: stitchLeftTrim.value,
    rightTrimPixels: stitchRightTrim.value,
    leftRotateDegrees: stitchLeftRotate.value,
    rightRotateDegrees: stitchRightRotate.value,
    ...(stitchOverlapAuto.value ? {} : { overlapPixels: stitchOverlap.value })
  }
}

function applyFusionSessionDto(d) {
  if (!d) return
  fusionHlsUrl.value = d.hlsUrl ? String(d.hlsUrl) : ''
  const pid = selectedPlanId.value
  const name = selectedPlan.value?.planName || fusionStreamStore.activePlanName
  if (pid != null && (d.running || d.streamKey)) {
    fusionStreamStore.syncFromStatus(pid, name, d)
  }
}

function clearFusionHlsUrl() {
  fusionHlsUrl.value = ''
}

function stopFusionBackendWatch() {
  if (fusionBackendWatchId != null) {
    clearInterval(fusionBackendWatchId)
    fusionBackendWatchId = null
  }
}

function startFusionBackendWatch(planId) {
  stopFusionBackendWatch()
  fusionBackendWatchId = setInterval(() => {
    void tickFusionBackendWatch(planId)
  }, FUSION_BACKEND_POLL_MS)
}

async function mountFusionPlayerFromResponse(res) {
  await nextTick()
  const v = fusionVideoRef.value
  if (!v) {
    ElMessage.warning('播放器未就绪，请重试')
    return false
  }
  resetFusionPreviewPlaybackUi()
  destroyFusionHls()
  attachFusionHls(v, pickPlaylistFromFusionRes(res))
  startFusionStallDetection()
  fusionTwinSceneHandle?.ensureVideoTexture?.()
  fusionStitchRunning.value = true
  applyFusionSessionDto(res?.data)
  return true
}

function beginFusionBackendSupervision(planId) {
  fusionStartupGraceUntil = Date.now() + FUSION_STARTUP_GRACE_MS
  fusionRestartEpochStart = Date.now()
  fusionRestartCountInEpoch = 0
  fusionConsecutiveBackendDownPolls = 0
  stopFusionBackendWatch()
  startFusionBackendWatch(planId)
}

async function tickFusionBackendWatch(planId) {
  if (!fusionStitchRunning.value || selectedPlanId.value !== planId) {
    stopFusionBackendWatch()
    return
  }
  if (fusionStitchLoading.value || fusionReconnectInFlight) return
  if (Date.now() < fusionStartupGraceUntil) return
  let backendRunning = true
  let st = null
  try {
    st = await getFusionStitchStatus(planId)
    backendRunning = !!(st?.data && st.data.running)
  } catch {
    return
  }
  if (backendRunning) {
    fusionConsecutiveBackendDownPolls = 0
    if (st?.data) {
      applyFusionSessionDto(st.data)
    }
    return
  }
  fusionConsecutiveBackendDownPolls += 1
  if (fusionConsecutiveBackendDownPolls < FUSION_BACKEND_DOWN_CONFIRM_TICKS) {
    return
  }

  const now = Date.now()
  if (now - fusionRestartEpochStart > FUSION_RESTART_EPOCH_MS) {
    fusionRestartEpochStart = now
    fusionRestartCountInEpoch = 0
  }
  if (fusionRestartCountInEpoch >= FUSION_RESTART_MAX_PER_EPOCH) {
    ElMessage.error('融合输出多次中断，已停止自动重连，请检查摄像机与网络后手动点击「融合拼接」')
    fusionStitchRunning.value = false
    stopFusionBackendWatch()
    destroyFusionHls()
    const v = fusionVideoRef.value
    if (v) {
      try {
        v.pause()
      } catch (e) {
        /* ignore */
      }
      v.removeAttribute('src')
      v.load?.()
    }
    fusionTwinSceneHandle?.clearPlayback?.()
    return
  }
  if (now - fusionLastAutoRestartAt < FUSION_RESTART_COOLDOWN_MS) return
  fusionLastAutoRestartAt = now
  fusionRestartCountInEpoch += 1
  fusionReconnectInFlight = true
  ElMessage.info('检测到融合输出中断，正在自动重连…')
  fusionStitchLoading.value = true
  fusionStartupGraceUntil = Date.now() + FUSION_STARTUP_GRACE_MS
  try {
    const res = await startFusionStitchByPlan(buildFusionStitchStartPayload(planId))
    if (selectedPlanId.value !== planId) return
    await mountFusionPlayerFromResponse(res)
    fusionConsecutiveBackendDownPolls = 0
  } catch (e) {
    console.error(e)
    ElMessage.warning('自动重连失败，将继续尝试')
  } finally {
    fusionStitchLoading.value = false
    fusionReconnectInFlight = false
  }
}

const clearFusionPlayFallbackTimer = () => {
  if (fusionPlayFallbackTimer != null) {
    clearTimeout(fusionPlayFallbackTimer)
    fusionPlayFallbackTimer = null
  }
}

let fusionTotalStallTicks = 0

function stopFusionStallDetection() {
  if (fusionStallCheckTimer != null) {
    clearInterval(fusionStallCheckTimer)
    fusionStallCheckTimer = null
  }
  fusionStallTicks = 0
  fusionTotalStallTicks = 0
  fusionLastPlayPos = 0
}

function startFusionStallDetection() {
  stopFusionStallDetection()
  fusionStallCheckTimer = setInterval(() => {
    const v = fusionVideoRef.value
    if (!v || v.paused || !fusionStitchRunning.value) return
    const pos = v.currentTime
    if (pos > 0 && pos === fusionLastPlayPos) {
      fusionStallTicks++
      fusionTotalStallTicks++

      // 第一级（~5s）：尝试跳转到直播同步位置
      if (fusionStallTicks >= 2 && fusionPreviewHls) {
        const target = fusionPreviewHls.liveSyncPosition
        if (target != null && Number.isFinite(target) && target > pos + 0.5) {
          v.currentTime = target
          fusionStallTicks = 0
          return
        }
      }

      // 第二级（~7.5s）：recoverMediaError
      if (fusionStallTicks >= 3 && fusionPreviewHls) {
        try { fusionPreviewHls.recoverMediaError() } catch {}
        fusionStallTicks = 0
        return
      }

      // 第三级（~7.5s 且无 HLS.js）：用 buffered 末端
      if (fusionStallTicks >= 3 && !fusionPreviewHls) {
        if (v.buffered && v.buffered.length > 0) {
          const end = v.buffered.end(v.buffered.length - 1)
          if (end > pos + 0.5) v.currentTime = end - 0.5
        }
        fusionStallTicks = 0
      }

      // 第四级（累计 ~25s 停顿）：销毁并重新挂载 HLS 播放器
      if (fusionTotalStallTicks >= 10) {
        fusionTotalStallTicks = 0
        fusionStallTicks = 0
        if (fusionPreviewHls && fusionHlsUrl.value) {
          const src = fusionPreviewHls.url || fusionHlsUrl.value
          destroyFusionHls()
          attachFusionHls(v, src)
        }
      }
    } else {
      fusionStallTicks = 0
      fusionTotalStallTicks = 0
    }
    fusionLastPlayPos = pos
  }, 2500)
}

function pickPlaylistFromFusionRes(res) {
  const d = res?.data
  const pid = selectedPlanId.value
  const fallbackKey = pid != null ? `fusion-plan-${pid}` : 'fusion-plan-0'
  if (!d) return `/media/hls/${fallbackKey}/index.m3u8`
  if (d.hlsUrl && String(d.hlsUrl).startsWith('http')) {
    return sameOriginZlmHlsIfLocalHost(String(d.hlsUrl))
  }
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

const onFusionVideoPlay = () => {
  fusionPreviewIsPlaying.value = true
  updateFusionPlaybackDisplayTime()
  startFusionPlaybackRafLoop()
}

const onFusionVideoPause = () => {
  cancelFusionPlaybackRafLoop()
  fusionPreviewIsPlaying.value = false
  updateFusionPlaybackDisplayTime()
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

function disposeFusionTwinScene() {
  if (fusionTwinSceneHandle) {
    try {
      fusionTwinSceneHandle.dispose()
    } catch (e) {
      /* ignore */
    }
    fusionTwinSceneHandle = null
  }
}

function mountFusionTwinScene() {
  disposeFusionTwinScene()
  const el = fusionTwinContainerRef.value
  if (!el) return
  fusionTwinSceneHandle = createFusionDigitalTwinScene({
    container: el,
    getVideo: () => fusionVideoRef.value
  })
}

const destroyFusionHls = () => {
  clearFusionPlayFallbackTimer()
  stopFusionStallDetection()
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
  let playStarted = false
  const tryPlayWhenReady = () => {
    if (playStarted) return
    playStarted = true
    clearFusionPlayFallbackTimer()
    void videoEl.play().catch(() => {})
  }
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
      lowLatencyMode: true,
      // 融合直播：低延迟模式 + 适度缓冲，兼顾实时性与稳定性
      liveSyncDurationCount: 4,
      liveMaxLatencyDurationCount: 12,
      maxBufferLength: 45,
      maxBufferHole: 2.5,
      nudgeMaxRetry: 24
    })
    fusionPreviewHls = hls
    let hlsFatalRecoveries = 0
    hls.on(Hls.Events.ERROR, (_, data) => {
      if (!data.fatal) return
      if (data.type === 'networkError' && hlsFatalRecoveries < 5) {
        hlsFatalRecoveries += 1
        try {
          hls.startLoad()
          return
        } catch (e) {
          /* fall through */
        }
      }
      if (data.type === 'mediaError' && hlsFatalRecoveries < 8) {
        hlsFatalRecoveries += 1
        try {
          hls.recoverMediaError()
          return
        } catch (e) {
          /* fall through */
        }
      }
      onFatal('融合预览播放失败：' + (data.type || '') + ' ' + (data.details || ''))
    })
    hls.once(Hls.Events.FRAG_BUFFERED, tryPlayWhenReady)
    hls.once(Hls.Events.MANIFEST_PARSED, () => {
      fusionPlayFallbackTimer = setTimeout(tryPlayWhenReady, 1200)
    })
    hls.loadSource(playlistSrc)
    hls.attachMedia(videoEl)
  } else if (videoEl.canPlayType('application/vnd.apple.mpegurl')) {
    const onLoadedData = () => {
      videoEl.removeEventListener('loadeddata', onLoadedData)
      tryPlayWhenReady()
    }
    videoEl.addEventListener('loadeddata', onLoadedData)
    fusionPlayFallbackTimer = setTimeout(() => {
      videoEl.removeEventListener('loadeddata', onLoadedData)
      tryPlayWhenReady()
    }, 1500)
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
    const res = await startFusionStitchByPlan(buildFusionStitchStartPayload(planIdStarted))
    if (selectedPlanId.value == null) {
      stopFusionBackendWatch()
      try {
        await stopFusionStitchByPlan(planIdStarted)
      } catch (e) {
        /* ignore */
      }
      resetFusionPreviewPlaybackUi()
      destroyFusionHls()
      const v0 = fusionVideoRef.value
      if (v0) {
        try {
          v0.pause()
        } catch (e) {
          /* ignore */
        }
        v0.removeAttribute('src')
        v0.load?.()
      }
      fusionTwinSceneHandle?.clearPlayback?.()
      fusionStitchRunning.value = false
      return
    }
    const ok = await mountFusionPlayerFromResponse(res)
    if (!ok) return
    try {
      sessionStorage.setItem(FUSION_ACTIVE_PLAN_KEY, String(planIdStarted))
    } catch {
      /* ignore */
    }
    beginFusionBackendSupervision(planIdStarted)
    if (res.data?.degradedFusion) {
      ElMessage.warning(res.data.degradedFusionSummary || '部分摄像机故障，已自动降级拼接')
    }
    if (res.data?.distortionRemapSummary) {
      ElMessage.info(res.data.distortionRemapSummary)
    }
  } catch (e) {
    fusionStitchRunning.value = false
    stopFusionBackendWatch()
    console.error(e)
  } finally {
    fusionStitchLoading.value = false
  }
}

async function onApplyFusionStitchGeometry() {
  if (!selectedPlanId.value) return
  if (!fusionStitchRunning.value) {
    ElMessage.info('请先启动「融合拼接」出流后，再应用几何参数')
    return
  }
  const pid = selectedPlanId.value
  fusionStitchLoading.value = true
  try {
    const res = await startFusionStitchByPlan(buildFusionStitchStartPayload(pid))
    if (selectedPlanId.value !== pid) return
    const ok = await mountFusionPlayerFromResponse(res)
    if (!ok) return
    beginFusionBackendSupervision(pid)
    fusionConsecutiveBackendDownPolls = 0
    ElMessage.success('已按当前几何参数重新启动拼接')
    if (res.data?.degradedFusion) {
      ElMessage.warning(res.data.degradedFusionSummary || '部分摄像机故障，已自动降级拼接')
    }
    if (res.data?.distortionRemapSummary) {
      ElMessage.info(res.data.distortionRemapSummary)
    }
  } catch (e) {
    console.error(e)
    const msg = e?.response?.data?.message || e?.message || '未知错误'
    ElMessage.error('应用几何参数失败：' + msg)
  } finally {
    fusionStitchLoading.value = false
  }
}

async function onFusionStitchStop() {
  stopFusionBackendWatch()
  clearFusionHlsUrl()
  fusionStitchLoading.value = true
  const pid = selectedPlanId.value
  try {
    if (pid != null) {
      await stopFusionStitchByPlan(pid)
    } else {
      await stopFusionStitch()
    }
  } catch (e) {
    console.error(e)
  } finally {
    fusionStitchLoading.value = false
  }
  resetFusionPreviewPlaybackUi()
  destroyFusionHls()
  const v = fusionVideoRef.value
  if (v) {
    try {
      v.pause()
    } catch (e) {
      /* ignore */
    }
    v.removeAttribute('src')
    v.load?.()
  }
  fusionTwinSceneHandle?.clearPlayback?.()
  fusionStitchRunning.value = false
  fusionStreamStore.clear()
  try {
    sessionStorage.removeItem(FUSION_ACTIVE_PLAN_KEY)
  } catch {
    /* ignore */
  }
}

function planOptionLabel(p) {
  const tag = p.isActive === 1 ? '【已生效】' : ''
  const cal = p.calibrationSummary ? ` · ${p.calibrationSummary}` : ''
  const warn = p.requireCalibration !== 0 && !p.calibrationReady ? ' ⚠' : ''
  return `${tag}${p.planName} (ID:${p.id})${cal}${warn}`
}

function ensureSelectedPlanStillValid() {
  const list = activatedPlans.value
  if (!list.length) {
    if (!fusionStitchRunning.value) {
      selectedPlanId.value = null
    }
    return
  }
  if (selectedPlanId.value != null && !list.some((p) => p.id === selectedPlanId.value)) {
    if (!fusionStitchRunning.value) {
      selectedPlanId.value = null
    }
  }
}

/** 从分发页返回或刷新后：若后端拼接仍在跑，恢复预览与保活轮询（不重新 start，避免断流） */
async function restoreFromBackendIfRunning() {
  let planId = selectedPlanId.value
  const q = route.query.fusionPlanId
  if (planId == null && q != null && q !== '') {
    const n = Number(q)
    if (!Number.isNaN(n)) planId = n
  }
  if (planId == null || Number.isNaN(planId)) {
    try {
      const saved = sessionStorage.getItem(FUSION_ACTIVE_PLAN_KEY)
      if (saved) planId = Number(saved)
    } catch {
      /* ignore */
    }
  }
  if ((planId == null || Number.isNaN(planId)) && activatedPlans.value.length) {
    for (const p of activatedPlans.value) {
      if (p.id == null) continue
      try {
        const st = await getFusionStitchStatus(p.id)
        if (st?.data?.running || st?.data?.streamKey) {
          planId = p.id
          break
        }
      } catch {
        /* ignore */
      }
    }
  }
  if (planId == null || Number.isNaN(planId)) return

  if (fusionStitchRunning.value && selectedPlanId.value === planId && fusionBackendWatchId != null) {
    return
  }

  let st
  try {
    st = await getFusionStitchStatus(planId)
  } catch {
    return
  }
  const d = st?.data
  if (!d?.running && !d?.streamKey) return

  selectedPlanId.value = planId
  fusionStitchRunning.value = true
  applyFusionSessionDto(d)
  await nextTick()
  const v = fusionVideoRef.value
  if (v) {
    resetFusionPreviewPlaybackUi()
    destroyFusionHls()
    attachFusionHls(v, pickPlaylistFromFusionRes(st))
    startFusionStallDetection()
    fusionTwinSceneHandle?.ensureVideoTexture?.()
  }
  beginFusionBackendSupervision(planId)
}

function pauseFusionPreviewOnly() {
  stopFusionBackendWatch()
  resetFusionPreviewPlaybackUi()
  destroyFusionHls()
  const v = fusionVideoRef.value
  if (v) {
    try {
      v.pause()
    } catch {
      /* ignore */
    }
  }
  // 保持 fusionStitchRunning / fusionStreamStore，后端 FFmpeg 与 ZLM 推流不中断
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
    if (!fusionStitchRunning.value) {
      selectedPlanId.value = null
    }
  } finally {
    plansLoading.value = false
  }
}

onMounted(async () => {
  void loadAllDevices()
  await loadActivatedPlans()
  await nextTick(() => {
    mountFusionTwinScene()
  })
  await restoreFromBackendIfRunning()
})

onActivated(async () => {
  // keep-alive 下从「融合方案切换」返回时不会再次 onMounted，需刷新已生效方案下拉列表
  await loadActivatedPlans()
  await nextTick(() => {
    if (!fusionTwinSceneHandle) mountFusionTwinScene()
  })
  await restoreFromBackendIfRunning()
})

onDeactivated(() => {
  pauseFusionPreviewOnly()
})

onUnmounted(() => {
  disposeFusionTwinScene()
  pauseFusionPreviewOnly()
})
</script>

<style scoped>
.fusion-demo {
  padding: 0;
}
.fusion-flow-tip {
  margin-bottom: 14px;
}
.fusion-calib-warn {
  margin-top: 10px;
}
.fusion-calib-hint {
  margin-left: 6px;
  font-size: 12px;
  color: rgba(200, 212, 232, 0.5);
}
.fusion-page-shell {
  display: flex;
  align-items: stretch;
  gap: 16px;
  margin-top: 4px;
  min-height: 480px;
}
.fusion-aside {
  flex: 0 0 clamp(272px, 26vw, 360px);
  min-width: 0;
}
.fusion-aside-inner {
  height: 100%;
  min-height: 420px;
  max-height: calc(100vh - 200px);
  overflow-y: auto;
  padding: 14px 14px 16px;
  border-radius: 10px;
  border: 1px solid rgba(0, 180, 224, 0.2);
  background: linear-gradient(180deg, #081424 0%, #040d18 100%);
  box-sizing: border-box;
}
.fusion-aside-section-divider {
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px solid rgba(0, 180, 224, 0.12);
}
.fusion-aside-h {
  font-size: 13px;
  font-weight: 600;
  color: #c8d4e8;
  margin-bottom: 10px;
  letter-spacing: 0.02em;
}
.fusion-aside-select {
  width: 100%;
  margin-bottom: 12px;
}
.fusion-aside-desc {
  margin-bottom: 12px;
}
.fusion-aside-note {
  margin-top: 10px;
}
.fusion-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}
.trial-label {
  font-size: 12px;
  color: rgba(200, 212, 232, 0.6);
  margin-bottom: 6px;
}
.cam-combo {
  color: #00b4e0;
  font-size: 12px;
  word-break: break-all;
}
.cam-combo-names {
  color: #c8d4e8;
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
  max-width: none;
}
.fusion-stitch-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 0;
}
.fusion-geo-panel {
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px solid rgba(0, 180, 224, 0.12);
}
.fusion-geo-subh {
  margin-bottom: 8px;
}
.fusion-geo-tip {
  margin: 0 0 12px;
  font-size: 12px;
  line-height: 1.55;
  color: rgba(200, 212, 232, 0.6);
}
.fusion-geo-row {
  margin-bottom: 12px;
}
.fusion-geo-label {
  font-size: 12px;
  color: rgba(200, 212, 232, 0.8);
  margin-bottom: 6px;
}
.fusion-geo-label-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}
.fusion-geo-apply {
  width: 100%;
  margin-top: 4px;
}
.fusion-hidden-source-video {
  position: absolute;
  width: 4px;
  height: 4px;
  opacity: 0.02;
  pointer-events: none;
  left: 0;
  top: 0;
  z-index: 0;
  object-fit: fill;
}
/* —— 融合全景 · Three.js 数字孪生示意 —— */
.fusion-twin-card {
  margin-top: 0;
  flex: 1;
  min-height: 420px;
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: none;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid rgba(0, 180, 224, 0.2);
  background: linear-gradient(180deg, #081424 0%, #020810 100%);
  position: relative;
}
.fusion-twin-head {
  flex-shrink: 0;
  padding: 12px 16px 10px;
  border-bottom: 1px solid rgba(0, 180, 224, 0.15);
  background: rgba(8, 20, 36, 0.6);
}
.fusion-twin-head-text {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.fusion-twin-title {
  font-size: 15px;
  font-weight: 600;
  color: #c8d4e8;
}
.fusion-twin-sub {
  font-size: 12px;
  color: rgba(200, 212, 232, 0.6);
  line-height: 1.45;
}
.fusion-twin-body {
  display: flex;
  flex-wrap: nowrap;
  flex: 1;
  min-height: 0;
}
.fusion-twin-body-main-only {
  flex-direction: column;
}
.fusion-twin-view-col {
  flex: 1 1 auto;
  min-width: 0;
  min-height: 360px;
  display: flex;
  flex-direction: column;
  position: relative;
}
.fusion-twin-viewport {
  flex: 1 1 auto;
  min-height: 320px;
  position: relative;
  background: #020508;
}
.fusion-twin-playbar {
  flex-shrink: 0;
  display: flex;
  flex-direction: row;
  align-items: center;
  gap: 10px;
  padding: 10px 12px 12px;
  background: linear-gradient(to top, rgba(8, 10, 16, 0.96), rgba(8, 10, 16, 0.72));
  border-top: 1px solid rgba(0, 180, 224, 0.12);
}
.fusion-twin-playbtn {
  flex-shrink: 0;
}
.fusion-twin-time {
  font-variant-numeric: tabular-nums;
  font-size: 14px;
  color: #c8d4e8;
  letter-spacing: 0.04em;
}
.fusion-twin-tips {
  margin: 0;
  padding-left: 18px;
  font-size: 12px;
  color: rgba(200, 212, 232, 0.8);
  line-height: 1.65;
}
.fusion-twin-tips strong {
  color: #00b4e0;
  font-weight: 600;
}
.fusion-twin-note {
  margin: 0;
  font-size: 11px;
  line-height: 1.55;
  color: rgba(200, 212, 232, 0.6);
}
@media (max-width: 960px) {
  .fusion-page-shell {
    flex-direction: column;
  }
  .fusion-aside {
    flex: 1 1 auto;
    width: 100%;
  }
  .fusion-aside-inner {
    max-height: none;
    min-height: 0;
  }
}
</style>
