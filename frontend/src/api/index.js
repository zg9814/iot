import request from '../utils/request'

// Auth
export const login = (data) => request.post('/auth/login', data)
export const register = (data) => request.post('/auth/register', data)
export const me = () => request.get('/auth/me', { silentAuthFailure: true })
export const logout = () => request.post('/auth/logout')
export const getCaptcha = () => request.get('/auth/captcha')

// Dashboard
export const getDashboard = () => request.get('/dashboard')

// Materials and inventory
export const getMaterialList = (params) => request.get('/material/list', { params })
export const getMaterialSummary = () => request.get('/material/summary')
export const createMaterial = (data) => request.post('/material', data)
export const updateMaterial = (id, data) => request.put(`/material/${id}`, data)
export const disableMaterial = (id) => request.delete(`/material/${id}`)
export const transactMaterial = (id, data) => request.post(`/material/${id}/transaction`, data)
export const getMaterialTransactions = (id) => request.get(`/material/${id}/transactions`)

// Quality control
export const getQcPlans = (params) => request.get('/qc/plans', { params })
export const getQcDue = (params) => request.get('/qc/due', { params })
export const getQcRecords = (params) => request.get('/qc/records', { params })
export const getQcRecord = (id) => request.get(`/qc/record/${id}`)
export const createQcRecord = (data) => request.post('/qc/record', data)
export const createQcTask = (id, data = {}) => request.post(`/qc/record/${id}/task`, data)

// Operational ledgers
export const getLedgerSummary = () => request.get('/ledger/summary')
export const getBackupRecords = (params) => request.get('/ledger/backup', { params })
export const createBackupRecord = (data) => request.post('/ledger/backup', data)
export const verifyBackupRecord = (id, data) => request.post(`/ledger/backup/${id}/verify`, data)
export const getAccessLogs = (params) => request.get('/ledger/access', { params })
export const createAccessLog = (data) => request.post('/ledger/access', data)
export const checkoutAccessLog = (id, data = {}) => request.post(`/ledger/access/${id}/checkout`, data)
export const getParameterLogs = (params) => request.get('/ledger/parameter', { params })
export const createParameterLog = (data) => request.post('/ledger/parameter', data)
export const reviewParameterLog = (id, action, remark) => request.post(`/ledger/parameter/${id}/review`, { action, remark })
export const applyParameterLog = (id) => request.post(`/ledger/parameter/${id}/apply`)
export const verifyParameterLog = (id, qcRecordId) => request.post(`/ledger/parameter/${id}/verify`, { qcRecordId })
export const getOperationEvents = (params) => request.get('/ledger/operation', { params })
export const createOperationEvent = (data) => request.post('/ledger/operation', data)
export const reviewOperationEvent = (id, action, remark) => request.post(`/ledger/operation/${id}/review`, { action, remark })
export const startOperationEvent = (id, actualStart) => request.post(`/ledger/operation/${id}/start`, { actualStart })
export const recoverOperationEvent = (id, data) => request.post(`/ledger/operation/${id}/recover`, data)
export const fileOperationEvent = (id, data) => request.post(`/ledger/operation/${id}/filing`, data)
export const getSupplementaryMonitoring = (id) => request.get(`/ledger/operation/${id}/supplementary`)
export const getSupplementaryFactors = (id) => request.get(`/ledger/operation/${id}/supplementary/factors`)
export const uploadSupplementaryMonitoring = (id, data, file) => {
  const form = new FormData()
  form.append('data', JSON.stringify(data))
  form.append('file', file)
  return request.post(`/ledger/operation/${id}/supplementary`, form, { headers: { 'Content-Type': 'multipart/form-data' } })
}
export const reviewSupplementaryMonitoring = (id, action, remark) => request.post(`/ledger/operation/supplementary/${id}/review`, { action, remark })
export const downloadSupplementaryMonitoring = (id) => request.get(`/ledger/operation/supplementary/${id}/download`, { responseType: 'blob' })
export const getWasteLogs = (params) => request.get('/ledger/waste', { params })
export const createWasteLog = (data) => request.post('/ledger/waste', data)
export const getWasteInventory = (params) => request.get('/ledger/waste/inventory', { params })
export const setWasteCapacity = (id, capacity) => request.post(`/ledger/waste/inventory/${id}/capacity`, { capacity })

// Device
export const getDeviceList = (params) => request.get('/device/list', { params })
export const getDeviceAll = () => request.get('/device/all')
export const getDeviceById = (id) => request.get(`/device/${id}`)
export const createDevice = (data) => request.post('/device', data)
export const updateDevice = (id, data) => request.put(`/device/${id}`, data)
export const deleteDevice = (id) => request.delete(`/device/${id}`)
export const getDeviceMapData = () => request.get('/device/map')
export const getDeviceData = (id) => request.get(`/device/${id}/data`)
export const getDeviceFactors = (id) => request.get(`/device/${id}/factors`)
export const saveDeviceFactors = (id, factors) => request.post(`/device/${id}/factors`, factors)
export const getDeviceCertificates = (params) => request.get('/device/certificates', { params })
export const getDeviceCertificateSummary = () => request.get('/device/certificates/summary')
export const uploadDeviceCertificate = (id, data, file) => {
  const form = new FormData()
  Object.entries(data).forEach(([key, value]) => {
    if (value !== null && value !== undefined && value !== '') form.append(key, value)
  })
  form.append('file', file)
  return request.post(`/device/${id}/certificate`, form, { headers: { 'Content-Type': 'multipart/form-data' } })
}
export const invalidateDeviceCertificate = (id, reason) => request.post(`/device/certificate/${id}/invalidate`, { reason })
export const downloadDeviceCertificate = (id) => request.get(`/device/certificate/${id}/download`, { responseType: 'blob' })
export const getDeviceDataByType = (id, dataType) => request.get(`/device/${id}/data/${dataType}`)
export const getDeviceQuality = (id, params) => request.get(`/device/${id}/quality`, { params })
export const getDeviceTrend = (id, params) => request.get(`/device/${id}/trend`, { params })
export const getDeviceHistory = (id, params) => request.get(`/device/${id}/history`, { params })
export const reviewDeviceData = (id, data) => request.post(`/device/data/${id}/review`, data)
export const getDeviceDataReviews = (id) => request.get(`/device/data/${id}/reviews`)
export const getWaterQualityAssessment = (id) => request.get(`/device/${id}/water-quality`)
export const getAirQualityIndex = (id, params = {}) => request.get(`/device/${id}/air-quality-index`, { params })

