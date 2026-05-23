<template>
  <div class="fusion-plan">
    <el-card>
      <template #header>
        <div class="card-header">
          <div>
            <span>融合方案配置</span>
          </div>
          <el-button type="primary" :disabled="!isAdmin" @click="handleAdd">
            <el-icon><Plus /></el-icon>新建方案
          </el-button>
        </div>
      </template>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        class="fusion-plan-tip"
        title="在「视频采集管理」维护两路及以上在线摄像机；在「畸变校正处理」为各机位绑定并通过校验的标定文件。默认要求方案内全部摄像机已标定，拼接时将按 device_id 自动应用 RX-FR1.2 校正。方案配置为「已激活」后，须在「融合方案切换」中执行生效，操作员方可在「视频融合拼接」页选用；多个方案可同时生效。"
      />

      <el-table :data="planList" stripe v-loading="loading">
        <el-table-column prop="planName" label="方案名称" min-width="160" />
        <el-table-column label="配置摘要" min-width="280">
          <template #default="{ row }">
            <span>{{ formatPlanSummary(row) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="fusionType" label="融合类型" width="110" />
        <el-table-column label="摄像机" width="88">
          <template #default="{ row }">
            {{ cameraCount(row) }} 台
          </template>
        </el-table-column>
        <el-table-column label="标定就绪" width="120">
          <template #default="{ row }">
            <el-tag :type="row.calibrationReady ? 'success' : 'warning'" size="small">
              {{ row.calibrationSummary || '—' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="须全部标定" width="100">
          <template #default="{ row }">
            {{ row.requireCalibration === 0 ? '否' : '是' }}
          </template>
        </el-table-column>
        <el-table-column prop="seamStrategy" label="接缝策略" width="90" />
        <el-table-column prop="maskImageFormat" label="Mask格式" width="100" />
        <el-table-column label="激活状态" width="100">
          <template #default="{ row }">
            <el-tag :type="isPlanAvailable(row) ? 'success' : 'info'">
              {{ isPlanAvailable(row) ? '已激活' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="260">
          <template #default="{ row }">
            <el-button type="primary" size="small" :disabled="!isAdmin" @click="handleEdit(row)">
              编辑
            </el-button>
            <el-button type="success" size="small" :disabled="!isAdmin" @click="handleCopy(row)">
              复制
            </el-button>
            <el-button type="danger" size="small" :disabled="!isAdmin" @click="handleDelete(row)">
              删除
            </el-button>
            <el-button
              v-if="isPlanAvailable(row)"
              type="warning"
              size="small"
              :disabled="!isAdmin"
              @click="handleTogglePlanAvailability(row, false)"
            >
              禁用
            </el-button>
            <el-button
              v-else
              type="success"
              size="small"
              :disabled="!isAdmin"
              @click="handleTogglePlanAvailability(row, true)"
            >
              激活
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card class="log-card">
      <template #header>
        <span>方案配置操作日志（最近 100 条）</span>
        <el-button text type="primary" @click="loadOperationLogs">刷新</el-button>
      </template>
      <el-table :data="operationLogs" size="small" v-loading="logLoading" max-height="320">
        <el-table-column prop="createTime" label="时间" width="170" />
        <el-table-column prop="actionType" label="动作" width="90" />
        <el-table-column prop="planName" label="方案名称" width="160" />
        <el-table-column prop="detail" label="说明" min-width="200" />
        <el-table-column prop="operatorName" label="操作人" width="100" />
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="720px" destroy-on-close>
      <el-form ref="planFormRef" :model="planForm" :rules="rules" label-width="132px">
        <el-form-item label="方案名称" prop="planName">
          <el-input v-model="planForm.planName" placeholder="全局唯一，便于识别" maxlength="128" show-word-limit />
        </el-form-item>
        <el-form-item label="融合类型" prop="fusionType">
          <el-select v-model="planForm.fusionType" placeholder="请选择：同层 / 跨层 / 多区域">
            <el-option label="同层" value="同层融合" />
            <el-option label="跨层" value="跨层融合" />
            <el-option label="多区域" value="多区域融合" />
          </el-select>
        </el-form-item>
        <el-form-item label="摄像机组合" prop="cameraIds">
          <el-select
            v-model="planForm.cameraIds"
            multiple
            filterable
            placeholder="仅从「视频采集管理」中状态为在线的设备选择，至少 2 台"
            style="width: 100%"
          >
            <el-option
              v-for="device in onlineDevices"
              :key="device.id"
              :label="deviceOptionLabel(device)"
              :value="String(device.id)"
            />
          </el-select>
          <div class="form-tip">列表与「视频采集管理」一致，仅展示在线设备；保存时服务端再次校验在线状态且不少于 2 台。标定状态来自「畸变校正处理」。</div>
        </el-form-item>
        <el-form-item label="须全部标定">
          <el-switch
            v-model="planForm.requireCalibration"
            :active-value="1"
            :inactive-value="0"
            active-text="开启（推荐）"
            inactive-text="关闭"
          />
          <div class="form-tip">开启时保存与融合拼接均要求所选摄像机已绑定有效标定；关闭时无标定设备将使用原图参与拼接。</div>
        </el-form-item>
        <el-form-item label="输出分辨率" prop="outputResolution">
          <el-select v-model="planForm.outputResolution" allow-create filterable default-first-option>
            <el-option label="3840×2160（默认）" value="3840x2160" />
            <el-option label="1920×1080" value="1920x1080" />
          </el-select>
        </el-form-item>
        <el-form-item label="视频帧率" prop="outputFrameRate">
          <el-input-number v-model="planForm.outputFrameRate" :min="1" :max="60" /> fps
        </el-form-item>
        <el-form-item label="视频码率" prop="outputBitrate">
          <el-input-number v-model="planForm.outputBitrate" :min="512" :max="50000" :step="256" /> kbps
          <span class="form-tip-inline">默认 8192 kbps</span>
        </el-form-item>
        <el-form-item label="接缝策略" prop="seamStrategy">
          <el-radio-group v-model="planForm.seamStrategy">
            <el-radio label="自动">自动检测接缝</el-radio>
            <el-radio label="手动">手动调整接缝</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="Mask输出尺寸" prop="maskImageSize">
          <el-input v-model="planForm.maskImageSize" placeholder="宽x高，与全景画布一致，如 3840x2160" />
        </el-form-item>
        <el-form-item label="Mask图格式">
          <el-input model-value="PNG 灰度（固定）" disabled />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :disabled="!isAdmin" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, computed, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAppStore } from '@/store'
import {
  getFusionPlanList,
  addFusionPlan,
  updateFusionPlan,
  deleteFusionPlan,
  copyFusionPlan,
  setFusionPlanActivation,
  getFusionPlanOperationLogs
} from '@/api/fusionPlan'
import { getDeviceList } from '@/api/videoDevice'
import { getBoundCalibrationDeviceIds } from '@/api/demoProcessing'

const appStore = useAppStore()
const isAdmin = computed(() => appStore.userInfo?.role === 'admin')

const loading = ref(false)
const logLoading = ref(false)
const dialogVisible = ref(false)
const dialogTitle = ref('')
const planList = ref([])
const allDevices = ref([])
const operationLogs = ref([])
const validCalibrationDeviceIds = ref(new Set())

const onlineDevices = computed(() =>
  (allDevices.value || []).filter((d) => (d.status || '') === '在线')
)

/** 与后端一致：enabled 为 0 表示禁用，null/1 表示已激活 */
function isPlanAvailable(row) {
  return row && row.enabled !== 0
}

const planFormRef = ref(null)

const planForm = reactive({
  id: null,
  planName: '',
  fusionType: '同层融合',
  cameraIds: [],
  outputResolution: '3840x2160',
  outputFrameRate: 25,
  outputBitrate: 8192,
  seamStrategy: '自动',
  maskImageSize: '3840x2160',
  requireCalibration: 1
})

const rules = {
  planName: [{ required: true, message: '请输入唯一方案名称', trigger: 'blur' }],
  fusionType: [{ required: true, message: '请选择融合类型', trigger: 'change' }],
  cameraIds: [
    { required: true, message: '请选择摄像机', trigger: 'change' },
    {
      validator: (_r, v, cb) => {
        if (!v || v.length < 2) {
          cb(new Error('至少选择 2 台在线摄像机'))
        } else {
          cb()
        }
      },
      trigger: 'change'
    }
  ],
  outputResolution: [{ required: true, message: '请配置输出分辨率', trigger: 'change' }],
  outputFrameRate: [{ required: true, message: '请配置帧率', trigger: 'change' }],
  outputBitrate: [{ required: true, message: '请配置码率', trigger: 'change' }],
  seamStrategy: [{ required: true, message: '请选择接缝策略', trigger: 'change' }],
  maskImageSize: [{ required: true, message: '请填写 Mask 输出尺寸', trigger: 'blur' }]
}

function deviceOptionLabel(device) {
  const base = `${device.deviceName} (ID:${device.id})`
  if (validCalibrationDeviceIds.value.has(device.id)) {
    return `${base} · 已标定`
  }
  return `${base} · 未标定`
}

function cameraCount(row) {
  if (!row.cameraIds) return 0
  return row.cameraIds.split(',').filter(Boolean).length
}

function formatPlanSummary(row) {
  const res = row.outputResolution || '-'
  const fps = row.outputFrameRate != null ? `${row.outputFrameRate}fps` : '-'
  const br = row.outputBitrate != null ? `${row.outputBitrate}kbps` : '-'
  return `${res} / ${fps} / ${br}`
}

const operatorName = () => appStore.userInfo?.username || 'admin'

const handleAdd = () => {
  dialogTitle.value = '新建融合方案'
  planForm.id = null
  planForm.planName = ''
  planForm.fusionType = '同层融合'
  planForm.cameraIds = []
  planForm.outputResolution = '3840x2160'
  planForm.outputFrameRate = 25
  planForm.outputBitrate = 8192
  planForm.seamStrategy = '自动'
  planForm.maskImageSize = '3840x2160'
  planForm.requireCalibration = 1
  dialogVisible.value = true
}

const handleEdit = (row) => {
  dialogTitle.value = '编辑融合方案'
  Object.assign(planForm, row)
  planForm.cameraIds = row.cameraIds ? row.cameraIds.split(',') : []
  planForm.requireCalibration = row.requireCalibration === 0 ? 0 : 1
  dialogVisible.value = true
}

const handleCopy = async (row) => {
  try {
    const { value } = await ElMessageBox.prompt(
      '将基于当前方案复制为新方案，可在下方修改名称；留空则由系统按「原名+副本」生成唯一名称，复制后可在列表中点击「编辑」调整参数。',
      '复制融合方案',
      {
        confirmButtonText: '确定复制',
        cancelButtonText: '取消',
        inputValue: `${row.planName}副本`
      }
    )
    const trimmed = value != null ? String(value).trim() : ''
    await copyFusionPlan(row.id, trimmed || undefined, operatorName())
    ElMessage.success('复制成功')
    await loadPlanList()
    await loadOperationLogs()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error('复制失败')
  }
}

const handleDelete = async (row) => {
  try {
    await ElMessageBox.confirm(
      '确定删除该废弃融合方案？删除后配置记录将不可恢复；若该方案曾处于激活状态，系统将自动尝试激活列表中的其他方案。正在运行的融合流水线不依赖本条配置记录。',
      '删除融合方案（二次确认）',
      {
        confirmButtonText: '确定删除',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    await deleteFusionPlan(row.id, operatorName())
    ElMessage.success('删除成功')
    await loadPlanList()
    await loadOperationLogs()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error('删除失败')
  }
}

const handleTogglePlanAvailability = async (row, makeAvailable) => {
  const op = operatorName()
  try {
    if (makeAvailable) {
      await ElMessageBox.confirm(
        `将方案「${row.planName}」设为已激活？已激活方案可在「融合方案切换」中执行生效；生效后方可在「视频融合拼接」中选用。`,
        '设为已激活',
        { confirmButtonText: '确定', cancelButtonText: '取消', type: 'info' }
      )
      await setFusionPlanActivation(row.id, true, op)
      ElMessage.success('已设为已激活')
    } else {
      await ElMessageBox.confirm(
        `将方案「${row.planName}」设为禁用？禁用后不可执行生效；若该方案已生效，将同时清除生效标记。`,
        '设为禁用',
        { confirmButtonText: '确定禁用', cancelButtonText: '取消', type: 'warning' }
      )
      await setFusionPlanActivation(row.id, false, op)
      ElMessage.success('已设为禁用')
    }
    await loadPlanList()
    await loadOperationLogs()
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(makeAvailable ? '激活失败' : '禁用失败')
  }
}

const handleSubmit = async () => {
  if (!planFormRef.value) return
  await planFormRef.value.validate(async (valid) => {
    if (!valid) return
    try {
      const data = {
        ...planForm,
        cameraIds: planForm.cameraIds.join(','),
        maskImageFormat: 'PNG灰度'
      }
      const op = operatorName()
      if (planForm.id) {
        await updateFusionPlan(data, op)
        ElMessage.success('配置校验通过，已持久化保存并覆盖原方案')
      } else {
        await addFusionPlan(data, op)
        ElMessage.success('配置校验通过，已持久化保存')
      }
      dialogVisible.value = false
      await loadPlanList()
      await loadOperationLogs()
    } catch {
      /* 错误由 axios 拦截器提示 */
    }
  })
}

const loadPlanList = async () => {
  loading.value = true
  try {
    const res = await getFusionPlanList({})
    planList.value = res.data || []
  } catch (error) {
    console.error(error)
  } finally {
    loading.value = false
  }
}

const loadBoundCalibrations = async () => {
  try {
    const res = await getBoundCalibrationDeviceIds()
    const ids = res.data || []
    validCalibrationDeviceIds.value = new Set(ids.map((id) => Number(id)))
  } catch (error) {
    console.error(error)
    validCalibrationDeviceIds.value = new Set()
  }
}

const loadDevices = async () => {
  try {
    const res = await getDeviceList({})
    allDevices.value = res.data || []
  } catch (error) {
    console.error(error)
  }
}

const loadOperationLogs = async () => {
  logLoading.value = true
  try {
    const res = await getFusionPlanOperationLogs()
    operationLogs.value = res.data || []
  } catch (error) {
    console.error(error)
  } finally {
    logLoading.value = false
  }
}

watch(dialogVisible, (open) => {
  if (open) {
    loadDevices()
    loadBoundCalibrations()
  }
})

onMounted(() => {
  loadPlanList()
  loadDevices()
  loadBoundCalibrations()
  loadOperationLogs()
})
</script>

<style scoped>
.fusion-plan-tip {
  margin-bottom: 16px;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.log-card {
  margin-top: 16px;
}
.form-tip {
  font-size: 12px;
  color: rgba(200, 212, 232, 0.5);
  line-height: 1.5;
  margin-top: 4px;
}
.form-tip-inline {
  margin-left: 8px;
  font-size: 12px;
  color: rgba(200, 212, 232, 0.5);
}
</style>
