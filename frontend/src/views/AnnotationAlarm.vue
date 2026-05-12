<template>
  <div class="annotation-alarm">
    <el-tabs v-model="activeTab">
      <el-tab-pane label="全景画面标注管理" name="panorama">
        <el-alert
          type="info"
          show-icon
          :closable="false"
          title="与视频流分发（RX-FR3.2）衔接：下方加载融合输出 HLS；管理员可在画面上点击创建标注（归一化坐标持久化至 H2）。"
          class="tab-alert"
        />
        <el-row :gutter="16" class="toolbar-row">
          <el-col :span="16">
            <el-space wrap>
              <el-tag type="success">WebSocket 告警：{{ wsStatus }}</el-tag>
              <span class="hint">
                外部推送示例：<code>ws://{{ host }}/ws/external-alarm</code>；页面端已带登录 token。
                「融合摄像机故障降级」仅管理员会话会收到实时推送。
              </span>
            </el-space>
          </el-col>
          <el-col :span="8" style="text-align: right">
            <el-button size="small" @click="reloadPanorama">
              <el-icon><Refresh /></el-icon>刷新画面与数据
            </el-button>
          </el-col>
        </el-row>

        <div class="video-board" ref="videoBoardRef">
          <video ref="videoRef" class="panorama-video" playsinline muted controls />
          <div class="video-overlay">
            <div
              v-if="isAdmin && pickAnnotationMode"
              class="pick-layer"
              @click="onOverlayClick"
            />
            <template v-for="a in visibleAnnotations" :key="'an-' + a.id">
              <el-tooltip :content="a.annotationName" placement="top">
                <div
                  class="marker annotation-marker"
                  :style="markerNormStyle(a.normX, a.normY)"
                  @click.stop="openAnnotationDetail(a)"
                >
                  <el-icon><Location /></el-icon>
                </div>
              </el-tooltip>
            </template>
            <template v-for="alarm in activeOverlayAlarms" :key="'al-' + alarm.id">
              <el-popover placement="top" :width="320" trigger="click">
                <template #reference>
                  <div
                    class="marker alarm-marker"
                    :class="alarmMarkerClass(alarm)"
                    :style="alarmMarkerStyle(alarm)"
                    @click.stop
                  >
                    <el-icon><Warning /></el-icon>
                  </div>
                </template>
                <div class="alarm-bubble">
                  <p><strong>{{ alarm.alarmType }}</strong> · {{ alarm.alarmLevel }}</p>
                  <p class="muted">{{ alarm.alarmSource }} · {{ alarm.spaceLabel || '空间未标注' }}</p>
                  <p>{{ alarm.alarmContent }}</p>
                  <p class="muted">{{ alarm.alarmTime }}</p>
                  <el-button type="primary" size="small" @click="disposeAlarm(alarm)">处置</el-button>
                </div>
              </el-popover>
            </template>
          </div>
        </div>

        <el-card v-if="isAdmin" class="admin-card">
          <template #header>
            <span>标注批量管理（管理员）</span>
            <el-switch
              v-model="pickAnnotationMode"
              active-text="点击画面新增标注"
              style="margin-left: 16px"
            />
          </template>
          <el-space wrap>
            <el-upload :show-file-list="false" accept=".csv,text/csv" :before-upload="beforeCsvImport">
              <el-button type="primary"><el-icon><Upload /></el-icon>CSV 导入</el-button>
            </el-upload>
            <el-upload :show-file-list="false" accept=".xlsx" :before-upload="beforeXlsxImport">
              <el-button type="primary" plain><el-icon><Upload /></el-icon>Excel 导入</el-button>
            </el-upload>
            <el-button @click="doExportCsv"><el-icon><Download /></el-icon>导出 CSV</el-button>
            <el-button @click="doExportXlsx"><el-icon><Download /></el-icon>导出 Excel</el-button>
            <el-button type="danger" :disabled="!selectedAnnotationIds.length" @click="batchDelete">
              <el-icon><Delete /></el-icon>批量删除选中
            </el-button>
            <el-button type="primary" @click="openAnnotationDialog()">
              <el-icon><Plus /></el-icon>表单新增
            </el-button>
          </el-space>
        </el-card>

        <el-card>
          <template #header>
            <span>标注列表</span>
          </template>
          <el-table
            :data="annotationList"
            stripe
            @selection-change="onAnSelection"
          >
            <el-table-column v-if="isAdmin" type="selection" width="48" />
            <el-table-column prop="annotationName" label="名称" width="140" />
            <el-table-column prop="annotationType" label="类型" width="100" />
            <el-table-column label="归一化坐标" width="140">
              <template #default="{ row }">
                {{ normText(row) }}
              </template>
            </el-table-column>
            <el-table-column prop="associatedDeviceId" label="关联设备" width="120" />
            <el-table-column prop="deviceModel" label="型号/位置" show-overflow-tooltip />
            <el-table-column prop="dataSource" label="动态数据源" width="140" show-overflow-tooltip />
            <el-table-column prop="isVisible" label="显示" width="90">
              <template #default="{ row }">
                <el-switch
                  v-model="row.isVisible"
                  :active-value="1"
                  :inactive-value="0"
                  :disabled="!isAdmin"
                  @change="persistVisibility(row)"
                />
              </template>
            </el-table-column>
            <el-table-column v-if="isAdmin" label="操作" width="160">
              <template #default="{ row }">
                <el-button type="primary" link @click="openAnnotationDialog(row)">编辑</el-button>
                <el-button type="danger" link @click="removeAnnotation(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="告警事件" name="alarms">
        <el-alert
          v-if="isAdmin"
          type="info"
          show-icon
          :closable="false"
          class="tab-alert"
          title="融合相关告警：「融合摄像机故障降级」（启动时剔除故障源）、「融合拼接运行故障」（HLS 已输出后 FFmpeg 运行中异常退出）。管理员在本页「活跃告警」「历史查询」查看；「全景画面」页签可叠加角标。"
        />
        <el-card>
          <template #header><span>活跃告警（未处置）</span></template>
          <el-table :data="alarmList" stripe>
            <el-table-column prop="alarmType" label="类型" width="140" />
            <el-table-column prop="alarmLevel" label="级别" width="100">
              <template #default="{ row }">
                <el-tag :type="alarmLevelTag(row.alarmLevel)">{{ row.alarmLevel }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="alarmSource" label="来源" width="140" />
            <el-table-column prop="spaceLabel" label="空间" width="120" />
            <el-table-column prop="alarmContent" label="内容" show-overflow-tooltip />
            <el-table-column prop="alarmTime" label="时间" width="170" />
            <el-table-column label="操作" width="100">
              <template #default="{ row }">
                <el-button type="success" link @click="disposeAlarm(row)">处置</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
        <el-card style="margin-top: 16px">
          <template #header><span>历史查询</span></template>
          <el-form inline class="log-filter">
            <el-form-item label="状态">
              <el-input v-model="alarmQuery.status" clearable placeholder="如 已处置" style="width: 120px" />
            </el-form-item>
            <el-form-item label="来源">
              <el-input v-model="alarmQuery.alarmSource" clearable style="width: 140px" />
            </el-form-item>
            <el-form-item label="关键词">
              <el-input v-model="alarmQuery.keyword" clearable style="width: 160px" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" @click="loadAlarmHistory">查询</el-button>
            </el-form-item>
          </el-form>
          <el-table :data="alarmHistory.content" stripe>
            <el-table-column prop="alarmType" label="类型" width="120" />
            <el-table-column prop="alarmLevel" label="级别" width="90" />
            <el-table-column prop="status" label="状态" width="90" />
            <el-table-column prop="alarmSource" label="来源" width="120" />
            <el-table-column prop="alarmContent" label="内容" show-overflow-tooltip />
            <el-table-column prop="alarmTime" label="发生时间" width="170" />
            <el-table-column prop="confirmUser" label="处置人" width="100" />
          </el-table>
          <el-pagination
            class="pager"
            background
            layout="prev, pager, next, total"
            :total="alarmHistory.totalElements"
            :page-size="alarmHistory.size"
            :current-page="alarmHistory.number + 1"
            @current-change="onAlarmPage"
          />
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="操作日志" name="logs">
        <el-card>
          <template #header>
            <span>标注配置 / 告警接收 / 告警处置 / 日志审计</span>
          </template>
          <el-form inline class="log-filter">
            <el-form-item label="类别">
              <el-select v-model="logQuery.logCategory" clearable placeholder="全部" style="width: 140px">
                <el-option label="ANNOTATION" value="ANNOTATION" />
                <el-option label="ALARM" value="ALARM" />
                <el-option label="LOG_AUDIT" value="LOG_AUDIT" />
              </el-select>
            </el-form-item>
            <el-form-item label="动作">
              <el-input v-model="logQuery.actionType" clearable style="width: 120px" />
            </el-form-item>
            <el-form-item label="操作者">
              <el-input v-model="logQuery.operatorName" clearable style="width: 120px" />
            </el-form-item>
            <el-form-item label="关键词">
              <el-input v-model="logQuery.keyword" clearable style="width: 140px" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" @click="loadLogs">查询</el-button>
              <el-button v-if="isAdmin" @click="openLogDialog()">新增日志</el-button>
              <el-button v-if="isAdmin" @click="downloadLogs">导出 TSV</el-button>
              <el-upload v-if="isAdmin" :show-file-list="false" accept=".tsv,text/tab-separated-values,text/plain" :before-upload="beforeLogImport">
                <el-button>导入 TSV</el-button>
              </el-upload>
            </el-form-item>
          </el-form>
          <el-table :data="logPage.content" stripe>
            <el-table-column prop="createdAt" label="时间" width="170" />
            <el-table-column prop="logCategory" label="类别" width="110" />
            <el-table-column prop="actionType" label="动作" width="120" />
            <el-table-column prop="operatorName" label="操作者" width="110" />
            <el-table-column prop="resourceRef" label="资源" width="140" show-overflow-tooltip />
            <el-table-column prop="summary" label="摘要" show-overflow-tooltip />
            <el-table-column v-if="isAdmin" label="操作" width="140">
              <template #default="{ row }">
                <el-button type="primary" link @click="openLogDialog(row)">编辑</el-button>
                <el-button type="danger" link @click="removeLog(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination
            class="pager"
            background
            layout="prev, pager, next, total"
            :total="logPage.totalElements"
            :page-size="logPage.size"
            :current-page="logPage.number + 1"
            @current-change="onLogPage"
          />
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="annotationDialogVisible" :title="annotationDialogTitle" width="560px">
      <el-form ref="annotationFormRef" :model="annotationForm" :rules="annotationRules" label-width="120px">
        <el-form-item label="标注名称" prop="annotationName">
          <el-input v-model="annotationForm.annotationName" />
        </el-form-item>
        <el-form-item label="类型" prop="annotationType">
          <el-select v-model="annotationForm.annotationType" style="width: 100%">
            <el-option label="设备" value="设备" />
            <el-option label="传感器" value="传感器" />
            <el-option label="消防设施" value="消防设施" />
            <el-option label="其他" value="其他" />
          </el-select>
        </el-form-item>
        <el-form-item label="归一化 X/Y">
          <el-col :span="11">
            <el-input-number v-model="annotationForm.normX" :min="0" :max="1" :step="0.01" style="width: 100%" />
          </el-col>
          <el-col :span="2" style="text-align: center">/</el-col>
          <el-col :span="11">
            <el-input-number v-model="annotationForm.normY" :min="0" :max="1" :step="0.01" style="width: 100%" />
          </el-col>
        </el-form-item>
        <el-form-item label="关联设备ID">
          <el-input v-model="annotationForm.associatedDeviceId" />
        </el-form-item>
        <el-form-item label="传感器类型">
          <el-input v-model="annotationForm.associatedSensorType" />
        </el-form-item>
        <el-form-item label="设备型号">
          <el-input v-model="annotationForm.deviceModel" />
        </el-form-item>
        <el-form-item label="安装位置">
          <el-input v-model="annotationForm.installLocation" />
        </el-form-item>
        <el-form-item label="动态数据源">
          <el-input v-model="annotationForm.dataSource" placeholder="如 sensor.demo.xxx" />
        </el-form-item>
        <el-form-item label="静态扩展 JSON">
          <el-input v-model="annotationForm.staticInfoJson" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="annotationForm.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="annotationDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submitAnnotation">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="detailVisible" title="标注详情" width="520px">
      <template v-if="detailRecord">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="名称">{{ detailRecord.annotationName }}</el-descriptions-item>
          <el-descriptions-item label="类型">{{ detailRecord.annotationType }}</el-descriptions-item>
          <el-descriptions-item label="设备">{{ detailRecord.associatedDeviceId }}</el-descriptions-item>
          <el-descriptions-item label="型号">{{ detailRecord.deviceModel }}</el-descriptions-item>
          <el-descriptions-item label="位置">{{ detailRecord.installLocation }}</el-descriptions-item>
          <el-descriptions-item label="静态扩展">{{ detailRecord.staticInfoJson || '—' }}</el-descriptions-item>
          <el-descriptions-item label="动态快照">{{ detailRecord.dynamicDataJson || '（点击刷新模拟数据）' }}</el-descriptions-item>
        </el-descriptions>
        <div style="margin-top: 12px">
          <el-button type="primary" @click="pullDynamic(detailRecord)">刷新动态数据（Demo）</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="logDialogVisible" :title="logDialogTitle" width="560px">
      <el-form :model="logForm" label-width="100px">
        <el-form-item label="类别">
          <el-input v-model="logForm.logCategory" />
        </el-form-item>
        <el-form-item label="动作">
          <el-input v-model="logForm.actionType" />
        </el-form-item>
        <el-form-item label="操作者">
          <el-input v-model="logForm.operatorName" />
        </el-form-item>
        <el-form-item label="资源引用">
          <el-input v-model="logForm.resourceRef" />
        </el-form-item>
        <el-form-item label="摘要">
          <el-input v-model="logForm.summary" />
        </el-form-item>
        <el-form-item label="详情">
          <el-input v-model="logForm.detail" type="textarea" :rows="4" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="logDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submitLog">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onUnmounted, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Plus,
  Location,
  Warning,
  Refresh,
  Upload,
  Download,
  Delete
} from '@element-plus/icons-vue'
import Hls from 'hls.js'
import { useAppStore } from '@/store'
import {
  getAnnotationList,
  addAnnotation,
  updateAnnotation,
  deleteAnnotation,
  batchDeleteAnnotations,
  importAnnotationsCsv,
  importAnnotationsXlsx,
  downloadAnnotationsCsv,
  downloadAnnotationsXlsx,
  getActiveAlarms,
  pageAlarms,
  confirmAlarm,
  pageAnnotationLogs,
  createAnnotationLog,
  updateAnnotationLog,
  deleteAnnotationLog,
  downloadAnnotationLogsTsv,
  importAnnotationLogsTsv,
  refreshAnnotationDynamicDemo
} from '@/api/annotationAlarm'

