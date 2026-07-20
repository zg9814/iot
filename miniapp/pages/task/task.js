const api = require('../../utils/api')
const fmt = require('../../utils/format')

Page({
  data: {
    tabs: [
      { label: '全部', value: '' },
      { label: '待执行', value: 'pending' },
      { label: '执行中', value: 'executing' },
      { label: '待审批', value: 'executed' },
      { label: '已驳回', value: 'rejected' },
      { label: '已完成', value: 'completed' }
    ],
    status: '',
    page: 1,
    pageSize: 10,
    total: 0,
    tasks: [],
    hasMore: false,
    loading: false
  },

  onShow() {
    const preset = wx.getStorageSync('taskFilterStatus')
    if (preset !== undefined) {
      wx.removeStorageSync('taskFilterStatus')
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
    this.setData({ page: 1, tasks: [] })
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
      const data = await api.getTaskList({
        status: this.data.status,
        page: this.data.page,
        size: this.data.pageSize
      })
      const records = (data.records || []).map(item => ({
        ...item,
        statusText: fmt.statusText(item.status),
        statusClass: fmt.statusClass(item.status),
        typeText: fmt.taskTypeText(item.type),
        timeText: fmt.formatDateTime(item.createdAt)
      }))
      const tasks = this.data.page === 1 ? records : this.data.tasks.concat(records)
      const total = data.total || 0
      this.setData({
        tasks,
        total,
        hasMore: tasks.length < total
      })
    } catch {} finally {
      this.setData({ loading: false })
    }
  },

  openDetail(e) {
    const task = this.data.tasks[e.currentTarget.dataset.index]
    wx.navigateTo({ url: `/pages/task-detail/task-detail?id=${task.id}` })
  }
})
