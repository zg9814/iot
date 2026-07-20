import { ref, onUnmounted } from 'vue'
import { getDeviceData, getDeviceDataByType } from '../api'
import { addListener, removeListener } from '../utils/websocket'

export function useRealtime() {
  const selectedDevice = ref(null)
  const dataType = ref('realtime')
  const realtimeData = ref([])
  const loading = ref(false)
  const lastRefresh = ref('')

  let refreshTimer = null
  let websocketRefreshTimer = null
  let loadingPromise = null
  let pendingRefresh = false

  const flagType = (flag) => ({ N: 'success', I: 'warning', D: 'danger', C: 'warning', M: 'info', T: 'danger', Td: 'danger' }[flag] || 'info')
  const flagText = (flag) => ({ N: '正常', I: '统计无效', D: '故障', C: '校准', M: '维护', T: '超量程', Td: '工况故障' }[flag] || flag || '-')

  const isAlarm = (row) => {
    if (row.value == null) return false
    if (row.alarmUpper != null && row.value > row.alarmUpper) return true
    if (row.alarmLower != null && row.value < row.alarmLower) return true
    return false
  }

  const loadRealtimeData = async () => {
    if (loadingPromise) {
      pendingRefresh = true
      return loadingPromise
    }

    if (!selectedDevice.value) { realtimeData.value = []; return }

    loadingPromise = (async () => {
      loading.value = true
      let data = []
      if (dataType.value === 'realtime') {
        const res = await getDeviceData(selectedDevice.value)
        data = res.data || []
      } else {
        const res = await getDeviceDataByType(selectedDevice.value, dataType.value)
        data = res.data || []
      }
      realtimeData.value = data
      lastRefresh.value = new Date().toLocaleTimeString()
    })()

    try {
      await loadingPromise
    } catch (e) {
      console.error(e)
    } finally {
      loading.value = false
      loadingPromise = null
      if (pendingRefresh) {
        pendingRefresh = false
        loadRealtimeData()
      }
    }
  }

  const startAutoRefresh = () => {
    stopAutoRefresh()
    refreshTimer = setInterval(() => {
      if (selectedDevice.value) loadRealtimeData()
    }, 30000)
  }

  const stopAutoRefresh = () => {
    if (refreshTimer) { clearInterval(refreshTimer); refreshTimer = null }
  }

  const scheduleRealtimeRefresh = () => {
    if (loadingPromise) {
      pendingRefresh = true
      return
    }
    if (websocketRefreshTimer) return
    loadRealtimeData()
    websocketRefreshTimer = setTimeout(() => {
      websocketRefreshTimer = null
    }, 1000)
  }

  const onWebSocketData = (data) => {
    if (selectedDevice.value && data.deviceId === selectedDevice.value) {
      scheduleRealtimeRefresh()
    }
  }

  const setupWebSocket = () => addListener('data', onWebSocketData)
  const teardownWebSocket = () => removeListener('data', onWebSocketData)

  onUnmounted(() => {
    stopAutoRefresh()
    if (websocketRefreshTimer) {
      clearTimeout(websocketRefreshTimer)
      websocketRefreshTimer = null
    }
    teardownWebSocket()
  })

  return {
    selectedDevice, dataType, realtimeData, loading, lastRefresh,
    flagType, flagText, isAlarm,
    loadRealtimeData, startAutoRefresh, stopAutoRefresh,
    setupWebSocket, teardownWebSocket
  }
}