const appStore = useAppStore()
const isAdmin = computed(() => appStore.userInfo?.role === 'admin')
const username = computed(() => appStore.userInfo?.username || 'user')

const host = typeof window !== 'undefined' ? window.location.host : ''

const activeTab = ref('panorama')
const annotationList = ref([])
const alarmList = ref([])
const selectedAnnotationIds = ref([])
const pickAnnotationMode = ref(false)

const videoRef = ref(null)
const videoBoardRef = ref(null)
let hlsPlayer = null
let ws = null

const wsStatus = ref('未连接')

const annotationDialogVisible = ref(false)
const annotationDialogTitle = ref('')
const annotationFormRef = ref(null)
const annotationForm = reactive({
  id: null,
  annotationName: '',
  annotationType: '设备',
  normX: 0.5,
  normY: 0.5,
  associatedDeviceId: '',
  associatedSensorType: '',
  deviceModel: '',
  installLocation: '',
  dataSource: '',
  staticInfoJson: '',
  remark: ''
})

const annotationRules = {
  annotationName: [{ required: true, message: '请输入标注名称', trigger: 'blur' }],
  annotationType: [{ required: true, message: '请选择类型', trigger: 'change' }]
}

const detailVisible = ref(false)
const detailRecord = ref(null)

const alarmQuery = reactive({
  status: '',
  alarmSource: '',
  keyword: ''
})
const alarmHistory = reactive({
  content: [],
  totalElements: 0,
  totalPages: 0,
  number: 0,
  size: 10
})

