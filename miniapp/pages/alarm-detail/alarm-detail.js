const api = require('../../utils/api')

Page({
  data: {
    alarm: {},
    isAdmin: false,
    showHandleForm: false,
    remark: ''
  },

  onLoad() {
    const alarm = wx.getStorageSync('currentAlarm') || {}
    const user = wx.getStorageSync('user') || {}
    this.setData({ alarm, isAdmin: user.role === 'admin' })
  },

  onRemarkInput(e) {
    this.setData({ remark: e.detail.value })
  },

  toggleHandle() {
    this.setData({ showHandleForm: !this.data.showHandleForm })
  },

  openDevice() {
    wx.navigateTo({ url: `/pages/device-detail/device-detail?id=${this.data.alarm.deviceId}` })
  },

  async submitHandle() {
    if (!this.data.remark.trim()) {
      wx.showToast({ title: '请输入处理备注', icon: 'none' })
      return
    }
    try {
      await api.handleAlarm(this.data.alarm.id, { remark: this.data.remark })
      wx.showToast({ title: '已处理' })
      setTimeout(() => wx.navigateBack(), 600)
    } catch {}
  },

  resolve() {
    wx.showModal({
      title: '确认解决',
      content: '确定将该报警标记为已解决？',
      success: async (res) => {
        if (!res.confirm) return
        try {
          await api.resolveAlarm(this.data.alarm.id)
          wx.showToast({ title: '已解决' })
          setTimeout(() => wx.navigateBack(), 600)
        } catch {}
      }
    })
  },

  remove() {
    wx.showModal({
      title: '删除报警',
      content: '确定删除该报警记录？此操作不可恢复。',
      confirmColor: '#dc2626',
      success: async (res) => {
        if (!res.confirm) return
        try {
          await api.deleteAlarm(this.data.alarm.id)
          wx.showToast({ title: '已删除' })
          setTimeout(() => wx.navigateBack(), 600)
        } catch {}
      }
    })
  }
})
