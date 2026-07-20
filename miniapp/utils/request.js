const { BASE_URL } = require('./config')

function getToken() {
  return wx.getStorageSync('token') || ''
}

function request(options) {
  const token = getToken()
  const header = Object.assign({
    'content-type': 'application/json'
  }, options.header || {})

  if (token) header.Authorization = `Bearer ${token}`

  return new Promise((resolve, reject) => {
    wx.request({
      url: `${BASE_URL}${options.url}`,
      method: options.method || 'GET',
      data: options.data || {},
      header,
      success(res) {
        const body = res.data || {}
        if (res.statusCode === 401 || body.code === 401) {
          wx.removeStorageSync('token')
          wx.removeStorageSync('user')
          wx.reLaunch({ url: '/pages/login/login' })
          reject(res)
          return
        }
        if (res.statusCode >= 400 || (body.code && body.code !== 200)) {
          wx.showToast({ title: body.msg || '请求失败', icon: 'none' })
          reject(res)
          return
        }
        resolve(body.data !== undefined ? body.data : body)
      },
      fail(err) {
        wx.showToast({ title: '网络异常', icon: 'none' })
        reject(err)
      }
    })
  })
}

function upload(url, filePath, formData, name) {
  const token = getToken()
  return new Promise((resolve, reject) => {
    wx.uploadFile({
      url: `${BASE_URL}${url}`,
      filePath,
      name: name || 'files',
      formData: formData || {},
      header: token ? { Authorization: `Bearer ${token}` } : {},
      success(res) {
        let body = {}
        try { body = JSON.parse(res.data || '{}') } catch { body = {} }
        if (res.statusCode >= 400 || (body.code && body.code !== 200)) {
          wx.showToast({ title: body.msg || '上传失败', icon: 'none' })
          reject(body)
          return
        }
        resolve(body.data)
      },
      fail(err) {
        wx.showToast({ title: '上传失败', icon: 'none' })
        reject(err)
      }
    })
  })
}

module.exports = {
  request,
  upload
}