const logQuery = reactive({
  logCategory: '',
  actionType: '',
  operatorName: '',
  keyword: ''
})
const logPage = reactive({
  content: [],
  totalElements: 0,
  totalPages: 0,
  number: 0,
  size: 10
})

const logDialogVisible = ref(false)
const logDialogTitle = ref('')
const logForm = reactive({
  id: null,
  logCategory: 'LOG_AUDIT',
  actionType: 'NOTE',
  operatorName: '',
  resourceRef: '',
  summary: '',
  detail: ''
})

const visibleAnnotations = computed(() => annotationList.value.filter((a) => a.isVisible === 1))

const activeOverlayAlarms = computed(() => alarmList.value.filter((a) => a.status !== '已处置'))

function normText(row) {
  const nx = row.normX != null ? Number(row.normX).toFixed(3) : '—'
  const ny = row.normY != null ? Number(row.normY).toFixed(3) : '—'
  return `${nx}, ${ny}`
}

function markerNormStyle(nx, ny) {
  const x = nx != null ? nx : 0
  const y = ny != null ? ny : 0
  return {
    left: `${x * 100}%`,
    top: `${y * 100}%`
  }
}

function alarmNorm(alarm) {
  if (alarm.normX != null && alarm.normY != null) {
    return { nx: alarm.normX, ny: alarm.normY }
  }
  const nx = alarm.positionX != null ? alarm.positionX / 800 : 0.5
  const ny = alarm.positionY != null ? alarm.positionY / 400 : 0.5
  return { nx, ny }
}

