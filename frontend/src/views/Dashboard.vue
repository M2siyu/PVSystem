<template>
  <div class="dashboard">
    <el-row :gutter="20" class="stat-row">
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-icon" style="background: #409eff">
            <el-icon><VideoCamera /></el-icon>
          </div>
          <div class="stat-info">
            <div class="stat-value">{{ stats.deviceTotal }}</div>
            <div class="stat-label">设备总数</div>
          </div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-icon" style="background: #67c23a">
            <el-icon><CircleCheck /></el-icon>
          </div>
          <div class="stat-info">
            <div class="stat-value">{{ stats.deviceOnline }}</div>
            <div class="stat-label">在线设备</div>
          </div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-icon" style="background: #e6a23c">
            <el-icon><VideoPlay /></el-icon>
          </div>
          <div class="stat-info">
            <div class="stat-value">{{ stats.streamConnections }}</div>
            <div class="stat-label">流连接数</div>
          </div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-icon" style="background: #f56c6c">
            <el-icon><Warning /></el-icon>
          </div>
          <div class="stat-info">
            <div class="stat-value">{{ stats.alarmCount }}</div>
            <div class="stat-label">活跃告警</div>
          </div>
        </div>
      </el-col>
    </el-row>

    <el-row :gutter="20" class="chart-row">
      <el-col :span="16">
        <el-card class="chart-card">
          <template #header>
            <span>系统资源监控</span>
          </template>
          <div ref="resourceChartRef" class="chart-container"></div>
        </el-card>
      </el-col>
      <el-col :span="8">
        <el-card class="chart-card">
          <template #header>
            <span>设备状态分布</span>
          </template>
          <div ref="deviceStatusChartRef" class="chart-container"></div>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="20" class="table-row">
      <el-col :span="24">
        <el-card>
          <template #header>
            <span>活跃告警</span>
          </template>
          <el-table :data="alarmList" stripe>
            <el-table-column prop="alarmType" label="告警类型" width="150" />
            <el-table-column prop="alarmLevel" label="告警级别" width="100">
              <template #default="{ row }">
                <el-tag :type="getAlarmLevelType(row.alarmLevel)">
                  {{ row.alarmLevel }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="deviceName" label="设备名称" width="150" />
            <el-table-column prop="alarmContent" label="告警内容" />
            <el-table-column prop="alarmTime" label="告警时间" width="180" />
            <el-table-column prop="status" label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="row.status === '已确认' ? 'success' : 'danger'">
                  {{ row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="120">
              <template #default="{ row }">
                <el-button type="primary" size="small" @click="handleConfirmAlarm(row)">
                  确认
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onBeforeUnmount } from 'vue'
import * as echarts from 'echarts'
import { getAlarmList, confirmAlarm as confirmAlarmApi } from '@/api/deviceMonitor'
import { ElMessage } from 'element-plus'

const resourceChartRef = ref(null)
const deviceStatusChartRef = ref(null)

const stats = reactive({
  deviceTotal: 0,
  deviceOnline: 0,
  streamConnections: 0,
  alarmCount: 0
})

const alarmList = ref([])

let resourceChart = null
let deviceStatusChart = null

const onWindowResize = () => {
  resourceChart?.resize()
  deviceStatusChart?.resize()
}

const initResourceChart = () => {
  if (!resourceChartRef.value) return
  resourceChart = echarts.init(resourceChartRef.value)
  const option = {
    tooltip: { trigger: 'axis', confine: true },
    legend: { data: ['CPU', '内存', 'GPU'], textStyle: { color: '#8b9dc3' } },
    xAxis: {
      type: 'category',
      data: ['00:00', '04:00', '08:00', '12:00', '16:00', '20:00', '24:00'],
      axisLine: { lineStyle: { color: '#3a4a5c' } },
      axisLabel: { color: '#8b9dc3' }
    },
    yAxis: {
      type: 'value',
      max: 100,
      axisLine: { lineStyle: { color: '#3a4a5c' } },
      axisLabel: { color: '#8b9dc3', formatter: '{value}%' },
      splitLine: { lineStyle: { color: '#1e2a3a' } }
    },
    series: [
      { name: 'CPU', type: 'line', smooth: true, data: [35, 38, 42, 48, 45, 40, 38] },
      { name: '内存', type: 'line', smooth: true, data: [55, 58, 56, 60, 58, 55, 54] },
      { name: 'GPU', type: 'line', smooth: true, data: [42, 45, 48, 52, 50, 46, 44] }
    ]
  }
  resourceChart.setOption(option)
}

const initDeviceStatusChart = () => {
  if (!deviceStatusChartRef.value) return
  deviceStatusChart = echarts.init(deviceStatusChartRef.value)
  const option = {
    tooltip: { trigger: 'item', confine: true },
    legend: { bottom: '5%', textStyle: { color: '#8b9dc3' } },
    series: [{
      type: 'pie',
      radius: ['40%', '70%'],
      label: { color: '#8b9dc3' },
      data: [
        { value: 235, name: '在线', itemStyle: { color: '#67c23a' } },
        { value: 25, name: '降级', itemStyle: { color: '#e6a23c' } },
        { value: 10, name: '离线', itemStyle: { color: '#f56c6c' } }
      ]
    }]
  }
  deviceStatusChart.setOption(option)
}

const getAlarmLevelType = (level) => {
  const types = { '严重': 'danger', '警告': 'warning', '提示': 'info' }
  return types[level] || 'info'
}

const handleConfirmAlarm = async (row) => {
  try {
    await confirmAlarmApi(row.id, 'admin')
    ElMessage.success('告警已确认')
    loadAlarmList()
  } catch (error) {
    console.error(error)
  }
}

const loadAlarmList = async () => {
  try {
    const res = await getAlarmList()
    alarmList.value = res.data || []
    stats.alarmCount = alarmList.value.length
  } catch (error) {
    console.error(error)
  }
}

onMounted(() => {
  stats.deviceTotal = 270
  stats.deviceOnline = 235
  stats.streamConnections = 42
  
  initResourceChart()
  initDeviceStatusChart()
  loadAlarmList()

  window.addEventListener('resize', onWindowResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onWindowResize)
  resourceChart?.dispose()
  deviceStatusChart?.dispose()
  resourceChart = null
  deviceStatusChart = null
})
</script>

<style scoped>
.dashboard {
  position: relative;
  z-index: 0;
  color: #c8d4e8;
}

.stat-row, .chart-row, .table-row {
  margin-bottom: 20px;
}

.stat-card {
  background: linear-gradient(135deg, #081424 0%, #040d18 100%);
  border-radius: 10px;
  padding: 20px;
  display: flex;
  align-items: center;
  gap: 16px;
  border: 1px solid rgba(0, 180, 224, 0.15);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.3);
  transition: all 0.3s;
}

.stat-card:hover {
  border-color: rgba(0, 180, 224, 0.3);
  box-shadow: 0 6px 20px rgba(0, 180, 224, 0.1);
}

.stat-icon {
  width: 56px;
  height: 56px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  color: #fff;
}

.stat-info {
  flex: 1;
}

.stat-value {
  font-size: 28px;
  font-weight: bold;
  color: #fff;
}

.stat-label {
  font-size: 13px;
  color: rgba(200, 212, 232, 0.6);
  margin-top: 4px;
}

.chart-card {
  background: rgba(8, 20, 36, 0.8);
  border: 1px solid rgba(0, 180, 224, 0.12);
  border-radius: 10px;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.25);
}

.chart-container {
  height: 280px;
}
</style>
