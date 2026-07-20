const api = require('../../utils/api')
const fmt = require('../../utils/format')

Page({
  data: {
    id: null,
    device: {},
    rows: []
  },

  onLoad(options) {
    this.setData({ id: options.id })
    this.loadData()
  },

  onPullDownRefresh() {
    this.loadData().finally(() => wx.stopPullDownRefresh())
  },

  async loadData() {
    await Promise.all([this.loadDevice(), this.loadLatestData()])
  },

  async loadDevice() {
    if (!this.data.id) return
    try {
      const device = await api.getDeviceById(this.data.id)
      this.setData({
        device: {
          ...device,
          lastOnlineText: fmt.formatDateTime(device.lastOnlineAt)
        }
      })
    } catch {}
  },

  async loadLatestData() {
    if (!this.data.id) return
    try {
      let data = await api.getDeviceDataByType(this.data.id, 'realtime')
      if (!data || data.length === 0) data = await api.getDeviceDataByType(this.data.id, 'minutely')
      this.setData({
        rows: (data || []).map(item => ({
          ...item,
          timeText: fmt.formatDateTime(item.dataTime),
          isAlarm: item.value != null && ((item.alarmUpper != null && item.value > item.alarmUpper) || (item.alarmLower != null && item.value < item.alarmLower))
        }))
      })
    } catch {}
  }
})
