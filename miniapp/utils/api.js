const { request, upload } = require('./request')

module.exports = {
  getCaptcha: () => request({ url: '/auth/captcha' }),
  login: (data) => request({ url: '/auth/login', method: 'POST', data }),
  me: () => request({ url: '/auth/me' }),
  logout: () => request({ url: '/auth/logout', method: 'POST' }),

  getDashboard: () => request({ url: '/dashboard' }),
  getAlarmList: (data) => request({ url: '/alarm/list', data }),
  handleAlarm: (id, data) => request({ url: `/alarm/${id}/handle`, method: 'POST', data }),
  resolveAlarm: (id) => request({ url: `/alarm/${id}/resolve`, method: 'POST' }),
  deleteAlarm: (id) => request({ url: `/alarm/${id}`, method: 'DELETE' }),

  getTaskList: (data) => request({ url: '/task/list', data }),
  getTaskById: (id) => request({ url: `/task/${id}` }),
  approveTask: (id, data) => request({ url: `/task/${id}/approve`, method: 'POST', data }),
  executeTask: (id, content) => request({
    url: `/task/${id}/execute`,
    method: 'POST',
    data: { content },
    header: { 'content-type': 'application/x-www-form-urlencoded' }
  }),
  resubmitTask: (id, content) => request({
    url: `/task/${id}/resubmit`,
    method: 'POST',
    data: { content },
    header: { 'content-type': 'application/x-www-form-urlencoded' }
  }),
  completeTask: (id) => request({ url: `/task/${id}/complete`, method: 'POST' }),
  getTaskApprovals: (id) => request({ url: `/task/${id}/approvals` }),
  getTaskExecutions: (id) => request({ url: `/task/${id}/executions` }),
  getTaskAttachments: (id) => request({ url: `/task/${id}/attachments` }),
  executeTaskWithFile: (id, content, filePath) => upload(`/task/${id}/execute`, filePath, { content }, 'files'),
  resubmitTaskWithFile: (id, content, filePath) => upload(`/task/${id}/resubmit`, filePath, { content }, 'files'),
  uploadTaskFile: (id, filePath) => upload(`/task/${id}/upload`, filePath, {}, 'file'),

  getDeviceById: (id) => request({ url: `/device/${id}` }),
  getDeviceDataByType: (id, type) => request({ url: `/device/${id}/data/${type}` }),
  getDeviceTrend: (id, data) => request({ url: `/device/${id}/trend`, data })
}
