import { defineStore } from 'pinia'
import { ref, computed } from 'vue'

/**
 * 融合拼接实时流会话：在「视频融合拼接」与「视频流分发」之间共享，
 * 避免路由切换时误判断流或清空可选方案。
 */
export const useFusionStreamStore = defineStore('fusionStream', () => {
  const activePlanId = ref(null)
  const activePlanName = ref('')
  const streamKey = ref('')
  const backendAlive = ref(false)
  const playlistReady = ref(false)

  const hasLiveStitch = computed(
    () => activePlanId.value != null && backendAlive.value && !!streamKey.value
  )

  function syncFromStatus(planId, planName, dto) {
    if (planId == null) return
    activePlanId.value = planId
    if (planName) activePlanName.value = planName
    if (dto?.streamKey) streamKey.value = String(dto.streamKey)
    playlistReady.value = !!dto?.running
    backendAlive.value = !!(dto?.running || dto?.streamKey)
  }

  function clear() {
    activePlanId.value = null
    activePlanName.value = ''
    streamKey.value = ''
    backendAlive.value = false
    playlistReady.value = false
  }

  return {
    activePlanId,
    activePlanName,
    streamKey,
    backendAlive,
    playlistReady,
    hasLiveStitch,
    syncFromStatus,
    clear
  }
})
