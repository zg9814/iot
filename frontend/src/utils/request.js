import axios from 'axios'
import { ElMessage } from 'element-plus/es/components/message/index.mjs'
import router from '../router'

const request = axios.create({
  baseURL: '/api',
  timeout: 30000,
  withCredentials: true
})

request.interceptors.request.use(config => {
  const token = localStorage.getItem('auth_token')
  if (token) {
    config.headers.Authorization = 'Bearer ' + token
  }
  return config
})

request.interceptors.response.use(
  response => {
    if (response.config.responseType === 'blob') {
      return response
    }
    const res = response.data
    if (res.code !== 200) {
      const silentAuthFailure = response.config.silentAuthFailure && res.code === 401
      if (!silentAuthFailure) {
        ElMessage.error(res.msg || '请求失败')
      }
      if (res.code === 401 && !silentAuthFailure) {
        router.push('/login')
      }
      return Promise.reject(new Error(res.msg))
    }
    return res
  },
  error => {
    const unauthorized = error.response?.status === 401
    const silentAuthFailure = error.config?.silentAuthFailure && unauthorized
    if (unauthorized) {
      localStorage.removeItem('auth_token')
      if (!silentAuthFailure && router.currentRoute.value.path !== '/login') {
        ElMessage.error('登录已过期，请重新登录')
        router.push('/login')
      } else if (!silentAuthFailure) {
        ElMessage.error(error.response?.data?.msg || '用户名或密码错误')
      }
      return Promise.reject(error)
    }
    // Blob error response — read JSON error from blob
    if (error.response?.data instanceof Blob) {
      error.response.data.text().then(text => {
        try {
          const msg = JSON.parse(text).msg
          if (msg) ElMessage.error(msg)
        } catch { ElMessage.error('请求失败') }
      })
      return Promise.reject(error)
    }
    ElMessage.error(error.message || '网络错误')
    return Promise.reject(error)
  }
)

export default request