function alarmMarkerStyle(alarm) {
  const { nx, ny } = alarmNorm(alarm)
  const st = markerNormStyle(nx, ny)
  const c = alarm.displayStyle && alarm.displayStyle.color
  return { ...st, color: c || '#e6a23c' }
}

function alarmMarkerClass(alarm) {
  const band = alarm.displayStyle && alarm.displayStyle.priorityBand
  if (band === 'HIGH') return 'band-high'
  if (band === 'LOW') return 'band-low'
  return 'band-mid'
}

function alarmLevelTag(level) {
  const types = { 严重: 'danger', 警告: 'warning', 提示: 'info' }
  return types[level] || 'warning'
}

function resetAnnotationForm() {
  annotationForm.id = null
  annotationForm.annotationName = ''
  annotationForm.annotationType = '设备'
  annotationForm.normX = 0.5
  annotationForm.normY = 0.5
  annotationForm.associatedDeviceId = ''
  annotationForm.associatedSensorType = ''
  annotationForm.deviceModel = ''
  annotationForm.installLocation = ''
  annotationForm.dataSource = ''
  annotationForm.staticInfoJson = ''
  annotationForm.remark = ''
}

function openAnnotationDialog(row) {
  if (!isAdmin.value) return
  if (row) {
    annotationDialogTitle.value = '编辑标注'
    Object.assign(annotationForm, row)
    if (annotationForm.normX == null && row.positionX != null) {
      annotationForm.normX = Math.min(1, Math.max(0, row.positionX / 800))
    }
    if (annotationForm.normY == null && row.positionY != null) {
      annotationForm.normY = Math.min(1, Math.max(0, row.positionY / 400))
    }
  } else {
    annotationDialogTitle.value = '新增标注'
    resetAnnotationForm()
  }
  annotationDialogVisible.value = true
}