// Monitoring standards
export const getStandardProfiles = (params) => request.get('/standard/profiles', { params })
export const getStandardRules = (profileCode) => request.get('/standard/rules', { params: { profileCode } })

// Station
export const getStationList = (params) => request.get('/station/list', { params })
export const getStationAll = () => request.get('/station/all')
export const getStationById = (id) => request.get(`/station/${id}`)
export const createStation = (data) => request.post('/station', data)
export const updateStation = (id, data) => request.put(`/station/${id}`, data)
export const deleteStation = (id) => request.delete(`/station/${id}`)

// Factor
export const getFactorList = (params) => request.get('/factor/list', { params })
export const getFactorAll = () => request.get('/factor/all')
export const getFactorByType = (type) => request.get(`/factor/type/${type}`)
export const createFactor = (data) => request.post('/factor', data)
export const updateFactor = (id, data) => request.put(`/factor/${id}`, data)
export const deleteFactor = (id) => request.delete(`/factor/${id}`)

// Alarm
export const getAlarmList = (params) => request.get('/alarm/list', { params })
export const getAlarmLatest = () => request.get('/alarm/latest')
export const getAlarmStats = () => request.get('/alarm/stats')
export const handleAlarm = (id, data) => request.post(`/alarm/${id}/handle`, data)
export const resolveAlarm = (id) => request.post(`/alarm/${id}/resolve`)
export const createAlarmTask = (id, data = {}) => request.post(`/alarm/${id}/task`, data)
export const deleteAlarm = (id) => request.delete(`/alarm/${id}`)
export const getAlarmRuleList = (params) => request.get('/alarm/rule/list', { params })
export const createAlarmRule = (data) => request.post('/alarm/rule', data)
export const updateAlarmRule = (id, data) => request.put(`/alarm/rule/${id}`, data)
export const deleteAlarmRule = (id) => request.delete(`/alarm/rule/${id}`)

// Task
export const getTaskList = (params) => request.get('/task/list', { params })
export const getTaskDue = (params) => request.get('/task/due', { params })
export const getTaskById = (id) => request.get(`/task/${id}`)
export const getTaskInspectionTemplate = (id) => request.get(`/task/${id}/inspection-template`)
export const createTask = (data) => request.post('/task', data)
export const updateTask = (id, data) => request.put(`/task/${id}`, data)
export const approveTask = (id, data) => request.post(`/task/${id}/approve`, data)
export const executeTask = (id, data, files) => {
  const fd = new FormData()
  Object.entries(data || {}).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') fd.append(key, value)
  })
  if (files?.length) files.forEach(f => fd.append('files', f))
  return request.post(`/task/${id}/execute`, fd)
}
export const createQualityTask = (data) => request.post('/task/from-quality', data)
export const resubmitTask = (id, content, files) => {
  const fd = new FormData()
  fd.append('content', content)
  if (files?.length) files.forEach(f => fd.append('files', f))
  return request.post(`/task/${id}/resubmit`, fd)
}
export const completeTask = (id) => request.post(`/task/${id}/complete`)
export const deleteTask = (id) => request.delete(`/task/${id}`)
export const getTaskSummary = (id) => request.get(`/task/${id}/summary`)
export const getTaskApprovals = (id) => request.get(`/task/${id}/approvals`)
export const getTaskExecutions = (id) => request.get(`/task/${id}/executions`)
export const getTaskAttachments = (id) => request.get(`/task/${id}/attachments`)
export const uploadTaskFile = (id, file) => {
  const fd = new FormData()
  fd.append('file', file)
  return request.post(`/task/${id}/upload`, fd)
}
export const exportTask = (id) => request.get(`/task/${id}/export`, { responseType: 'blob' })
export const exportSubTask = (id) => request.get(`/task/${id}/export-single`, { responseType: 'blob' })
export const exportBatch = (ids) => request.post('/task/export-batch', ids, { responseType: 'blob' })

// Project
export const getProjectList = (params) => request.get('/project/list', { params })
export const getProjectById = (id) => request.get(`/project/${id}`)
export const createProject = (data) => request.post('/project', data)
export const updateProject = (id, data) => request.put(`/project/${id}`, data)
export const deleteProject = (id) => request.delete(`/project/${id}`)

// Member
export const getMemberList = (params) => request.get('/member/list', { params })
export const getMemberAll = () => request.get('/member/all')
export const createMember = (data) => request.post('/member', data)
export const updateMember = (id, data) => request.put(`/member/${id}`, data)
export const deleteMember = (id) => request.delete(`/member/${id}`)

// Export
export const exportDaily = (params) => request.get('/export/daily', { params, responseType: 'blob' })
export const exportWeekly = (params) => request.get('/export/weekly', { params, responseType: 'blob' })
export const exportMonthly = (params) => request.get('/export/monthly', { params, responseType: 'blob' })
