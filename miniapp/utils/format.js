function formatDateTime(value) {
  if (!value) return '-'
  return String(value).replace('T', ' ').slice(0, 19)
}

function statusText(status) {
  return {
    active: '活跃',
    handled: '已处理',
    resolved: '已解决',
    pending: '待执行',
    executing: '执行中',
    executed: '待审批',
    approved: '已通过',
    rejected: '已驳回',
    completed: '已完成'
  }[status] || status || '-'
}

function statusClass(status) {
  if (['active', 'rejected'].includes(status)) return 'danger'
  if (['handled', 'pending', 'executed', 'executing'].includes(status)) return 'warning'
  if (['resolved', 'approved', 'completed'].includes(status)) return 'success'
  return ''
}

function alarmTypeText(type) {
  return {
    upper: '超标',
    lower: '低于下限',
    offline: '掉线'
  }[type] || type || '-'
}

function taskTypeText(type) {
  return {
    repair: '报修',
    maintenance: '维保',
    maintenance_execution: '维保执行'
  }[type] || type || '-'
}

module.exports = {
  formatDateTime,
  statusText,
  statusClass,
  alarmTypeText,
  taskTypeText
}