function onOverlayClick(ev) {
  if (!isAdmin.value || !pickAnnotationMode.value || !videoBoardRef.value) return
  const rect = videoBoardRef.value.getBoundingClientRect()
  const x = (ev.clientX - rect.left) / rect.width
  const y = (ev.clientY - rect.top) / rect.height
  resetAnnotationForm()
  annotationForm.normX = Math.min(1, Math.max(0, x))
  annotationForm.normY = Math.min(1, Math.max(0, y))
  annotationDialogTitle.value = '新增标注（画面拾取）'
  annotationDialogVisible.value = true
}

function openAnnotationDetail(row) {
  detailRecord.value = row
  detailVisible.value = true
}

async function pullDynamic(row) {
  try {
    const res = await refreshAnnotationDynamicDemo(row.id)
    row.dynamicDataJson = JSON.stringify(res.data)
    detailRecord.value = { ...row }
    ElMessage.success('已刷新动态数据')
  } catch {
    /* axios 拦截器 */
  }
}

async function submitAnnotation() {
  if (!annotationFormRef.value) return
  await annotationFormRef.value.validate(async (valid) => {
    if (!valid) return
    try {
      const payload = { ...annotationForm }
      payload.positionX = payload.normX != null ? payload.normX * 800 : 0
      payload.positionY = payload.normY != null ? payload.normY * 400 : 0
      payload.isVisible = 1
      if (payload.id) {
        await updateAnnotation(payload)
      } else {
        await addAnnotation(payload)
      }
      ElMessage.success('保存成功')
      annotationDialogVisible.value = false
      pickAnnotationMode.value = false
      await loadAnnotationList()
    } catch {
      /* 拦截器 */
    }
  })
}

