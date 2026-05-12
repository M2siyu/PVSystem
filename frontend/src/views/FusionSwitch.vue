<template>
  <div class="fusion-switch">
    <el-alert
      title="RX-FR2.2 融合方案切换"
      type="info"
      show-icon
      :closable="false"
      class="mb-16"
      description="仅「已激活」的融合方案会出现在下方列表并允许作为切换目标；禁用方案在「融合方案配置」中管理。支持管理员手动切换与外部系统 REST 触发（令牌见后端 pv.management.api-token）。切换模式：立即切换与平滑切换（Demo 以耗时示意过渡）。切换记录写入 fusion_switch_history。"
    />

    <el-card>
      <template #header>
        <span>融合方案切换</span>
      </template>

      <el-row :gutter="20">
        <el-col :span="8">
          <el-card class="plan-card" shadow="hover">
            <template #header>
              <div class="plan-header">
                <span>当前激活方案</span>
                <el-tag type="success">运行中</el-tag>
              </div>
            </template>
            <div class="plan-info" v-if="activePlan">
              <h3>{{ activePlan.planName }}</h3>
              <p><strong>类型：</strong>{{ activePlan.planType }}</p>
              <p><strong>配置概要：</strong>{{ formatPlanSummary(activePlan) }}</p>
              <p><strong>摄像机：</strong>{{ activePlan.cameraIds }}</p>
            </div>
            <el-empty v-else description="暂无激活方案" />
          </el-card>
        </el-col>

        <el-col :span="16">
          <el-card>
            <template #header>
              <span>已激活方案（切换目标）</span>
              <span class="sub-hint">仅展示配置为已激活的方案；单击一行选中目标，随后在下方选择切换模式并执行</span>
            </template>
            <el-table
              :data="planList"
              stripe
              highlight-current-row
              v-loading="loading"
              @row-click="onRowClick"
              row-key="id"
            >
              <el-table-column prop="planName" label="方案名称" min-width="140" />
              <el-table-column label="配置概要" min-width="200">
                <template #default="{ row }">
                  {{ formatPlanSummary(row) }}
                </template>
              </el-table-column>
              <el-table-column prop="planType" label="类型" width="110" />
            </el-table>

            <div class="switch-actions">
              <div class="switch-actions-row">
                <span class="label">目标方案</span>
                <span class="value">{{ selectedPlan ? selectedPlan.planName : '请在上方表格中单击选择' }}</span>
              </div>
              <div class="switch-actions-row">
                <span class="label">切换模式</span>
                <el-radio-group v-model="switchMode">
                  <el-radio :label="0">立即切换（可能出现短暂黑帧）</el-radio>
                  <el-radio :label="1">平滑切换（无黑帧示意过渡）</el-radio>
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
                <span class="hint">
                  默认取自方案配置「平滑时长」；此处可覆盖（1～120）
                </span>
              </div>
              <el-button
                type="primary"
                :disabled="!selectedPlan || !isPlanAvailableForSwitch(selectedPlan) || selectedPlan.isActive === 1 || executing"
                :loading="executing"
                @click="handleExecuteSwitch"
              >
                执行切换
              </el-button>
            </div>
          </el-card>
        </el-col>
      </el-row>

      <el-divider />

      <el-card>
        <template #header>
          <span>切换历史记录</span>
        </template>
        <el-table :data="historyList" stripe max-height="420">
          <el-table-column prop="time" label="切换时间" width="178" />
          <el-table-column prop="triggerSource" label="触发" width="88">
            <template #default="{ row }">
              {{ row.triggerSource === 'API' ? 'API' : '手动' }}
            </template>
          </el-table-column>
          <el-table-column prop="operator" label="操作人/调用方" min-width="140" />
          <el-table-column prop="targetPlanId" label="方案ID" width="88" />
          <el-table-column prop="targetPlan" label="目标方案" min-width="140" />
          <el-table-column prop="switchMode" label="切换模式" width="100" />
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
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAppStore } from '@/store'
import { getFusionPlanList, getActivePlan, switchFusionPlan, getSwitchHistory } from '@/api/fusionPlan'

const appStore = useAppStore()
const activePlan = ref(null)
const planList = ref([])
const historyList = ref([])
const loading = ref(false)
const executing = ref(false)
const selectedPlan = ref(null)
const switchMode = ref(0)
const smoothSeconds = ref(3)

function formatPlanSummary(row) {
  if (!row) return '-'
  const res = row.outputResolution || '-'
  const fps = row.outputFrameRate != null ? `${row.outputFrameRate}fps` : '-'
  const br = row.outputBitrate != null ? `${row.outputBitrate}kbps` : '-'
  return `${res} / ${fps} / ${br}`
}

/** 与后端一致：enabled 为 0 表示禁用，不可参与切换 */
function isPlanAvailableForSwitch(row) {
  return row && row.enabled !== 0
}

function onRowClick(row) {
  if (!isPlanAvailableForSwitch(row)) {
    ElMessage.warning('仅已激活的融合方案可作为切换目标')
    return
  }
  selectedPlan.value = row
  if (row && row.switchDuration != null && row.switchDuration >= 1 && row.switchDuration <= 120) {
    smoothSeconds.value = row.switchDuration
  }
}

const handleExecuteSwitch = async () => {
  const row = selectedPlan.value
  if (!row || !isPlanAvailableForSwitch(row) || row.isActive === 1) return
  const modeName = switchMode.value === 0 ? '立即切换' : '平滑切换'
  let extra = ''
  if (switchMode.value === 1) {
    extra = `，平滑过渡约 ${smoothSeconds.value} 秒（Demo 示意）`
  }
  try {
    await ElMessageBox.confirm(
      `确认对「${row.planName}」使用「${modeName}」吗？${extra}`,
      '融合方案切换',
      {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    executing.value = true
    const operator = appStore.userInfo?.username || 'admin'
    const smoothParam = switchMode.value === 1 ? smoothSeconds.value : undefined
    const res = await switchFusionPlan(row.id, switchMode.value, operator, smoothParam)
    const msg = res.data?.message || '切换完成'
    ElMessage.success(msg)
    await loadData()
  } catch (error) {
    if (error !== 'cancel') {
      console.error(error)
    }
  } finally {
    executing.value = false
  }
}

const loadData = async () => {
  loading.value = true
  try {
    const [planRes, historyRes] = await Promise.all([
      getFusionPlanList({}),
      getSwitchHistory()
    ])
    const rawPlans = planRes.data || []
    planList.value = rawPlans.filter(isPlanAvailableForSwitch)
    historyList.value = historyRes.data || []
    try {
      const activeRes = await getActivePlan()
      activePlan.value = activeRes.data
    } catch {
      activePlan.value = null
    }
    const sel = selectedPlan.value
    if (sel && planList.value.length) {
      const still = planList.value.find((p) => p.id === sel.id)
      selectedPlan.value = still || null
    }
  } catch (error) {
    console.error(error)
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  loadData()
})
</script>

<style scoped>
.mb-16 {
  margin-bottom: 16px;
}

.sub-hint {
  margin-left: 12px;
  font-size: 12px;
  color: #909399;
}

.plan-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.plan-info h3 {
  color: #409eff;
  margin-bottom: 16px;
}

.plan-info p {
  margin: 8px 0;
  color: #606266;
}

.switch-actions {
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid #ebeef5;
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
  color: #606266;
  flex-shrink: 0;
}

.switch-actions-row .value {
  color: #303133;
  font-weight: 500;
}

.smooth-row .hint {
  font-size: 12px;
  color: #909399;
}
</style>
