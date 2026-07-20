const api = require('../../utils/api')
const fmt = require('../../utils/format')

Page({
  data: {
    tabs: [
      { label: '全部', value: '' },
      { label: '活跃', value: 'active' },
      { label: '已处理', value: 'handled' },
      { label: '已解决', value: 'resolved' }
    ],
    status: '',
    page: 1,
    pageSize: 10,
    total: 0,
    alarms: [],
    hasMore: false,
    loading: false
  },

  onShow() {
    const preset = wx.getStorageSync('alarmFilterStatus')
    if (preset !== undefined) {
      wx.removeStorageSync('alarmFilterStatus')
      this.setData({ status: preset || '' })
    }
    this.reload()
  },

  onPullDownRefresh() {
    this.reload().finally(() => wx.stopPullDownRefresh())
  },

  changeStatus(e) {
    this.setData({ status: e.currentTarget.dataset.value })
    this.reload()
  },

  reload() {
    this.setData({ page: 1, alarms: [] })
    return this.loadList()
  },

  loadMore() {
    if (!this.data.hasMore || this.data.loading) return
    this.setData({ page: this.data.page + 1 })
    this.loadList()
  },

  async loadList() {
    this.setData({ loading: true })
    try {
      const data = await api.getAlarmList({
        status: this.data.status,
        page: this.data.page,
        size: this.data.pageSize
      })
      const records = (data.records || []).map(item => ({
        ...item,
        statusText: fmt.statusText(item.status),
        statusClass: fmt.statusClass(item.status),
        alarmTypeText: fmt.alarmTypeText(item.alarmType),
        timeText: fmt.formatDateTime(item.dataTime || item.createdAt)
      }))
      const alarms = this.data.page === 1 ? records : this.data.alarms.concat(records)
      const total = data.total || 0
      this.setData({
        alarms,
        total,
        hasMore: alarms.length < total
      })
    } catch {} finally {
      this.setData({ loading: false })
    }
  },

  openDetail(e) {
    const alarm = this.data.alarms[e.currentTarget.dataset.index]
    wx.setStorageSync('currentAlarm', alarm)
    wx.navigateTo({ url: `/pages/alarm-detail/alarm-detail?id=${alarm.id}` })
  }
})
