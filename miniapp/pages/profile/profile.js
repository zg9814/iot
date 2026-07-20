const api = require('../../utils/api')

Page({
  data: {
    user: {},
    roleText: '运维人员',
    initial: '运'
  },

  onShow() {
    this.loadLocalUser()
  },

  loadLocalUser() {
    const user = wx.getStorageSync('user') || {}
    this.setData({
      user,
      roleText: user.role === 'admin' ? '运维主管' : '运维人员',
      initial: (user.realName || user.username || '运').slice(0, 1)
    })
  },

  async refreshUser() {
    try {
      const user = await api.me()
      wx.setStorageSync('user', user)
      getApp().globalData.user = user
      this.loadLocalUser()
      wx.showToast({ title: '已刷新' })
    } catch {}
  },

  clearCache() {
    wx.removeStorageSync('currentAlarm')
    wx.showToast({ title: '已清理' })
  },

  logout() {
    wx.showModal({
      title: '退出登录',
      content: '确定退出当前账号？',
      success: async (res) => {
        if (!res.confirm) return
        try { await api.logout() } catch {}
        wx.removeStorageSync('token')
        wx.removeStorageSync('user')
        getApp().globalData.user = null
        wx.reLaunch({ url: '/pages/login/login' })
      }
    })
  }
})