async function removeAnnotation(row) {
  try {
    await ElMessageBox.confirm('确认删除该标注吗？', '提示', { type: 'warning' })
    await deleteAnnotation(row.id)
    ElMessage.success('已删除')
    await loadAnnotationList()
  } catch (e) {
    if (e !== 'cancel') {
      /* handled */
    }
  }
}

async function persistVisibility(row) {
  if (!isAdmin.value) return
  try {
    await updateAnnotation(row)
  } catch {
    await loadAnnotationList()
  }
}

function onAnSelection(rows) {
  selectedAnnotationIds.value = rows.map((r) => r.id)
}

async function batchDelete() {
  if (!selectedAnnotationIds.value.length) return
  try {
    await ElMessageBox.confirm(`确认删除 ${selectedAnnotationIds.value.length} 条标注？`, '批量删除', {
      type: 'warning'
    })
    await batchDeleteAnnotations(selectedAnnotationIds.value)
    ElMessage.success('批量删除完成')
    await loadAnnotationList()
    selectedAnnotationIds.value = []
  } catch (e) {
    if (e !== 'cancel') {
      /* */
    }
  }
}

async function beforeCsvImport(file) {
  try {
    const res = await importAnnotationsCsv(file)
    ElMessage.success(`CSV 导入 ${res.data} 条`)
    await loadAnnotationList()
  } catch {
    /* */
  }
  return false
}

async function beforeXlsxImport(file) {
  try {
    const res = await importAnnotationsXlsx(file)
    ElMessage.success(`Excel 导入 ${res.data} 条`)
    await loadAnnotationList()
  } catch {
    /* */
  }
  return false
}

async function doExportCsv() {
  try {
    await downloadAnnotationsCsv()
  } catch {
    ElMessage.error('导出失败（需管理员登录）')
  }
}

async function doExportXlsx() {
  try {
    await downloadAnnotationsXlsx()
  } catch {
    ElMessage.error('导出失败（需管理员登录）')
  }
}

async function disposeAlarm(row) {
  try {
    const { value } = await ElMessageBox.prompt('处置说明', '告警处置', {
      confirmButtonText: '提交',
      cancelButtonText: '取消',
      inputPlaceholder: '可选：填写处置说明'
    })
    await confirmAlarm(row.id, username.value, value || '已处置')
    ElMessage.success('已处置')
    await loadAlarmList()
  } catch (e) {
    if (e !== 'cancel') {
      /* */
    }
  }
}

async function loadAnnotationList() {
  try {
    const res = await getAnnotationList()
    annotationList.value = res.data || []
  } catch {
    /* */
  }
}

async function loadAlarmList() {
  try {
    const res = await getActiveAlarms()
    alarmList.value = res.data || []
  } catch {
    /* */
  }
}

