import { ref } from 'vue'
import { ElMessage } from 'element-plus/es/components/message/index.mjs'
import { getDeviceHistory } from '../api'
import { formatLocalDateTimeForApi } from '../utils/format'

export function useHistory() {
  const historyDevice = ref(null)
  const historyFactor = ref(null)
  const historyDataType = ref('realtime')
  const historyReviewStatus = ref('')
  const historyTimeRange = ref([])
  const historyData = ref([])
  const historyTotal = ref(0)
  const historyPage = ref(1)
  const historyPageSize = ref(20)
  const historyLoading = ref(false)

  const loadHistoryData = async () => {
    if (!historyDevice.value) return
    historyLoading.value = true
    try {
      const params = {
        factorCode: historyFactor.value,
        dataType: historyDataType.value,
        reviewStatus: historyReviewStatus.value,
        page: historyPage.value,
        size: historyPageSize.value
      }
      if (historyTimeRange.value?.length === 2) {
        params.startTime = formatLocalDateTimeForApi(historyTimeRange.value[0])
        params.endTime = formatLocalDateTimeForApi(historyTimeRange.value[1])
      }
      const res = await getDeviceHistory(historyDevice.value, params)
      historyData.value = res.data?.records || []
      historyTotal.value = res.data?.total || 0
    } catch (e) { console.error(e) } finally { historyLoading.value = false }
  }

  const handlePageChange = (p) => {
    historyPage.value = p
    loadHistoryData()
  }

  const exportCSV = (opts = {}) => {
    if (!historyData.value.length) { ElMessage.warning('无数据可导出'); return }
    const { stationName = '', unit = '' } = opts
    const headerUnit = unit ? `数值 (${unit})` : '数值'
    const derived = ['rolling_8h', 'daily_eval'].includes(historyDataType.value)
    const headers = derived
      ? ['站点名称', '因子编码', '原始值', headerUnit, '设备标志', '审核状态', '审核原因', '有效样本数', '窗口开始', '窗口结束', '统计依据', '数据时间']
      : ['站点名称', '因子编码', '原始值', headerUnit, '设备标志', '审核状态', '审核原因', '数据时间']
    const rows = historyData.value.map(d => derived
      ? [stationName, d.factorCode, d.originalValue, d.value, d.flag, d.reviewStatus, d.reviewReason, d.sampleCount, d.windowStart, d.windowEnd, d.calculationBasis, d.dataTime]
      : [stationName, d.factorCode, d.originalValue, d.value, d.flag, d.reviewStatus, d.reviewReason, d.dataTime])
    const csv = [headers.join(','), ...rows.map(r => r.join(','))].join('\n')
    const blob = new Blob(['﻿' + csv], { type: 'text/csv;charset=utf-8;' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `history_${new Date().toISOString().slice(0, 10)}.csv`
    a.click()
    URL.revokeObjectURL(url)
  }

  return {
    historyDevice, historyFactor, historyDataType, historyReviewStatus, historyTimeRange,
    historyData, historyTotal, historyPage, historyPageSize, historyLoading,
    loadHistoryData, handlePageChange, exportCSV
  }
}
