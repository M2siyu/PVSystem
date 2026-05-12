<template>
  <div class="fusion-coordinate-log">
    <el-alert
      v-if="!isAdmin"
      title="本页仅系统管理员可查看融合点坐标 API 调用日志"
      type="warning"
      show-icon
      :closable="false"
      class="mb-16"
    />

    <el-card>
      <template #header>
        <div class="card-header">
          <div>
            <span>融合点坐标 API 调用日志</span>
            <span class="sub-hint">（RX-FR2.4：外部系统回调追溯；Token 已脱敏）</span>
          </div>
          <el-button type="primary" :disabled="!isAdmin" :loading="loading" @click="loadLogs">
            <el-icon><Refresh /></el-icon>
            刷新
          </el-button>
        </div>
      </template>

      <el-table :data="tableData" stripe v-loading="loading" style="width: 100%">
        <el-table-column prop="callTime" label="调用时间" width="168" />
        <el-table-column prop="callerSystemId" label="调用方标识" width="160" show-overflow-tooltip />
        <el-table-column prop="tokenMasked" label="Token(脱敏)" min-width="140" show-overflow-tooltip />
        <el-table-column prop="configId" label="config_id" width="100" />
        <el-table-column label="结果" width="88">
          <template #default="{ row }">
            <el-tag :type="row.success ? 'success' : 'danger'" size="small">
              {{ row.success ? '成功' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="httpStatus" label="HTTP" width="72" />
        <el-table-column prop="durationMs" label="耗时(ms)" width="96" />
        <el-table-column prop="errorMessage" label="备注/错误" min-width="160" show-overflow-tooltip />
      </el-table>

      <div class="pager">
        <el-pagination
          background
          layout="total, prev, pager, next"
          :total="total"
          :page-size="pageSize"
          :current-page="page + 1"
          @current-change="onPageChange"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { useAppStore } from '@/store'
import { getFusionCoordinateCallLogs } from '@/api/fusionCoordinate'

const appStore = useAppStore()
const isAdmin = computed(() => appStore.userInfo?.role === 'admin')

const loading = ref(false)
const tableData = ref([])
const total = ref(0)
const page = ref(0)
const pageSize = ref(20)

const loadLogs = async () => {
  if (!isAdmin.value) return
  loading.value = true
  try {
    const res = await getFusionCoordinateCallLogs({ page: page.value, size: pageSize.value })
    const data = res.data
    tableData.value = data?.content || []
    total.value = data?.totalElements ?? 0
  } finally {
    loading.value = false
  }
}

const onPageChange = (p) => {
  page.value = p - 1
  loadLogs()
}

onMounted(() => {
  loadLogs()
})
</script>

<style scoped>
.mb-16 {
  margin-bottom: 16px;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}

.sub-hint {
  margin-left: 8px;
  font-size: 12px;
  color: #909399;
  font-weight: normal;
}

.pager {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>
