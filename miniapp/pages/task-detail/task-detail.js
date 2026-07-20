const api = require('../../utils/api')
const fmt = require('../../utils/format')

Page({
  data: {
    id: null,
    task: {},
    approvals: [],
    executions: [],
    isAdmin: false,
    canExecute: false,
    canResubmit: false,
    canApprove: false,
    canComplete: false,
    showActionForm: false,
    actionMode: 'execute',
    actionContent: '',
    images: [],
    submitting: false
  },

  onLoad(options) {
    const user = wx.getStorageSync('user') || {}
    this.setData({ id: options.id, isAdmin: user.role === 'admin' })
    this.loadData()
  },

  async loadData() {
    try {
      const [task, approvals, executions] = await Promise.all([
        api.getTaskById(this.data.id),
        api.getTaskApprovals(this.data.id).catch(() => []),
        api.getTaskExecutions(this.data.id).catch(() => [])
      ])
      const viewTask = {
        ...task,
        statusText: fmt.statusText(task.status),
        statusClass: fmt.statusClass(task.status),
        typeText: fmt.taskTypeText(task.type),
        timeText: fmt.formatDateTime(task.createdAt)
      }
      this.setData({
        task: viewTask,
        approvals: (approvals || []).map(item => ({
          ...item,
          actionText: item.action === 'approved' ? '通过' : '驳回',
          timeText: fmt.formatDateTime(item.createdAt)
        })),
        executions: (executions || []).map(item => ({
          ...item,
          timeText: fmt.formatDateTime(item.createdAt)
        }))
      })
      this.refreshActions()
    } catch {}
  },

  refreshActions() {
    const { task, isAdmin } = this.data
    this.setData({
      canExecute: (task.type === 'maintenance_execution' && ['pending', 'executed'].includes(task.status)) || (task.type === 'repair' && task.status === 'approved'),
      canResubmit: task.type === 'maintenance_execution' && task.status === 'rejected' && !isAdmin,
      canApprove: isAdmin && ((task.type === 'maintenance_execution' && task.status === 'executed') || (task.type === 'repair' && task.status === 'pending')),
      canComplete: isAdmin && task.type === 'repair' && task.status === 'executing'
    })
  },

  onContentInput(e) {
    this.setData({ actionContent: e.detail.value })
  },

  showExecute() {
    this.setData({ showActionForm: true, actionMode: 'execute', actionContent: '', images: [] })
  },

  showResubmit() {
    this.setData({ showActionForm: true, actionMode: 'resubmit', actionContent: '', images: [] })
  },

  chooseImages() {
    wx.chooseMedia({
      count: 6,
      mediaType: ['image'],
      sourceType: ['album', 'camera'],
      success: (res) => {
        this.setData({ images: res.tempFiles.map(file => file.tempFilePath) })
      }
    })
  },

  async submitAction() {
    const content = this.data.actionContent.trim()
    if (!content) {
      wx.showToast({ title: '请输入内容', icon: 'none' })
      return
    }
    this.setData({ submitting: true })
    try {
      const { id, images, actionMode } = this.data
      if (images.length > 0) {
        if (actionMode === 'resubmit') {
          await api.resubmitTaskWithFile(id, content, images[0])
        } else {
          await api.executeTaskWithFile(id, content, images[0])
        }
        for (let i = 1; i < images.length; i++) {
          await api.uploadTaskFile(id, images[i])
        }
      } else if (actionMode === 'resubmit') {
        await api.resubmitTask(id, content)
      } else {
        await api.executeTask(id, content)
      }
      wx.showToast({ title: '已提交' })
      this.setData({ showActionForm: false, actionContent: '', images: [] })
      this.loadData()
    } catch {} finally {
      this.setData({ submitting: false })
    }
  },

  approvePass() {
    this.submitApprove('approved')
  },

  approveReject() {
    wx.showModal({
      title: '驳回任务',
      editable: true,
      placeholderText: '请输入驳回原因',
      confirmColor: '#dc2626',
      success: (res) => {
        if (res.confirm) this.submitApprove('rejected', res.content || '')
      }
    })
  },

  async submitApprove(action, reason) {
    try {
      await api.approveTask(this.data.id, { action, reason: reason || '' })
      wx.showToast({ title: action === 'approved' ? '已通过' : '已驳回' })
      this.loadData()
    } catch {}
  },

  complete() {
    wx.showModal({
      title: '完成任务',
      content: '确定将该任务标记为完成？',
      success: async (res) => {
        if (!res.confirm) return
        try {
          await api.completeTask(this.data.id)
          wx.showToast({ title: '已完成' })
          this.loadData()
        } catch {}
      }
    })
  }
})
