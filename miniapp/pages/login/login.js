const api = require('../../utils/api')

Page({
  data: {
    loading: false,
    captchaImage: '',
    form: {
      username: '',
      password: '',
      captchaKey: '',
      captchaCode: ''
    }
  },

  onLoad() {
    if (wx.getStorageSync('token')) {
      wx.switchTab({ url: '/pages/home/home' })
      return
    }
    this.loadCaptcha()
  },

  onInput(e) {
    const field = e.currentTarget.dataset.field
    this.setData({ [`form.${field}`]: e.detail.value })
  },

  async loadCaptcha() {
    try {
      const data = await api.getCaptcha()
      this.setData({
        captchaImage: data.captchaImage,
        'form.captchaKey': data.captchaKey,
        'form.captchaCode': ''
      })
    } catch {}
  },

  async submit() {
    const { username, password, captchaCode } = this.data.form
    if (!username || !password || !captchaCode) {
      wx.showToast({ title: '请填写完整登录信息', icon: 'none' })
      return
    }

    this.setData({ loading: true })
    try {
      const data = await api.login(this.data.form)
      wx.setStorageSync('token', data.token)
      wx.setStorageSync('user', {
        userId: data.userId,
        username: data.username,
        realName: data.realName,
        role: data.role
      })
      getApp().globalData.user = wx.getStorageSync('user')
      wx.switchTab({ url: '/pages/home/home' })
    } catch {
      this.loadCaptcha()
    } finally {
      this.setData({ loading: false })
    }
  }
})
