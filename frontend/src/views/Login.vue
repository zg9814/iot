<template>
  <div class="login-container">
    <section class="login-brand">
      <img src="/logo.png" alt="运维管理平台" />
      <div>
        <span>环境监测运维</span>
        <h1>让站点运行状态<br />清楚、可控、可追溯</h1>
        <p>设备、数据、报警与运维任务统一管理</p>
      </div>
      <small>YUNWEI PLATFORM</small>
    </section>
    <div class="login-card">
      <div class="login-header">
        <span>运维管理平台</span>
        <h1>登录</h1>
        <p>请输入账户信息继续</p>
      </div>
      <el-form ref="formRef" :model="form" :rules="rules" class="login-form">
        <el-form-item prop="username">
          <el-input v-model="form.username" prefix-icon="User" placeholder="请输入用户名" size="large" />
        </el-form-item>
        <el-form-item prop="password">
          <el-input v-model="form.password" prefix-icon="Lock" type="password" placeholder="请输入密码" size="large" show-password @keyup.enter="handleLogin" />
        </el-form-item>
        <el-form-item prop="captchaCode">
          <div class="captcha-row">
            <el-input v-model="form.captchaCode" placeholder="验证码" size="large" maxlength="4" class="captcha-input" @keyup.enter="handleLogin" />
            <img :src="captchaImage" class="captcha-img" title="点击刷新验证码" @click="refreshCaptcha" />
          </div>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" size="large" :loading="loading" style="width: 100%" @click="handleLogin">
            登 录
          </el-button>
        </el-form-item>
      </el-form>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus/es/components/message/index.mjs'
import { login, getCaptcha } from '../api'
import { useAuth } from '../utils/auth'
import { clearAuthCheck } from '../router'

const router = useRouter()
const formRef = ref()
const loading = ref(false)
const { setUser } = useAuth()

const captchaKey = ref('')
const captchaImage = ref('')

const form = reactive({
  username: '',
  password: '',
  captchaCode: ''
})

const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
  captchaCode: [{ required: true, message: '请输入验证码', trigger: 'blur' }]
}

const refreshCaptcha = async () => {
  try {
    const res = await getCaptcha()
    captchaKey.value = res.data.captchaKey
    captchaImage.value = res.data.captchaImage
  } catch { /* ignore */ }
}

onMounted(() => {
  refreshCaptcha()
})

const handleLogin = async () => {
  await formRef.value.validate()
  loading.value = true
  try {
    const res = await login({
      username: form.username,
      password: form.password,
      captchaKey: captchaKey.value,
      captchaCode: form.captchaCode
    })
    setUser(res.data)
    if (res.data.token) localStorage.setItem('auth_token', res.data.token)
    clearAuthCheck()
    ElMessage.success('登录成功')
    router.push('/')
  } catch (e) {
    form.captchaCode = ''
    refreshCaptcha()
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-container {
  min-height: 100vh;
  display: grid;
  grid-template-columns: minmax(320px, 0.9fr) minmax(460px, 1.1fr);
  align-items: center;
  background: #eef1f2;
  padding: 32px;
}
.login-brand {
  min-height: calc(100vh - 64px);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 44px;
  background: #17252b;
  color: #fff;
}
.login-brand img {
  width: 180px;
  height: 48px;
  object-fit: contain;
}
.login-brand span {
  color: #9fb4ab;
  font-size: 13px;
}
.login-brand h1 {
  max-width: 520px;
  margin-top: 15px;
  font-size: 34px;
  line-height: 1.45;
  font-weight: 600;
}
.login-brand p {
  margin-top: 20px;
  color: #b7c4c9;
  font-size: 14px;
}
.login-brand small {
  color: #71878f;
  font-size: 10px;
  letter-spacing: 2px;
}
.login-card {
  width: 420px;
  justify-self: center;
  padding: 44px;
  background: #fff;
  border: 1px solid #dbe1e3;
  border-radius: 6px;
  box-shadow: 0 8px 28px rgba(32, 48, 54, 0.08);
}
.login-header {
  margin-bottom: 36px;
}
.login-header span {
  color: #2f7650;
  font-size: 12px;
  font-weight: 600;
}
.login-header h1 {
  margin: 8px 0 6px;
  color: #27353b;
  font-size: 26px;
  font-weight: 650;
}
.login-header p {
  color: #859196;
  font-size: 13px;
}
.login-form :deep(.el-input__wrapper) {
  border-radius: 5px;
}
.captcha-row {
  display: flex;
  gap: 12px;
  align-items: center;
}
.captcha-input {
  flex: 1;
}
.captcha-img {
  height: 40px;
  width: 120px;
  cursor: pointer;
  border-radius: 5px;
  border: 1px solid #dcdfe6;
}
@media (max-width: 860px) {
  .login-container { display: flex; justify-content: center; padding: 20px; }
  .login-brand { display: none; }
  .login-card { width: min(420px, 100%); padding: 32px 28px; }
}
</style>
