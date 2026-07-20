const api = require('../../utils/api')
const fmt = require('../../utils/format')

Page({
  data: {
    user: {},
    roleText: '运维人员',
    today: '',
    deviceStats: {},
    taskStats: {},
    alarms: [],
    alarmCount: 0
  },

  onShow() {
    const token = wx.getStorageSync('token')
    if (!token) {
      wx.reLaunch({ url: '/pages/login/login' })
      return
    }
    const user = wx.getStorageSync('user') || {}
    this.setData({
      user,
      roleText: user.role === 'admin' ? '运维主管' : '运维人员',
      today: new Date().toLocaleDateString()
    })
    this.loadData()
  },

  onPullDownRefresh() {
    this.loadData().finally(() => wx.stopPullDownRefresh())
  },

  async loadData() {
    try {
      const data = await api.getDashboard()
      const alarms = (data.alarms || []).map(item => ({
        ...item,
        statusText: fmt.statusText(item.status),
        statusClass: fmt.statusClass(item.status),
        alarmTypeText: fmt.alarmTypeText(item.alarmType),
        timeText: fmt.formatDateTime(item.dataTime || item.createdAt)
      }))
      this.setData({
        deviceStats: data.deviceStats || {},
        taskStats: data.taskStats || {},
        alarms,
        alarmCount: alarms.length
      })
    } catch {}
  },

  goAlarm() {
    wx.switchTab({ url: '/pages/alarm/alarm' })
  },

  goAlarmActive() {
    wx.setStorageSync('alarmFilterStatus', 'active')
    wx.switchTab({ url: '/pages/alarm/alarm' })
  },

  goTaskPending() {
    wx.setStorageSync('taskFilterStatus', 'pending')
    wx.switchTab({ url: '/pages/task/task' })
  },

  goTaskApproval() {
    wx.setStorageSync('taskFilterStatus', 'executed')
    wx.switchTab({ url: '/pages/task/task' })
  },

  openAlarm(e) {
    const id = e.currentTarget.dataset.id
    const alarm = this.data.alarms.find(item => String(item.id) === String(id))
    if (alarm) wx.setStorageSync('currentAlarm', alarm)
    wx.navigateTo({ url: `/pages/alarm-detail/alarm-detail?id=${id}` })
  }
})