async function loadAlarmHistory() {
  try {
    const res = await pageAlarms({
      page: alarmHistory.number,
      size: alarmHistory.size,
      status: alarmQuery.status || undefined,
      alarmSource: alarmQuery.alarmSource || undefined,
      keyword: alarmQuery.keyword || undefined
    })
    const d = res.data || {}
    alarmHistory.content = d.content || []
    alarmHistory.totalElements = d.totalElements || 0
    alarmHistory.totalPages = d.totalPages || 0
    alarmHistory.number = d.number || 0
    alarmHistory.size = d.size || 10
  } catch {
    /* */
  }
}

function onAlarmPage(p) {
  alarmHistory.number = p - 1
  loadAlarmHistory()
}

async function loadLogs() {
  try {
    const res = await pageAnnotationLogs({
      page: logPage.number,
      size: logPage.size,
      logCategory: logQuery.logCategory || undefined,
      actionType: logQuery.actionType || undefined,
      operatorName: logQuery.operatorName || undefined,
      keyword: logQuery.keyword || undefined
    })
    const d = res.data || {}
    logPage.content = d.content || []
    logPage.totalElements = d.totalElements || 0
    logPage.totalPages = d.totalPages || 0
    logPage.number = d.number || 0
    logPage.size = d.size || 10
  } catch {
    /* */
  }
}

function onLogPage(p) {
  logPage.number = p - 1
  loadLogs()
}

function openLogDialog(row) {
  if (!isAdmin.value) return
  if (row) {
    logDialogTitle.value = '编辑日志'
    Object.assign(logForm, row)
  } else {
    logDialogTitle.value = '新增日志'
    logForm.id = null
    logForm.logCategory = 'LOG_AUDIT'
    logForm.actionType = 'NOTE'
    logForm.operatorName = username.value
    logForm.resourceRef = ''
    logForm.summary = ''
    logForm.detail = ''
  }
  logDialogVisible.value = true
}

async function submitLog() {
  try {
    if (logForm.id) {
      await updateAnnotationLog({ ...logForm })
    } else {
      await createAnnotationLog({ ...logForm })
    }
    ElMessage.success('已保存')
    logDialogVisible.value = false
    await loadLogs()
  } catch {
    /* */
  }
}

async function removeLog(row) {
  try {
    await ElMessageBox.confirm('删除该日志？', '提示', { type: 'warning' })
    await deleteAnnotationLog(row.id)
    await loadLogs()
  } catch (e) {
    if (e !== 'cancel') {
      /* */
    }
  }
}

async function downloadLogs() {
  try {
    await downloadAnnotationLogsTsv({
      logCategory: logQuery.logCategory || undefined,
      actionType: logQuery.actionType || undefined,
      operatorName: logQuery.operatorName || undefined,
      keyword: logQuery.keyword || undefined
    })
  } catch {
    ElMessage.error('导出失败')
  }
}

async function beforeLogImport(file) {
  try {
    const res = await importAnnotationLogsTsv(file)
    ElMessage.success(`导入 ${res.data} 条`)
    await loadLogs()
  } catch {
    /* */
  }
  return false
}

function attachHls(url) {
  const video = videoRef.value
  if (!video || !url) return
  if (hlsPlayer) {
    hlsPlayer.destroy()
    hlsPlayer = null
  }
  if (Hls.isSupported()) {
    hlsPlayer = new Hls({ enableWorker: true })
    hlsPlayer.loadSource(url)
    hlsPlayer.attachMedia(video)
  } else if (video.canPlayType('application/vnd.apple.mpegurl')) {
    video.src = url
  } else {
    ElMessage.warning('当前浏览器无法播放 HLS，仅显示标注叠加 Demo 画布')
  }
}

async function loadVideo() {
  try {
    const base =
      typeof window !== 'undefined' ? window.location.origin.replace(/\/$/, '') : ''
    const url = base ? `${base}/panorama/hls.m3u8` : ''
    attachHls(url)
  } catch {
    /* */
  }
}

