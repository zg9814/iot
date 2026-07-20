import { ref } from 'vue'
import { ElMessage } from 'element-plus/es/components/message/index.mjs'
import { exportDaily, exportWeekly, exportMonthly } from '../api'

export function useExport() {
  const exportDevice = ref(null)

  const downloadBlob = (res, defaultName) => {
    const blob = new Blob([res.data], {
      type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
    })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    const disposition = res.headers?.['content-disposition']
    if (disposition) {
      const match = disposition.match(/filename\*?=(?:UTF-8'')?(.+)/i)
      if (match) a.download = decodeURIComponent(match[1].replace(/"/g, ''))
    }
    if (!a.download) a.download = defaultName
    a.click()
    URL.revokeObjectURL(url)
  }

  const doExport = async (fn, name) => {
    try {
      const params = {}
      if (exportDevice.value) params.deviceId = exportDevice.value
      const res = await fn(params)
      downloadBlob(res, name)
      ElMessage.success(`${name}导出成功`)
    } catch (e) { ElMessage.error('导出失败') }
  }

  const doExportDaily = () => doExport(exportDaily, '日报.xlsx')
  const doExportWeekly = () => doExport(exportWeekly, '周报.xlsx')
  const doExportMonthly = () => doExport(exportMonthly, '月报.xlsx')

  return { exportDevice, doExportDaily, doExportWeekly, doExportMonthly }
}
