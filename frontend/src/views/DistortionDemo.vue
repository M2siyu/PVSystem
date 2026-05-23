<template>
  <div class="distortion-demo">
    <el-container class="rx-fr12-layout" direction="horizontal">
      <el-aside width="280px" class="cam-aside">
        <div class="aside-head">
          <span class="aside-title">摄像机 ID</span>
          <span class="aside-sub">RX-FR1.2</span>
        </div>
        <el-input
          v-model="deviceFilter"
          clearable
          size="small"
          placeholder="筛选名称或 ID"
          class="aside-filter"
        />
        <el-scrollbar class="aside-scroll">
          <div
            v-for="d in filteredDevices"
            :key="d.id"
            class="cam-item"
            :class="{ active: deviceId === d.id }"
            role="button"
            tabindex="0"
            @click="selectDevice(d.id)"
            @keydown.enter.prevent="selectDevice(d.id)"
          >
            <div class="cam-name">{{ d.deviceName || '未命名设备' }}</div>
            <div class="cam-id">
              ID {{ d.id }}
              <el-tag v-if="deviceCalibrationBound[d.id]" size="small" type="success" class="cam-bind-tag">
                已绑定
              </el-tag>
            </div>
          </div>
          <el-empty v-if="!filteredDevices.length" description="暂无设备" :image-size="72" />
        </el-scrollbar>
      </el-aside>
      <el-main class="cam-main">
        <el-card>
          <template #header>
            <span>畸变校正处理（全景视频流几何校正）</span>
          </template>
          <el-alert
            v-if="!isAdmin"
            type="info"
            :closable="false"
            show-icon
            style="margin-bottom: 16px"
            title="当前为普通用户：可查看实时监控画面；标定文件上传仅管理员可操作。"
          />
          <template v-if="!deviceId">
            <el-empty description="请从左侧列表选择一台摄像机" />
          </template>
          <template v-else>
            <div class="current-bar">
              当前摄像机：<strong>{{ currentDeviceLabel }}</strong>
            </div>
            <el-alert
              v-if="status?.validationStatus === 'NONE'"
              type="info"
              :closable="false"
              show-icon
              style="margin-bottom: 16px"
              title="该设备尚未绑定标定参数文件。上传校验通过后将与此设备持久绑定；再次选择本设备时将自动从磁盘加载、校验并展示。"
            />
            <el-form label-width="140px" class="form-row">
              <el-form-item label="标定参数文件">
                <el-upload
                  v-model:file-list="uploadFileList"
                  :auto-upload="false"
                  :limit="1"
                  :disabled="!isAdmin"
                  :on-change="onFileChange"
                  :on-remove="onFileRemove"
                  :on-exceed="onExceed"
                  accept=".yaml,.yml,.json,.xml,.txt"
                >
                  <el-button type="primary" :disabled="!isAdmin">选择文件</el-button>
                </el-upload>
              </el-form-item>
              <el-form-item>
                <el-button
                  type="success"
                  :disabled="!isAdmin || !file"
                  @click="doUpload"
                >
                  上传并校验
                </el-button>
              </el-form-item>
            </el-form>
            <el-descriptions
              v-if="showBoundCalibrationUi"
              :column="1"
              border
              title="已绑定标定文件与校验"
              style="margin-bottom: 16px"
            >
              <el-descriptions-item label="参数校验">
                {{ validationLabel(status.validationStatus) }}
                <span v-if="status.validationMessage" class="sub">
                  — {{ status.validationMessage }}
                </span>
              </el-descriptions-item>
              <el-descriptions-item label="已持久化文件">
                {{ status.fileName || '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="大小 / 上传时间">
                {{ status.sizeBytes != null ? status.sizeBytes + ' B' : '—' }}
                <span v-if="status.uploadedAt" class="sub"> · {{ status.uploadedAt }}</span>
              </el-descriptions-item>
            </el-descriptions>
            <el-descriptions
              v-if="showBoundCalibrationUi && status?.validationStatus === 'VALID' && intrinsicEntries.length"
              :column="1"
              border
              title="标定参数（库内快照）"
              style="margin-bottom: 16px"
            >
              <el-descriptions-item
                v-for="[key, val] in intrinsicEntries"
                :key="key"
                :label="String(key)"
              >
                {{ formatIntrinsicVal(val) }}
              </el-descriptions-item>
              <el-descriptions-item label="快照再校验">
                {{ status.intrinsicSnapshotValidationOk ? '通过' : '未通过' }}
                <span v-if="status.intrinsicSnapshotValidationMessage" class="sub">
                  — {{ status.intrinsicSnapshotValidationMessage }}
                </span>
              </el-descriptions-item>
            </el-descriptions>
            <div v-if="deviceId" class="distortion-preview-block">
              <div class="preview-hd">{{ previewTitle }}</div>
              <div class="preview-single-inner">
                <video
                  ref="previewVideoRef"
                  class="preview-video preview-video-no-controls"
                  muted
                  playsinline
                  @play="onSingleVideoPlay"
                  @pause="onSingleVideoPause"
                  @timeupdate="syncSinglePlaybackClockFromVideo"
                  @progress="syncSinglePlaybackClockFromVideo"
                  @loadedmetadata="syncSinglePlaybackClockFromVideo"
                  @seeked="syncSinglePlaybackClockFromVideo"
                />
                <div class="preview-single-timebar" role="group" aria-label="预览控制">
                  <el-button
                    type="primary"
                    circle
                    size="small"
                    class="preview-single-playbtn"
                    :aria-label="previewSingleIsPlaying ? '暂停' : '播放'"
                    @click="toggleSinglePreviewPlay"
                  >
                    <el-icon :size="18">
                      <VideoPause v-if="previewSingleIsPlaying" />
                      <VideoPlay v-else />
                    </el-icon>
                  </el-button>
                  <span class="preview-single-time" role="status" aria-live="polite">{{ previewSingleTimeText }}</span>
                </div>
              </div>
              <p v-if="deviceId" class="fusion-nav-line">
                <router-link class="fusion-link" :to="fusionPageTo">视频融合拼接</router-link>
                <span class="fusion-nav-hint">跳转后可将当前摄像机用于双路拼接与分发（与采集页同源 HLS 输出）。</span>
              </p>
            </div>
          </template>
        </el-card>
      </el-main>
    </el-container>
  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted, watch, computed, nextTick } from 'vue'
import { ElMessage } from 'element-plus'
import { VideoPlay, VideoPause } from '@element-plus/icons-vue'
import Hls from 'hls.js'
import {
  getDeviceList,
  startDevicePreview,
  stopDevicePreview
} from '@/api/videoDevice'
import { sameOriginZlmHlsIfLocalHost } from '@/utils/zlmPlayUrl'
import {
  uploadCalibration,
  unbindCalibration,
  getCalibrationStatus,
  getBoundCalibrationDeviceIds
} from '@/api/demoProcessing'
import { useAppStore } from '@/store'

const appStore = useAppStore()
const isAdmin = computed(() => appStore.userInfo?.role === 'admin')

const deviceId = ref(null)
const deviceList = ref([])
/** deviceId -> 是否已持久化绑定标定（用于侧栏标识） */
const deviceCalibrationBound = ref({})
const deviceFilter = ref('')
const file = ref(null)
/** 与 el-upload 同步；已绑定项无 raw，删除时触发解除绑定 */
const uploadFileList = ref([])
const status = ref(null)
const previewVideoRef = ref(null)
/** 与视频采集单画面预览一致：无原生控件；时间与 video / hls.playingDate 同步 */
const previewSingleTimeText = ref('00:00')
const previewSingleIsPlaying = ref(false)
let distortionHls = null
let lastPreviewDeviceId = null
/** 当前预览是否启用畸变 remap；用于检测解除绑定后需强制重启为原始流 */
let previewRemapActive = null
let singlePlaybackRafId = null

const pickPlaylistFromPreviewRes = (res, id) => {
  const d = res?.data
  if (!d) return `/media/hls/device-${id}/index.m3u8`
  if (d.hlsUrl && String(d.hlsUrl).startsWith('http')) {
    return sameOriginZlmHlsIfLocalHost(String(d.hlsUrl))
  }
  const key = d.streamKey || `device-${id}`
  return `/media/hls/${key}/index.m3u8`
}

const filteredDevices = computed(() => {
  const q = (deviceFilter.value || '').trim().toLowerCase()
  if (!q) return deviceList.value
  return deviceList.value.filter((d) => {
    const name = (d.deviceName || '').toLowerCase()
    return name.includes(q) || String(d.id).includes(q)
  })
})

const currentDeviceLabel = computed(() => {
  const d = deviceList.value.find((x) => x.id === deviceId.value)
  if (!d) return `ID ${deviceId.value}`
  return `${d.deviceName || '设备'} (ID ${d.id})`
})

const showBoundCalibrationUi = computed(
  () => deviceId.value != null && status.value && status.value.validationStatus !== 'NONE'
)

const previewUsesRemap = computed(
  () =>
    deviceId.value != null &&
    status.value?.validationStatus === 'VALID' &&
    status.value?.geometricCorrectionActive === true
)

const hasValidBoundCalibration = computed(
  () => status.value?.validationStatus === 'VALID' && status.value?.geometricCorrectionActive === true
)

const fusionPageTo = computed(() => ({
  path: '/processing/fusion',
  query: deviceId.value ? { distortionDeviceId: String(deviceId.value) } : {}
}))

const previewTitle = computed(() => {
  if (!deviceId.value) return '实时监控（与视频采集单页预览同源）'
  if (previewUsesRemap.value) {
    return '实时监控（已按该设备绑定的标定参数做几何校正；与视频采集单页预览同源 API）'
  }
  return '实时监控（与视频采集单页预览同源 API）'
})

const validationLabel = (v) => {
  if (v === 'VALID') return '通过'
  if (v === 'INVALID') return '未通过/待有效文件'
  return '未导入'
}

const intrinsicEntries = computed(() => {
  const m = status.value?.intrinsicParameters
  if (!m || typeof m !== 'object') return []
  return Object.entries(m)
})

const formatIntrinsicVal = (v) => {
  if (v === null || v === undefined) return '—'
  if (typeof v === 'object') return JSON.stringify(v)
  return String(v)
}

const resolvePlaylistUrl = (u) => {
  if (!u) return ''
  const s = String(u)
  if (s.startsWith('http')) return s
  const origin = window.location.origin.replace(/\/$/, '')
  return origin + (s.startsWith('/') ? s : '/' + s)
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
  const mi = d.getMinutes()
  const s = d.getSeconds()
  return `${String(h).padStart(2, '0')}:${String(mi).padStart(2, '0')}:${String(s).padStart(2, '0')}`
}

const updateSinglePlaybackDisplayTime = () => {
  const v = previewVideoRef.value
  if (!v) return
  let next = null
  const hls = distortionHls
  if (hls) {
    try {
      const pd = hls.playingDate
      if (pd instanceof Date && !Number.isNaN(pd.getTime())) {
        next = formatAbsoluteClockFromDate(pd)
      }
    } catch (_) {
      /* ignore */
    }
  }
  if (next == null) {
    next = formatPlaybackClock(v.currentTime)
  }
  if (next !== previewSingleTimeText.value) {
    previewSingleTimeText.value = next
  }
}

const cancelSinglePlaybackRafLoop = () => {
  if (singlePlaybackRafId != null) {
    cancelAnimationFrame(singlePlaybackRafId)
    singlePlaybackRafId = null
  }
}

const stepSinglePlaybackRafLoop = () => {
  singlePlaybackRafId = null
  const v = previewVideoRef.value
  if (!v || v.paused || v.ended || !deviceId.value) {
    return
  }
  updateSinglePlaybackDisplayTime()
  singlePlaybackRafId = requestAnimationFrame(stepSinglePlaybackRafLoop)
}

const startSinglePlaybackRafLoop = () => {
  cancelSinglePlaybackRafLoop()
  singlePlaybackRafId = requestAnimationFrame(stepSinglePlaybackRafLoop)
}

const resetSinglePreviewPlaybackUi = () => {
  cancelSinglePlaybackRafLoop()
  previewSingleTimeText.value = '00:00'
  previewSingleIsPlaying.value = false
}

const syncSinglePlaybackClockFromVideo = () => {
  updateSinglePlaybackDisplayTime()
}

const onSingleVideoPlay = () => {
  previewSingleIsPlaying.value = true
  syncSinglePlaybackClockFromVideo()
  startSinglePlaybackRafLoop()
}

const onSingleVideoPause = () => {
  cancelSinglePlaybackRafLoop()
  previewSingleIsPlaying.value = false
  syncSinglePlaybackClockFromVideo()
}

const toggleSinglePreviewPlay = () => {
  const v = previewVideoRef.value
  if (!v) return
  if (v.paused) {
    void v.play().catch(() => {})
  } else {
    v.pause()
  }
}

const destroyDistortionHls = () => {
  resetSinglePreviewPlaybackUi()
  if (distortionHls) {
    try {
      distortionHls.destroy()
    } catch (_) {
      /* ignore */
    }
    distortionHls = null
  }
  const v = previewVideoRef.value
  if (v) {
    v.removeAttribute('src')
    v.load?.()
  }
}

const attachDistortionHls = (videoEl, playlistSrc) => {
  if (!videoEl || !playlistSrc) return
  destroyDistortionHls()
  const onFatal = (msg) => {
    ElMessage.error(msg)
    destroyDistortionHls()
  }
  if (Hls.isSupported()) {
    const hls = new Hls({
      enableWorker: true,
      lowLatencyMode: false,
      liveSyncDurationCount: 3,
      liveMaxLatencyDurationCount: 16,
      maxBufferLength: 32,
      maxMaxBufferLength: 38,
      maxBufferHole: 1.2,
      fragLoadingTimeOut: 30000,
      manifestLoadingTimeOut: 20000,
      maxLoadingDelay: 4
    })
    distortionHls = hls
    hls.loadSource(playlistSrc)
    hls.attachMedia(videoEl)
    let recoverAttempts = 0
    const maxRecover = 10
    hls.on(Hls.Events.ERROR, (_, data) => {
      if (!data.fatal) return
      if (recoverAttempts < maxRecover) {
        if (data.type === 'networkError') {
          recoverAttempts++
          try {
            hls.startLoad()
            return
          } catch (e) {
            /* fall through */
          }
        }
        if (data.type === 'mediaError') {
          recoverAttempts++
          try {
            hls.recoverMediaError()
            return
          } catch (e) {
            /* fall through */
          }
        }
      }
      onFatal('播放失败：' + (data.type || '') + ' ' + (data.details || ''))
    })
  } else if (videoEl.canPlayType('application/vnd.apple.mpegurl')) {
    videoEl.src = playlistSrc
  } else {
    onFatal('当前浏览器不支持 HLS 解码，请使用 Chrome / Edge')
  }
}

const cleanupPreview = async () => {
  destroyDistortionHls()
  if (lastPreviewDeviceId != null) {
    try {
      await stopDevicePreview(lastPreviewDeviceId)
    } catch (_) {
      /* ignore */
    }
    lastPreviewDeviceId = null
  }
  previewRemapActive = null
}

const applyUnboundStatusLocally = () => {
  if (!deviceId.value) return
  status.value = {
    deviceId: deviceId.value,
    validationStatus: 'NONE',
    geometricCorrectionActive: false,
    intrinsicParameters: {},
    intrinsicSnapshotValidationOk: null,
    intrinsicSnapshotValidationMessage: '未绑定标定参数文件',
    fileName: null,
    sizeBytes: null,
    uploadedAt: null,
    validationMessage: null
  }
  uploadFileList.value = []
  const next = { ...deviceCalibrationBound.value }
  delete next[deviceId.value]
  deviceCalibrationBound.value = next
}

/** 选机后始终启动本路预览：无有效标定为原始 HLS，有有效标定则由后端在链路中插入 remap（与视频采集页同源 API） */
const syncCorrectedPreview = async () => {
  const id = deviceId.value
  const disableRemap = !hasValidBoundCalibration.value
  const remapActive = !disableRemap
  const remapModeChanged =
    previewRemapActive !== null && previewRemapActive !== remapActive
  const mustStopExisting =
    lastPreviewDeviceId != null &&
    (lastPreviewDeviceId !== id || (lastPreviewDeviceId === id && remapModeChanged))

  if (mustStopExisting) {
    try {
      await stopDevicePreview(lastPreviewDeviceId)
    } catch (_) {
      /* ignore */
    }
    lastPreviewDeviceId = null
  }
  destroyDistortionHls()
  if (!id) return
  try {
    const startRes = await startDevicePreview(id, { disableDistortionRemap: disableRemap })
    const rel = pickPlaylistFromPreviewRes(startRes, id)
    const base = resolvePlaylistUrl(rel)
    const sep = base.includes('?') ? '&' : '?'
    const playlist = `${base}${sep}_=${Date.now()}`
    lastPreviewDeviceId = id
    previewRemapActive = remapActive
    await nextTick()
    const el = previewVideoRef.value
    if (!el) return
    attachDistortionHls(el, playlist)
    await nextTick()
    syncSinglePlaybackClockFromVideo()
    el.play?.().catch(() => {})
    await nextTick()
    syncSinglePlaybackClockFromVideo()
  } catch (e) {
    previewRemapActive = null
    console.warn('预览启动失败（请检查 RTSP 与 FFmpeg）', e)
  }
}

const loadBoundDeviceMap = async () => {
  try {
    const res = await getBoundCalibrationDeviceIds()
    const ids = res.data || []
    const map = {}
    for (const id of ids) {
      map[id] = true
    }
    deviceCalibrationBound.value = map
  } catch {
    deviceCalibrationBound.value = {}
  }
}

const loadDevices = async () => {
  try {
    const res = await getDeviceList({})
    deviceList.value = res.data || []
    await loadBoundDeviceMap()
  } catch (e) {
    console.error(e)
  }
}

const loadStatus = async () => {
  if (!deviceId.value) {
    await cleanupPreview()
    status.value = null
    uploadFileList.value = []
    return
  }
  try {
    const res = await getCalibrationStatus(deviceId.value)
    status.value = res.data || {}
    if (status.value?.validationStatus && status.value.validationStatus !== 'NONE') {
      deviceCalibrationBound.value = {
        ...deviceCalibrationBound.value,
        [deviceId.value]: true
      }
    } else {
      const next = { ...deviceCalibrationBound.value }
      delete next[deviceId.value]
      deviceCalibrationBound.value = next
    }
    syncUploadFileListFromStatus()
    await syncCorrectedPreview()
  } catch {
    status.value = null
    uploadFileList.value = []
    await cleanupPreview()
  }
}

const syncUploadFileListFromStatus = () => {
  if (!deviceId.value || !status.value || status.value.validationStatus === 'NONE') {
    uploadFileList.value = []
    return
  }
  const name = status.value.fileName
  if (!name) {
    uploadFileList.value = []
    return
  }
  uploadFileList.value = [
    {
      name,
      status: 'success',
      uid: Number(`1${deviceId.value}`)
    }
  ]
}

const selectDevice = (id) => {
  deviceId.value = id
}

watch(deviceId, () => {
  file.value = null
  uploadFileList.value = []
  loadStatus()
})

const onFileChange = (uploadFile) => {
  file.value = uploadFile.raw
}

const onExceed = () => {
  ElMessage.warning('请先移除已选文件')
}

const onFileRemove = async (uploadFile) => {
  file.value = null
  if (uploadFile?.raw) {
    return
  }
  if (!isAdmin.value) {
    ElMessage.warning('仅管理员可解除标定绑定')
    syncUploadFileListFromStatus()
    return
  }
  if (!deviceId.value || status.value?.validationStatus === 'NONE') {
    return
  }
  try {
    await unbindCalibration(deviceId.value)
    ElMessage.success('已解除标定参数文件与当前设备的绑定；实时监控已恢复为未校正画面')
    applyUnboundStatusLocally()
    await loadBoundDeviceMap()
    await cleanupPreview()
    await syncCorrectedPreview()
    try {
      const res = await getCalibrationStatus(deviceId.value)
      if (res.data) {
        status.value = res.data
      }
      syncUploadFileListFromStatus()
    } catch {
      /* 本地已置为未绑定，预览已按原始流重启 */
    }
  } catch {
    syncUploadFileListFromStatus()
    await loadStatus()
  }
}

const doUpload = async () => {
  if (!isAdmin.value) {
    ElMessage.warning('仅管理员可上传标定文件')
    return
  }
  if (!deviceId.value || !file.value) return
  try {
    await uploadCalibration(deviceId.value, file.value)
    ElMessage.success('校验通过并已绑定到当前设备；已显示标定信息并按参数校正预览')
    file.value = null
    await loadBoundDeviceMap()
    await loadStatus()
  } catch {
    /* 拦截器已提示 */
  }
}

onMounted(() => {
  loadDevices()
})

onUnmounted(async () => {
  resetSinglePreviewPlaybackUi()
  await cleanupPreview()
})
</script>

<style scoped>
.distortion-demo {
  height: calc(100vh - 100px);
  min-height: 420px;
}
.rx-fr12-layout {
  height: 100%;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid rgba(0, 180, 224, 0.15);
  background: #020a18;
}
.cam-aside {
  background: #020a18;
  border-right: 1px solid rgba(0, 180, 224, 0.1);
  display: flex;
  flex-direction: column;
  padding: 0;
}
.aside-head {
  padding: 14px 16px 8px;
  border-bottom: 1px solid rgba(0, 180, 224, 0.1);
}
.aside-title {
  display: block;
  color: #c8d4e8;
  font-weight: 600;
  font-size: 14px;
}
.aside-sub {
  font-size: 11px;
  color: rgba(0, 180, 224, 0.5);
}
.aside-filter {
  padding: 10px 12px 0;
}
.aside-filter :deep(.el-input__wrapper) {
  background: rgba(0, 0, 0, 0.3);
}
.aside-scroll {
  flex: 1;
  padding: 8px 8px 12px;
}
.cam-item {
  padding: 10px 12px;
  margin-bottom: 6px;
  border-radius: 6px;
  cursor: pointer;
  border: 1px solid transparent;
  background: rgba(0, 180, 224, 0.04);
  transition: all 0.2s;
}
.cam-item:hover {
  background: rgba(0, 180, 224, 0.12);
  border-color: rgba(0, 180, 224, 0.2);
}
.cam-item.active {
  border-color: #00b4e0;
  background: rgba(0, 180, 224, 0.15);
}
.cam-name {
  color: #c8d4e8;
  font-size: 13px;
  line-height: 1.35;
}
.cam-id {
  color: rgba(200, 212, 232, 0.5);
  font-size: 12px;
  margin-top: 4px;
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.cam-bind-tag {
  vertical-align: middle;
}
.cam-main {
  padding: 0;
  background: #050b14;
  min-width: 0;
}
.cam-main :deep(.el-card) {
  height: 100%;
  border: none;
  background: transparent;
}
.cam-main :deep(.el-card__body) {
  max-height: calc(100vh - 140px);
  overflow-y: auto;
}
.current-bar {
  margin-bottom: 16px;
  padding: 10px 14px;
  background: rgba(0, 180, 224, 0.08);
  border-radius: 6px;
  color: rgba(200, 212, 232, 0.7);
  font-size: 13px;
}
.current-bar strong {
  color: #c8d4e8;
}
.form-row {
  max-width: 760px;
}
.sub {
  color: rgba(200, 212, 232, 0.5);
  font-size: 12px;
}
.distortion-preview-block {
  margin-bottom: 20px;
  padding: 12px;
  background: rgba(0, 0, 0, 0.2);
  border-radius: 8px;
  border: 1px solid rgba(0, 180, 224, 0.12);
}
.preview-hd {
  color: rgba(200, 212, 232, 0.7);
  font-size: 13px;
  margin-bottom: 8px;
}
.preview-single-inner {
  position: relative;
  max-width: 960px;
  border-radius: 8px;
  overflow: hidden;
  background: #030a12;
}
.preview-single-timebar {
  position: absolute;
  left: 0;
  bottom: 0;
  right: auto;
  padding: 10px 12px 12px 12px;
  background: linear-gradient(to top, rgba(0, 0, 0, 0.85), transparent);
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
  text-shadow: 0 1px 3px rgba(0, 0, 0, 0.9);
}
.preview-video-no-controls {
  cursor: default;
  display: block;
}
.preview-video {
  width: 100%;
  max-height: 480px;
  background: #030a12;
  border-radius: 8px;
}
.fusion-nav-line {
  margin-top: 10px;
  font-size: 13px;
  color: rgba(200, 212, 232, 0.5);
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}
.fusion-nav-hint {
  font-size: 12px;
  color: rgba(200, 212, 232, 0.35);
}
.fusion-link {
  color: #00e5ff;
  font-weight: 500;
}
</style>