function connectWs() {
  const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  const raw = (appStore.token || '').trim()
  const jwt = raw.startsWith('Bearer ') ? raw.slice(7).trim() : raw
  const qs = jwt ? `?token=${encodeURIComponent(jwt)}` : ''
  ws = new WebSocket(`${proto}//${window.location.host}/ws/external-alarm${qs}`)
  ws.onopen = () => {
    wsStatus.value = '已连接（订阅广播）'
  }
  ws.onclose = () => {
    wsStatus.value = '已断开'
  }
  ws.onmessage = (ev) => {
    try {
      const msg = JSON.parse(ev.data)
      const eventType = msg.eventType
      const alarm = msg.alarm
      if (!alarm) return
      if (eventType === 'ALARM_PUSH') {
        if (
          !isAdmin.value &&
          (alarm.alarmType === '融合摄像机故障降级' || alarm.alarmType === '融合拼接运行故障')
        ) {
          return
        }
        const idx = alarmList.value.findIndex((a) => a.id === alarm.id)
        if (idx >= 0) {
          alarmList.value.splice(idx, 1, { ...alarmList.value[idx], ...alarm })
        } else {
          alarmList.value.unshift(alarm)
        }
      } else if (eventType === 'ALARM_DISPOSED') {
        alarmList.value = alarmList.value.filter((a) => a.id !== alarm.id)
      }
    } catch {
      /* ignore parse errors */
    }
  }
}

async function reloadPanorama() {
  await loadVideo()
  await loadAnnotationList()
  await loadAlarmList()
}

watch(activeTab, (t) => {
  if (t === 'alarms') {
    loadAlarmHistory()
  }
  if (t === 'logs') {
    loadLogs()
  }
})

onMounted(async () => {
  await reloadPanorama()
  connectWs()
})

onUnmounted(() => {
  if (hlsPlayer) {
    hlsPlayer.destroy()
    hlsPlayer = null
  }
  if (ws) {
    ws.close()
    ws = null
  }
})
</script>

<style scoped>
.annotation-alarm {
  padding-bottom: 24px;
}
.tab-alert {
  margin-bottom: 12px;
}
.toolbar-row {
  margin-bottom: 8px;
}
.hint {
  font-size: 12px;
  color: #909399;
}
.hint code {
  font-size: 11px;
}
.video-board {
  position: relative;
  width: 100%;
  max-width: 1120px;
  margin: 12px auto 20px;
  background: #000;
  border-radius: 8px;
  overflow: hidden;
  border: 1px solid rgba(255, 255, 255, 0.12);
}
.panorama-video {
  width: 100%;
  display: block;
  max-height: 520px;
  background: #0a1628;
}
.video-overlay {
  position: absolute;
  left: 0;
  top: 0;
  right: 0;
  bottom: 0;
  pointer-events: none;
}
.pick-layer {
  position: absolute;
  inset: 0;
  z-index: 1;
  pointer-events: auto;
  cursor: crosshair;
  box-shadow: inset 0 0 0 2px rgba(64, 158, 255, 0.35);
  background: transparent;
}
.marker {
  position: absolute;
  z-index: 2;
  transform: translate(-50%, -50%);
  pointer-events: auto;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 22px;
}
.annotation-marker {
  color: #409eff;
  filter: drop-shadow(0 0 4px rgba(0, 0, 0, 0.8));
}
.alarm-marker {
  filter: drop-shadow(0 0 4px rgba(0, 0, 0, 0.85));
}
.alarm-marker.band-high {
  animation: alarm-blink 0.7s ease-in-out infinite;
}
.alarm-marker.band-mid {
  animation: alarm-soft 1.4s ease-in-out infinite;
}
.alarm-marker.band-low {
  opacity: 0.95;
}
@keyframes alarm-blink {
  0%,
  100% {
    opacity: 1;
    transform: translate(-50%, -50%) scale(1);
  }
  50% {
    opacity: 0.35;
    transform: translate(-50%, -50%) scale(1.15);
  }
}
@keyframes alarm-soft {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.65;
  }
}
.admin-card {
  margin-bottom: 16px;
}
.alarm-bubble {
  font-size: 13px;
  line-height: 1.5;
}
.alarm-bubble .muted {
  color: #909399;
  font-size: 12px;
}
.log-filter {
  margin-bottom: 12px;
}
.pager {
  margin-top: 12px;
  justify-content: flex-end;
}
</style>
