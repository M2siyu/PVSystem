<template>
  <div class="video-device">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>视频采集管理</span>
          <div class="header-actions">
            <span class="live-hint">列表每 10 秒自动刷新监控参数</span>
            <el-button @click="handleBatchImport">批量导入</el-button>
            <el-button type="primary" @click="handleAdd">
              <el-icon><Plus /></el-icon>添加设备
            </el-button>
          </div>
        </div>
      </template>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        class="video-device-tip"
        title="维护接入全景系统的摄像机（含 RTSP/GB28181/HTTP-FLV）。至少两路在线设备可被「融合方案配置」选入拼接；预览与心跳依赖 FFmpeg/ffprobe。"
      />

      <el-table :data="pagedDeviceList" stripe v-loading="loading">
        <el-table-column prop="deviceName" label="设备名称" min-width="140" />
        <el-table-column prop="deviceIp" label="IP地址" width="140" />
        <el-table-column prop="protocolType" label="协议类型" width="100" />
        <el-table-column label="在线状态" width="110">
          <template #default="{ row }">
            <span class="status-wrap">
              <span :class="['status-dot', row.status === '在线' ? 'is-online' : 'is-offline']" />
              <el-tag :type="getStatusType(row.status)" size="small">{{ row.status }}</el-tag>
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="resolution" label="分辨率" width="120" />
        <el-table-column prop="frameRate" label="帧率(fps)" width="90">
          <template #default="{ row }">
            {{ row.frameRate != null ? row.frameRate : '—' }}
          </template>
        </el-table-column>
        <el-table-column prop="signalStrength" label="信号强度" width="128">
          <template #default="{ row }">
            <el-progress
              :percentage="toSignalPct(row.signalStrength)"
              :format="formatSignalStrengthPct"
              :color="getSignalColor(row.signalStrength)"
            />
          </template>
        </el-table-column>
        <el-table-column label="心跳（最近成功）" width="170">
          <template #default="{ row }">
            {{ formatHeartbeat(row.lastHeartbeatAt) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="280">
          <template #default="{ row }">
            <el-button type="success" size="small" @click="openPreview(row)">预览</el-button>
            <el-button type="primary" size="small" @click="handleEdit(row)">编辑</el-button>
            <el-button type="danger" size="small" @click="handleDelete(row)">删除</el-button>
            <el-button size="small" @click="handleHeartbeat(row)">心跳</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="pagination.pageNum"
          v-model:page-size="pagination.pageSize"
          :total="pagination.total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @size-change="loadDeviceList"
          @current-change="loadDeviceList"
        />
      </div>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="640px" destroy-on-close>
      <el-form ref="deviceFormRef" :model="deviceForm" :rules="rules" label-width="100px">
        <el-form-item label="设备名称" prop="deviceName">
          <el-input v-model="deviceForm.deviceName" placeholder="请输入设备名称" />
        </el-form-item>
        <el-form-item label="IP地址" prop="deviceIp">
          <el-input v-model="deviceForm.deviceIp" placeholder="请输入IP地址" />
        </el-form-item>
        <el-form-item label="端口" prop="devicePort">
          <el-input-number v-model="deviceForm.devicePort" :min="1" :max="65535" />
        </el-form-item>
        <el-form-item label="协议类型" prop="protocolType">
          <el-select v-model="deviceForm.protocolType" placeholder="请选择协议类型">
            <el-option label="RTSP" value="RTSP" />
            <el-option label="GB28181" value="GB28181" />
            <el-option label="HTTP-FLV" value="HTTP-FLV" />
          </el-select>
        </el-form-item>
        <el-form-item
          v-if="needsStreamUrl(deviceForm.protocolType)"
          label="播放地址"
          prop="streamUrl"
        >
          <el-input
            v-model="deviceForm.streamUrl"
            type="textarea"
            :rows="2"
            placeholder="填写平台/网关返回的可拉流 URL（如 rtsp://… 或 http://…/*.flv），用于 ffprobe 与预览"
          />
        </el-form-item>
        <el-form-item label="设备类型" prop="deviceType">
          <el-select v-model="deviceForm.deviceType" placeholder="请选择设备类型">
            <el-option label="枪机" value="枪机" />
            <el-option label="球机" value="球机" />
            <el-option label="双视测温" value="双视测温" />
            <el-option label="表冷器摄像机" value="表冷器摄像机" />
          </el-select>
        </el-form-item>
        <el-form-item label="用户名">
          <el-input v-model="deviceForm.username" placeholder="请输入用户名" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="deviceForm.password" type="password" placeholder="请输入密码" show-password />
        </el-form-item>
        <el-form-item label="RTSP路径" prop="rtspPath">
          <el-input v-model="deviceForm.rtspPath" placeholder="如 /Streaming/Channels/101 或 /stream1" />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="handleSubmit">保存配置</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="previewVisible"
      :title="`实时预览 — ${previewTitle}`"
      width="960px"
      destroy-on-close
      @opened="onPreviewDialogOpened"
      @closed="onPreviewClosed"
    >
      <div class="preview-toolbar">
        <el-radio-group v-model="previewLayout" size="small">
          <el-radio-button label="single">单画面</el-radio-button>
          <el-radio-button label="quad">四画面</el-radio-button>
        </el-radio-group>
      </div>
      <div v-show="previewLayout === 'single'" class="preview-single">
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
      </div>
      <div v-show="previewLayout === 'quad'" class="preview-quad">
        <div
          v-for="(cell, idx) in quadPageSlots"
          :key="`quad-${idx}-${cell?.id ?? 'empty'}`"
          class="quad-cell"
        >
          <template v-if="!cell">
            <div class="quad-placeholder">
              <span class="quad-placeholder-title">无设备接入</span>
              <span class="quad-placeholder-sub">当前宫格暂无摄像机</span>
            </div>
          </template>
          <template v-else>
            <div class="quad-cell-body">
              <template v-if="cell.status === '离线'">
                <div class="quad-placeholder quad-placeholder--muted">
                  <span class="quad-placeholder-title">设备离线</span>
                  <span class="quad-placeholder-sub">暂无视频预览</span>
                </div>
              </template>
              <template v-else-if="quadSlotErrors[idx]">
                <div class="quad-placeholder quad-placeholder--muted">
                  <span class="quad-placeholder-title">连接失败</span>
                  <span class="quad-placeholder-sub">请检查网络与源流</span>
                </div>
              </template>
              <div v-else class="quad-cell-inner">
                <video
                  :ref="(el) => setQuadRef(el, idx)"
                  class="preview-video quad preview-video-no-controls"
                  muted
                  playsinline
                  @play="onQuadSlotVideoPlay(idx)"
                  @pause="onQuadSlotVideoPause(idx)"
                  @timeupdate="() => syncQuadSlotPlaybackClock(idx)"
                  @progress="() => syncQuadSlotPlaybackClock(idx)"
                  @loadedmetadata="() => syncQuadSlotPlaybackClock(idx)"
                  @seeked="() => syncQuadSlotPlaybackClock(idx)"
                />
                <div class="quad-slot-timebar" role="group" aria-label="预览控制">
                  <el-button
                    type="primary"
                    circle
                    size="small"
                    class="quad-slot-playbtn"
                    :aria-label="quadSlotIsPlaying[idx] ? '暂停' : '播放'"
                    @click="toggleQuadPreviewPlay(idx)"
                  >
                    <el-icon :size="18">
                      <VideoPause v-if="quadSlotIsPlaying[idx]" />
                      <VideoPlay v-else />
                    </el-icon>
                  </el-button>
                  <span class="quad-slot-time" role="status" aria-live="polite">{{ quadSlotTimeText[idx] }}</span>
                </div>
              </div>
            </div>
            <span class="quad-label">{{ cell.deviceName }} · {{ cell.deviceIp }}</span>
            <el-tag class="quad-status-tag" :type="getStatusType(cell.status)" size="small">{{ cell.status }}</el-tag>
          </template>
        </div>
      </div>
      <template #footer>
        <el-button @click="previewVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="batchVisible" title="批量导入设备" width="560px" destroy-on-close @closed="onBatchDialogClosed">
      <p class="verify-hint">
        下载 CSV
        模板，按列填写设备名称、IP地址、端口、协议类型、设备类型、用户名、密码、RTSP路径；Excel 请先「另存为 CSV（UTF-8）」。上传后系统将逐条写入 H2 数据库并执行 RTSP
        探测，流验证失败的条目将单独列出原因。
      </p>
      <div class="batch-actions">
        <el-button type="primary" plain @click="handleDownloadTemplate">下载 CSV 模板</el-button>
      </div>
      <el-upload
        ref="batchUploadRef"
        class="batch-upload"
        :auto-upload="false"
        :limit="1"
        accept=".csv"
        :on-exceed="() => ElMessage.warning('单次仅上传一个文件')"
        :on-change="onBatchFileChange"
      >
        <template #trigger>
          <el-button type="primary">选择 CSV 文件</el-button>
        </template>
      </el-upload>
      <div v-if="batchLastResult" class="batch-result">
        <el-alert
          :title="`共 ${batchLastResult.totalRows} 行数据，流验证成功 ${batchLastResult.successCount} 路，需关注 ${batchLastResult.failureCount} 条`"
          type="info"
          show-icon
          :closable="false"
        />
        <el-scrollbar v-if="batchLastResult.failures?.length" max-height="200px" class="batch-fail-scroll">
          <ul class="batch-fail-list">
            <li v-for="(f, idx) in batchLastResult.failures" :key="idx">
              第 {{ f.rowNumber }} 行<span v-if="f.deviceName">（{{ f.deviceName }}）</span>：{{ f.reason }}
            </li>
          </ul>
        </el-scrollbar>
      </div>
      <template #footer>
        <el-button @click="batchVisible = false">关闭</el-button>
        <el-button type="primary" :loading="batchUploading" :disabled="!batchSelectedFile" @click="runBatchImport">
          开始导入
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onUnmounted, nextTick, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { VideoPlay, VideoPause } from '@element-plus/icons-vue'
import Hls from 'hls.js'
import {
  getDeviceList,
  addDevice,
  updateDevice,
  deleteDevice,
  deviceHeartbeat,
  startDevicePreview,
  stopDevicePreview,
  batchImportCsv,
  downloadDeviceImportTemplate
} from '@/api/videoDevice'
import { sameOriginZlmHlsIfLocalHost } from '@/utils/zlmPlayUrl'

const loading = ref(false)
const dialogVisible = ref(false)
const dialogTitle = ref('')
/** 全量列表（预览四画面、分页均基于完整数据） */
const allDevices = ref([])
const deviceFormRef = ref(null)

const pagination = reactive({
  pageNum: 1,
  pageSize: 10,
  total: 0
})

const pagedDeviceList = computed(() => {
  const list = allDevices.value
  const start = (pagination.pageNum - 1) * pagination.pageSize
  return list.slice(start, start + pagination.pageSize)
})

const deviceForm = reactive({
  id: null,
  deviceName: '',
  deviceIp: '',
  devicePort: 554,
  protocolType: 'RTSP',
  deviceType: '枪机',
  username: '',
  password: '',
  rtspPath: '/',
  streamUrl: ''
})

const needsStreamUrl = (proto) => proto === 'GB28181' || proto === 'HTTP-FLV'

const isFfprobeProtocol = (proto) =>
  proto === 'RTSP' || proto === 'GB28181' || proto === 'HTTP-FLV'

const pickPlaylistFromPreviewRes = (res, deviceId) => {
  const d = res?.data
  if (!d) return `/media/hls/device-${deviceId}/index.m3u8`
  if (d.hlsUrl && String(d.hlsUrl).startsWith('http')) {
    return sameOriginZlmHlsIfLocalHost(String(d.hlsUrl))
  }
  const key = d.streamKey || `device-${deviceId}`
  return `/media/hls/${key}/index.m3u8`
}

/** IPv4 解析；非法 IP 返回 null，排序时落入末尾 */
const parseIpv4 = (ip) => {
  if (!ip || typeof ip !== 'string') return null
  const m = ip.trim().match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/)
  if (!m) return null
  const o = m.slice(1, 5).map((x) => Number(x))
  if (o.some((x) => !Number.isFinite(x) || x > 255)) return null
  return o
}

/** 同网段（/24）优先：先按前三段升序，再按末段升序；非 IPv4 按字符串排在最后 */
const compareDeviceIpSubnet = (a, b) => {
  const pa = parseIpv4(a.deviceIp)
  const pb = parseIpv4(b.deviceIp)
  if (pa && pb) {
    for (let i = 0; i < 3; i++) {
      if (pa[i] !== pb[i]) return pa[i] - pb[i]
    }
    return pa[3] - pb[3]
  }
  if (pa && !pb) return -1
  if (!pa && pb) return 1
  return String(a.deviceIp || '').localeCompare(String(b.deviceIp || ''), 'zh-CN')
}

const sortedPreviewDevices = computed(() => [...allDevices.value].sort(compareDeviceIpSubnet))

/** 四画面固定 2×2：按 IP 排序后取前 4 路，不足补空位（不分页） */
const quadPageSlots = computed(() => {
  const sorted = sortedPreviewDevices.value
  return Array.from({ length: 4 }, (_, i) => sorted[i] ?? null)
})

const previewVisible = ref(false)
const previewTitle = ref('')
/** 单画面：无原生进度条；时间与 video.currentTime 同步（timeupdate 等） */
const previewSingleTimeText = ref('00:00')
const previewSingleIsPlaying = ref(false)
const previewCenterDevice = ref(null)

const previewLayout = ref('single')
const previewVideoRef = ref(null)
const quadRefs = ref([])
/** 四画面某槽预览拉流失败（HLS 致命错误等） */
const quadSlotErrors = ref([false, false, false, false])
/** 与单画面一致：无原生控件；各槽时间与对应 video.currentTime 同步 */
const quadSlotTimeText = ref(['00:00', '00:00', '00:00', '00:00'])
const quadSlotIsPlaying = ref([false, false, false, false])

/** 单路预览 HLS；四画面为每槽独立实例，便于按宫格启停 */
let singlePreviewHlsInstance = null
const quadPreviewHlsInstances = [null, null, null, null]

const batchVisible = ref(false)
const batchUploading = ref(false)
const batchUploadRef = ref(null)
const batchSelectedFile = ref(null)
const batchLastResult = ref(null)

const rules = {
  deviceName: [{ required: true, message: '请输入设备名称', trigger: 'blur' }],
  deviceIp: [{ required: true, message: '请输入IP地址', trigger: 'blur' }],
  protocolType: [{ required: true, message: '请选择协议类型', trigger: 'change' }],
  deviceType: [{ required: true, message: '请选择设备类型', trigger: 'change' }]
}

let pollTimer = null

const formatHeartbeat = (ts) => {
  if (!ts) return '—'
  const d = typeof ts === 'string' ? new Date(ts) : ts
  if (Number.isNaN(new Date(d).getTime())) return '—'
  return new Date(d).toLocaleString('zh-CN', { hour12: false })
}

const getStatusType = (status) => {
  const types = { 在线: 'success', 离线: 'danger', 降级: 'warning' }
  return types[status] || 'info'
}

const getSignalColor = (strength) => {
  const n = Number(strength)
  const v = Number.isFinite(n) ? n : 0
  if (v >= 80) return '#67c23a'
  if (v >= 60) return '#e6a23c'
  return '#f56c6c'
}

/** 进度条用 0–100 数值；文案由 formatSignalStrengthPct 保留两位小数 */
const toSignalPct = (v) => {
  const n = Number(v)
  if (!Number.isFinite(n)) return 0
  return Math.min(100, Math.max(0, n))
}

const formatSignalStrengthPct = (pct) => `${Number(pct).toFixed(2)}%`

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

/** HLS EXT-X-PROGRAM-DATE-TIME 对应的本地时分秒（与 hls.js playingDate 一致） */
const formatAbsoluteClockFromDate = (d) => {
  if (!(d instanceof Date) || Number.isNaN(d.getTime())) return null
  const h = d.getHours()
  const m = d.getMinutes()
  const s = d.getSeconds()
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
}

/**
 * 单画面时间文案：优先用 HLS Program Date Time（与切片 mux 时刻一致，贴近摄像机/源流时间轴）；
 * 无 PDT 或非 hls.js 路径时回退为 media.currentTime 相对计时。
 */
const updateSinglePlaybackDisplayTime = () => {
  const v = previewVideoRef.value
  if (!v) return
  let next = null
  const hls = singlePreviewHlsInstance
  if (hls) {
    try {
      const pd = hls.playingDate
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
  if (next !== previewSingleTimeText.value) {
    previewSingleTimeText.value = next
  }
}

/**
 * 四画面单槽：与 {@link updateSinglePlaybackDisplayTime} 相同规则（HLS playingDate 优先，否则 currentTime）
 */
const updateQuadSlotPlaybackDisplayTime = (idx) => {
  const v = quadRefs.value[idx]
  if (!v) return
  let next = null
  const hls = quadPreviewHlsInstances[idx]
  if (hls) {
    try {
      const pd = hls.playingDate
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
  const arr = [...quadSlotTimeText.value]
  if (next === arr[idx]) return
  arr[idx] = next
  quadSlotTimeText.value = arr
}

/** 播放中每帧对齐 video.currentTime，翻秒与画面解码时间一致（timeupdate 在部分浏览器上偏稀疏） */
let singlePlaybackRafId = null

const cancelSinglePlaybackRafLoop = () => {
  if (singlePlaybackRafId != null) {
    cancelAnimationFrame(singlePlaybackRafId)
    singlePlaybackRafId = null
  }
}

const stepSinglePlaybackRafLoop = () => {
  singlePlaybackRafId = null
  const v = previewVideoRef.value
  if (
    !v ||
    v.paused ||
    v.ended ||
    !previewVisible.value ||
    previewLayout.value !== 'single' ||
    !previewCenterDevice.value
  ) {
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

const setQuadSlotPlaying = (idx, playing) => {
  const next = [...quadSlotIsPlaying.value]
  next[idx] = !!playing
  quadSlotIsPlaying.value = next
}

/** 四画面：quad 视图下对有视频的槽每帧刷新（与单画面 rAF 同源逻辑），暂停时仍对齐当前帧时间 */
let quadPlaybackRafId = null

const cancelQuadPlaybackRafLoop = () => {
  if (quadPlaybackRafId != null) {
    cancelAnimationFrame(quadPlaybackRafId)
    quadPlaybackRafId = null
  }
}

const stepQuadPlaybackRafLoop = () => {
  quadPlaybackRafId = null
  if (!previewVisible.value || previewLayout.value !== 'quad' || !previewCenterDevice.value) {
    return
  }
  const slots = quadPageSlots.value
  let anyLiveVideoSlot = false
  for (let i = 0; i < 4; i++) {
    const cell = slots[i]
    if (!cell || cell.status === '离线' || quadSlotErrors.value[i]) continue
    const el = quadRefs.value[i]
    if (!el) continue
    anyLiveVideoSlot = true
    updateQuadSlotPlaybackDisplayTime(i)
  }
  if (anyLiveVideoSlot) {
    quadPlaybackRafId = requestAnimationFrame(stepQuadPlaybackRafLoop)
  }
}

const startQuadPlaybackRafLoop = () => {
  cancelQuadPlaybackRafLoop()
  quadPlaybackRafId = requestAnimationFrame(stepQuadPlaybackRafLoop)
}

const resetQuadPreviewPlaybackUi = () => {
  cancelQuadPlaybackRafLoop()
  quadSlotTimeText.value = ['00:00', '00:00', '00:00', '00:00']
  quadSlotIsPlaying.value = [false, false, false, false]
}

const syncQuadSlotPlaybackClock = (idx) => {
  updateQuadSlotPlaybackDisplayTime(idx)
}

const onQuadSlotVideoPlay = (idx) => {
  setQuadSlotPlaying(idx, true)
  updateQuadSlotPlaybackDisplayTime(idx)
  startQuadPlaybackRafLoop()
}

const onQuadSlotVideoPause = (idx) => {
  setQuadSlotPlaying(idx, false)
  updateQuadSlotPlaybackDisplayTime(idx)
}

const toggleQuadPreviewPlay = (idx) => {
  const v = quadRefs.value[idx]
  if (!v) return
  if (v.paused) {
    void v.play().catch(() => {})
  } else {
    v.pause()
  }
}

const destroyQuadSlotHls = (slotIdx) => {
  const h = quadPreviewHlsInstances[slotIdx]
  if (h) {
    try {
      h.destroy()
    } catch (e) {
      /* ignore */
    }
    quadPreviewHlsInstances[slotIdx] = null
  }
}

const destroySinglePreviewHls = () => {
  if (singlePreviewHlsInstance) {
    try {
      singlePreviewHlsInstance.destroy()
    } catch (e) {
      /* ignore */
    }
    singlePreviewHlsInstance = null
  }
}

const destroyPreviewHlsAll = () => {
  destroySinglePreviewHls()
  for (let i = 0; i < 4; i++) destroyQuadSlotHls(i)
}

/**
 * @param {HTMLVideoElement | null} videoEl
 * @param {string} playlistSrc
 * @param {number | null} quadSlotIndex 0–3 为四画面槽位；null 为单画面
 */
const attachHlsToMedia = (videoEl, playlistSrc, quadSlotIndex) => {
  if (!videoEl) return
  if (quadSlotIndex == null) {
    destroySinglePreviewHls()
  } else {
    destroyQuadSlotHls(quadSlotIndex)
  }

  const onFatal = (msg) => {
    ElMessage.error(msg)
    if (quadSlotIndex != null) {
      destroyQuadSlotHls(quadSlotIndex)
      if (videoEl) {
        videoEl.removeAttribute('src')
        videoEl.load?.()
      }
      const next = [...quadSlotErrors.value]
      next[quadSlotIndex] = true
      quadSlotErrors.value = next
    }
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
    if (quadSlotIndex == null) {
      singlePreviewHlsInstance = hls
    } else {
      quadPreviewHlsInstances[quadSlotIndex] = hls
    }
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

const setQuadRef = (el, idx) => {
  const nextEl = el ?? null
  const prev = quadRefs.value[idx] ?? null
  if (prev === nextEl) return
  const next = Array.from({ length: 4 }, (_, i) => quadRefs.value[i] ?? null)
  next[idx] = nextEl
  quadRefs.value = next
}

const previewRunningIds = ref([])

/** 弹窗 body 挂载晚于 v-model，首帧 previewVideoRef 可能为空；避免 attachHls 被静默跳过导致黑屏 */
const waitForSinglePreviewVideoEl = (maxMs = 4000) =>
  new Promise((resolve) => {
    const t0 = Date.now()
    const tick = () => {
      const v = previewVideoRef.value
      if (v) {
        resolve(v)
        return
      }
      if (Date.now() - t0 >= maxMs) {
        resolve(null)
        return
      }
      requestAnimationFrame(tick)
    }
    tick()
  })

const stopAllRunningPreviews = async () => {
  resetSinglePreviewPlaybackUi()
  resetQuadPreviewPlaybackUi()
  destroyPreviewHlsAll()
  const ids = [...previewRunningIds.value]
  previewRunningIds.value = []
  for (const id of ids) {
    try {
      await stopDevicePreview(id)
    } catch (e) {
      /* ignore */
    }
  }
}

const applyPreviewStreams = async () => {
  await stopAllRunningPreviews()
  const row = previewCenterDevice.value
  if (!row) return

  if (previewLayout.value === 'single') {
    resetSinglePreviewPlaybackUi()
    const res = await startDevicePreview(row.id)
    previewRunningIds.value = [row.id]
    await nextTick()
    const videoEl = await waitForSinglePreviewVideoEl()
    if (!videoEl) {
      ElMessage.error('预览画面未就绪，请关闭弹窗后重试')
      try {
        await stopDevicePreview(row.id)
      } catch (e) {
        /* ignore */
      }
      previewRunningIds.value = []
      return
    }
    attachHlsToMedia(videoEl, pickPlaylistFromPreviewRes(res, row.id), null)
    await nextTick()
    syncSinglePlaybackClockFromVideo()
    videoEl.play?.().catch(() => {})
    await nextTick()
    syncSinglePlaybackClockFromVideo()
    return
  }

  quadSlotErrors.value = [false, false, false, false]
  resetQuadPreviewPlaybackUi()
  const slots = quadPageSlots.value.slice()

  const toPreview = slots
    .map((d, i) => ({ d, i }))
    .filter((x) => x.d && x.d.status !== '离线')
  const uniqueIds = [...new Set(toPreview.map((x) => x.d.id))]

  const previewResById = new Map()
  const failedIds = new Set()
  await Promise.all(
    uniqueIds.map(async (id) => {
      try {
        const r = await startDevicePreview(id)
        previewResById.set(id, r)
      } catch (e) {
        failedIds.add(id)
      }
    })
  )

  for (const { d, i } of toPreview) {
    if (failedIds.has(d.id)) {
      const next = [...quadSlotErrors.value]
      next[i] = true
      quadSlotErrors.value = next
    }
  }

  previewRunningIds.value = [...uniqueIds]

  await nextTick()
  for (let i = 0; i < 4; i++) {
    const d = slots[i]
    const el = quadRefs.value[i]
    if (!d || d.status === '离线' || quadSlotErrors.value[i]) continue
    const r = previewResById.get(d.id)
    if (el && r) {
      attachHlsToMedia(el, pickPlaylistFromPreviewRes(r, d.id), i)
    }
  }
  await nextTick()
  for (let i = 0; i < 4; i++) {
    syncQuadSlotPlaybackClock(i)
  }
  for (let i = 0; i < 4; i++) {
    const d = slots[i]
    if (!d || d.status === '离线' || quadSlotErrors.value[i]) continue
    quadRefs.value[i]?.play?.().catch(() => {})
  }
  await nextTick()
  for (let i = 0; i < 4; i++) {
    syncQuadSlotPlaybackClock(i)
  }
  startQuadPlaybackRafLoop()
}

watch(previewLayout, async () => {
  if (!previewVisible.value || !previewCenterDevice.value) return
  try {
    await applyPreviewStreams()
  } catch (e) {
    ElMessage.error('启动预览失败（请确认 FFmpeg 可用且源流可达；HTTP-FLV/国标请检查播放地址）')
  }
})

watch(
  () =>
    previewVisible.value && previewLayout.value === 'quad' && previewCenterDevice.value
      ? quadPageSlots.value.map((s) => (s ? `${s.id}:${s.status || ''}` : 'n')).join('|')
      : null,
  async (key, prev) => {
    if (key == null) return
    if (prev != null && prev !== key) {
      try {
        await applyPreviewStreams()
      } catch (e) {
        ElMessage.error('启动预览失败（请确认 FFmpeg 可用且源流可达；HTTP-FLV/国标请检查播放地址）')
      }
    }
  }
)

const handleAdd = () => {
  dialogTitle.value = '添加设备'
  Object.assign(deviceForm, {
    id: null,
    deviceName: '',
    deviceIp: '',
    devicePort: 554,
    protocolType: 'RTSP',
    deviceType: '枪机',
    username: '',
    password: '',
    rtspPath: '/Streaming/Channels/101',
    streamUrl: ''
  })
  dialogVisible.value = true
}

const handleEdit = (row) => {
  dialogTitle.value = '编辑设备'
  Object.assign(deviceForm, row, { streamUrl: row.streamUrl || '' })
  dialogVisible.value = true
}

const handleBatchImport = () => {
  batchLastResult.value = null
  batchSelectedFile.value = null
  batchVisible.value = true
}

const onBatchDialogClosed = () => {
  batchSelectedFile.value = null
  batchLastResult.value = null
  batchUploadRef.value?.clearFiles?.()
}

const handleDownloadTemplate = async () => {
  try {
    await downloadDeviceImportTemplate()
    ElMessage.success('模板已开始下载')
  } catch (e) {
    ElMessage.error('模板下载失败')
  }
}

const onBatchFileChange = (uploadFile) => {
  batchSelectedFile.value = uploadFile?.raw || null
}

const runBatchImport = async () => {
  if (!batchSelectedFile.value) {
    ElMessage.warning('请先选择 CSV 文件')
    return
  }
  batchUploading.value = true
  batchLastResult.value = null
  try {
    const res = await batchImportCsv(batchSelectedFile.value)
    batchLastResult.value = res.data
    ElMessage.success('批量导入已执行完毕')
    loadDeviceList()
  } catch (e) {
    ElMessage.error(e?.message || '批量导入失败')
  } finally {
    batchUploading.value = false
  }
}

const handleDelete = async (row) => {
  try {
    await ElMessageBox.confirm(
      '确认删除该设备？删除后将停止接收该设备视频流，配置信息将永久移除。',
      '删除确认',
      {
        confirmButtonText: '确定删除',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    await deleteDevice(row.id)
    ElMessage.success('删除成功')
    loadDeviceList()
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error('删除失败')
    }
  }
}

const handleHeartbeat = async (row) => {
  try {
    await deviceHeartbeat(row.id)
    ElMessage.success('心跳检测完成')
    loadDeviceList()
  } catch (error) {
    ElMessage.error('心跳检测失败')
  }
}

const openPreview = (row) => {
  previewTitle.value = row.deviceName
  previewCenterDevice.value = row
  previewLayout.value = 'single'
  previewVisible.value = true
  quadRefs.value = []
}

/** 弹窗打开动画结束、内容挂载完成后再拉流，避免首进单画面 ref 为空导致黑屏 */
const onPreviewDialogOpened = async () => {
  if (!previewVisible.value || !previewCenterDevice.value) return
  try {
    await applyPreviewStreams()
  } catch (e) {
    ElMessage.error('启动预览失败（请确认 FFmpeg 可用且源流可达；HTTP-FLV/国标请检查播放地址）')
  }
}

const onPreviewClosed = async () => {
  destroyPreviewHlsAll()
  await stopAllRunningPreviews()
  previewCenterDevice.value = null
  quadSlotErrors.value = [false, false, false, false]
  quadRefs.value = []
}

const handleSubmit = async () => {
  if (!deviceFormRef.value) return
  await deviceFormRef.value.validate(async (valid) => {
    if (!valid) return
    try {
      if (deviceForm.id) {
        const res = await updateDevice(deviceForm)
        const sr = res.data
        const probeFail =
          isFfprobeProtocol(deviceForm.protocolType) && sr?.probeResult && !sr.probeResult.success
        if (probeFail) {
          await ElMessageBox.alert(
            sr.probeResult.message || '视频流验证失败',
            '视频流验证未通过',
            { type: 'error', confirmButtonText: '知道了' }
          )
          ElMessage.warning('配置已保存，设备状态已更新为离线，请根据提示检查参数或网络')
        } else {
          ElMessage.success(
            isFfprobeProtocol(deviceForm.protocolType) && sr?.probeResult?.success
              ? '更新成功，视频流验证通过'
              : '更新成功'
          )
        }
      } else {
        const res = await addDevice(deviceForm)
        const sr = res.data
        const probeFail =
          isFfprobeProtocol(deviceForm.protocolType) && sr?.probeResult && !sr.probeResult.success
        if (probeFail) {
          await ElMessageBox.alert(
            sr.probeResult.message || '视频流验证失败',
            '设备已保存，但视频流验证未通过',
            { type: 'error', confirmButtonText: '知道了' }
          )
          ElMessage.warning('配置已写入数据库，设备标注为离线，请修正参数后重新探测或编辑保存')
        } else {
          ElMessage.success(
            isFfprobeProtocol(deviceForm.protocolType) && sr?.probeResult?.success
              ? '添加成功，视频流验证通过，设备已标注为在线'
              : '添加成功'
          )
        }
      }
      dialogVisible.value = false
      loadDeviceList()
    } catch (error) {
      ElMessage.error('操作失败')
    }
  })
}

const loadDeviceList = async () => {
  loading.value = true
  try {
    const res = await getDeviceList({})
    allDevices.value = res.data || []
    pagination.total = allDevices.value.length
    const maxPage = Math.max(1, Math.ceil(pagination.total / pagination.pageSize) || 1)
    if (pagination.pageNum > maxPage) {
      pagination.pageNum = maxPage
    }
  } catch (error) {
    console.error(error)
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  loadDeviceList()
  pollTimer = window.setInterval(loadDeviceList, 10000)
})

onUnmounted(() => {
  resetSinglePreviewPlaybackUi()
  resetQuadPreviewPlaybackUi()
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
})
</script>

<style scoped>
.video-device-tip {
  margin-bottom: 16px;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.live-hint {
  font-size: 12px;
  color: rgba(200, 212, 232, 0.5);
}

.pagination {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
}

.status-wrap {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.status-dot.is-online {
  background: #00d4a0;
  box-shadow: 0 0 8px rgba(0, 212, 160, 0.7);
}

.status-dot.is-offline {
  background: #ff4d6a;
  box-shadow: 0 0 8px rgba(255, 77, 106, 0.6);
}

.verify-hint {
  font-size: 13px;
  color: rgba(200, 212, 232, 0.5);
  margin: 0 0 12px;
  line-height: 1.5;
}

.preview-toolbar {
  margin-bottom: 12px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}

.preview-single-inner {
  position: relative;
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

.preview-quad {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}

.quad-cell {
  position: relative;
  background: #030a12;
  border-radius: 8px;
  overflow: hidden;
  min-height: 220px;
  border: 1px solid rgba(0, 180, 224, 0.1);
}

.quad-cell-body {
  position: relative;
  min-height: 220px;
  width: 100%;
}

.quad-cell-inner {
  position: relative;
  width: 100%;
  border-radius: 8px;
  overflow: hidden;
  background: #030a12;
}

.quad-slot-timebar {
  position: absolute;
  left: 0;
  bottom: 0;
  padding: 10px 12px 12px 12px;
  background: linear-gradient(to top, rgba(0, 0, 0, 0.85), transparent);
  display: flex;
  flex-direction: row;
  align-items: center;
  justify-content: flex-start;
  gap: 10px;
  pointer-events: auto;
}

.quad-slot-playbtn {
  flex-shrink: 0;
}

.quad-slot-time {
  font-variant-numeric: tabular-nums;
  font-size: 15px;
  color: #fff;
  letter-spacing: 0.04em;
  text-shadow: 0 1px 3px rgba(0, 0, 0, 0.9);
}

.quad-placeholder {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  padding: 16px;
  background: #040d16;
  color: rgba(200, 212, 232, 0.5);
  z-index: 1;
}

.quad-placeholder--muted {
  background: #030a12;
  color: rgba(200, 212, 232, 0.35);
}

.quad-placeholder-title {
  font-size: 14px;
  font-weight: 500;
  color: rgba(200, 212, 232, 0.7);
  margin-bottom: 6px;
}

.quad-placeholder-sub {
  font-size: 12px;
  line-height: 1.5;
  color: rgba(200, 212, 232, 0.4);
}

.preview-video.quad {
  display: block;
  max-height: 220px;
  border-radius: 8px;
}

.quad-label {
  position: absolute;
  left: 8px;
  bottom: 44px;
  font-size: 12px;
  color: #fff;
  text-shadow: 0 1px 3px #000;
  pointer-events: none;
  z-index: 2;
  max-width: calc(100% - 100px);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.quad-status-tag {
  position: absolute;
  top: 8px;
  right: 8px;
  z-index: 3;
  pointer-events: none;
}

.batch-actions {
  margin-bottom: 12px;
}

.batch-upload {
  margin-bottom: 12px;
}

.batch-result {
  margin-top: 12px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.batch-fail-scroll {
  border: 1px solid rgba(0, 180, 224, 0.15);
  border-radius: 6px;
  padding: 8px 12px;
  background: rgba(2, 12, 24, 0.5);
}

.batch-fail-list {
  margin: 0;
  padding-left: 18px;
  font-size: 13px;
  color: rgba(200, 212, 232, 0.7);
  line-height: 1.6;
}
</style>
