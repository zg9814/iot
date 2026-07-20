<template>
  <div class="app-shell" :class="{ 'sidebar-collapsed': sidebarCollapsed, 'mobile-nav-open': mobileNavOpen }">
    <div class="mobile-overlay" @click="mobileNavOpen = false" />

    <aside class="sidebar">
      <div class="brand">
        <img src="/logo.png" class="brand-logo" alt="运维管理平台" />
        <span class="brand-mark">运</span>
        <span class="brand-name">运维管理平台</span>
      </div>

      <nav class="sidebar-nav" aria-label="主导航">
        <div v-for="group in navigation" :key="group.label" class="nav-group">
          <div class="nav-group-label">{{ group.label }}</div>
          <el-menu :default-active="activeMenu" router class="nav-menu" :collapse="sidebarCollapsed">
            <el-menu-item v-for="item in group.items" :key="item.path" :index="item.path" @click="mobileNavOpen = false">
              <el-icon><component :is="item.icon" /></el-icon>
              <template #title>
                <span>{{ item.label }}</span>
                <span v-if="item.path === '/alarm' && alarmCount > 0" class="nav-count">{{ alarmCount > 99 ? '99+' : alarmCount }}</span>
              </template>
            </el-menu-item>
          </el-menu>
        </div>
      </nav>

      <button class="collapse-button" type="button" :title="sidebarCollapsed ? '展开导航' : '收起导航'" @click="sidebarCollapsed = !sidebarCollapsed">
        <el-icon><Fold v-if="!sidebarCollapsed" /><Expand v-else /></el-icon>
        <span>收起导航</span>
      </button>
    </aside>

    <div class="workspace">
      <header class="topbar">
        <div class="page-identity">
          <button class="mobile-menu-button" type="button" title="打开导航" @click="mobileNavOpen = true">
            <el-icon><Menu /></el-icon>
          </button>
          <div>
            <div class="page-section">{{ currentSection }}</div>
            <h1>{{ currentTitle }}</h1>
          </div>
        </div>

        <div class="header-actions">
          <el-popover placement="bottom-end" :width="340" trigger="click">
            <template #reference>
              <el-badge :value="notifications.length" :hidden="notifications.length === 0" class="notify-badge">
                <button class="icon-button" type="button" title="通知"><el-icon><Bell /></el-icon></button>
              </el-badge>
            </template>
            <div class="notify-panel">
              <div class="notify-header">
                <span>通知</span>
                <el-button link size="small" @click="notifications = []">清空</el-button>
              </div>
              <div v-if="notifications.length === 0" class="notify-empty">暂无通知</div>
              <div v-else class="notify-list">
                <div v-for="(n, i) in notifications" :key="i" class="notify-item">
                  <div class="notify-icon">
                    <el-icon v-if="n.type === 'alarm'" color="#c2413b"><WarningFilled /></el-icon>
                    <el-icon v-else-if="n.type === 'device_offline'" color="#b45309"><CircleCloseFilled /></el-icon>
                    <el-icon v-else-if="n.type === 'device_online'" color="#2f7650"><SuccessFilled /></el-icon>
                    <el-icon v-else color="#376b8f"><InfoFilled /></el-icon>
                  </div>
                  <div class="notify-content">
                    <div class="notify-text">{{ n.message }}</div>
                    <div class="notify-time">{{ n.time }}</div>
                  </div>
                </div>
              </div>
            </div>
          </el-popover>

          <div class="account">
            <span class="account-avatar">{{ userInitial }}</span>
            <span class="username">{{ userName }}</span>
          </div>
          <button class="icon-button logout-button" type="button" title="退出登录" @click="handleLogout">
            <el-icon><SwitchButton /></el-icon>
          </button>
        </div>
      </header>

      <main class="layout-main">
        <router-view />
      </main>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import {
  Aim, Bell, Box, CircleCloseFilled, DataAnalysis, DocumentChecked,
  Expand, Fold, InfoFilled, List, MapLocation, Menu, Odometer,
  Monitor, Operation, SuccessFilled, SwitchButton, WarningFilled
} from '@element-plus/icons-vue'
import { connectWebSocket, disconnectWebSocket, addListener, removeListener } from '../utils/websocket'
import { useAuth } from '../utils/auth'
import { clearAuthCheck } from '../router'
import { getAlarmStats } from '../api'

const router = useRouter()
const route = useRoute()
const { userName, logout, fetchUser } = useAuth()

const navigation = [
  { label: '概览', items: [{ path: '/dashboard', label: '工作台', icon: Odometer }] },
  { label: '监测', items: [
    { path: '/data', label: '监测数据', icon: DataAnalysis },
    { path: '/map', label: '站点地图', icon: MapLocation },
    { path: '/alarm', label: '报警记录', icon: WarningFilled }
  ] },
  { label: '运维', items: [
    { path: '/task', label: '运维任务', icon: DocumentChecked },
    { path: '/device', label: '设备管理', icon: Monitor },
    { path: '/qc', label: '质量控制', icon: Aim }
  ] },
  { label: '管理', items: [
    { path: '/ledger', label: '运行台账', icon: List },
    { path: '/material', label: '物资管理', icon: Box },
    { path: '/project', label: '项目管理', icon: Operation }
  ] }
]

const sidebarCollapsed = ref(false)
const mobileNavOpen = ref(false)
const alarmCount = ref(0)
const notifications = ref([])

const activeMenu = computed(() => route.path)
const currentTitle = computed(() => route.meta?.title === '首页' ? '工作台' : (route.meta?.title || '运维管理平台'))
const currentSection = computed(() => navigation.find(group => group.items.some(item => item.path === route.path))?.label || '管理')
const userInitial = computed(() => (userName.value || '用').trim().slice(0, 1).toUpperCase())

const loadAlarmCount = async () => {
  try {
    const res = await getAlarmStats()
    alarmCount.value = res.data?.active || 0
  } catch (e) { /* ignore */ }
}

const formatTime = () => new Date().toLocaleTimeString()

const onAlarmData = (data) => {
  const typeMap = { upper: '超上限', lower: '低于下限', offline: '设备掉线', rate: '数据突变' }
  notifications.value.unshift({ type: 'alarm', message: `${data.deviceName || '设备'} ${typeMap[data.alarmType] || data.alarmType}`, time: formatTime() })
  if (notifications.value.length > 20) notifications.value.pop()
  alarmCount.value++
}

const onDeviceData = (data) => {
  const isOnline = data.status === 'online'
  notifications.value.unshift({ type: isOnline ? 'device_online' : 'device_offline', message: `${data.deviceName || '设备'} ${isOnline ? '已上线' : '已离线'}`, time: formatTime() })
  if (notifications.value.length > 20) notifications.value.pop()
  loadAlarmCount()
}

onMounted(() => {
  fetchUser()
  loadAlarmCount()
  connectWebSocket()
  addListener('alarm', onAlarmData)
  addListener('device', onDeviceData)
})

onUnmounted(() => {
  removeListener('alarm', onAlarmData)
  removeListener('device', onDeviceData)
  disconnectWebSocket()
})

const handleLogout = async () => {
  disconnectWebSocket()
  await logout()
  localStorage.removeItem('auth_token')
  clearAuthCheck()
  router.push('/login')
}
</script>

<style scoped>
.app-shell {
  --sidebar-width: 224px;
  min-height: 100vh;
  background: #f3f5f6;
}
.sidebar {
  position: fixed;
  inset: 0 auto 0 0;
  z-index: 120;
  width: var(--sidebar-width);
  display: flex;
  flex-direction: column;
  background: #17252b;
  color: #fff;
  transition: width 0.2s ease, transform 0.2s ease;
}
.brand {
  height: 64px;
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 0 18px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.09);
  overflow: hidden;
}
.brand-logo { width: 30px; height: 30px; object-fit: contain; flex: 0 0 auto; }
.brand-mark { display: none; width: 30px; height: 30px; place-items: center; color: #dcebe4; font-size: 17px; font-weight: 700; }
.brand-name { font-size: 16px; font-weight: 650; white-space: nowrap; letter-spacing: 0; }
.sidebar-nav { flex: 1; overflow-y: auto; overflow-x: hidden; padding: 14px 10px; }
.nav-group + .nav-group { margin-top: 14px; }
.nav-group-label { padding: 0 12px 5px; color: #8fa2aa; font-size: 11px; line-height: 24px; }
.nav-menu { border: 0; background: transparent; }
.nav-menu :deep(.el-menu-item) {
  height: 42px;
  margin: 2px 0;
  padding: 0 12px !important;
  border-radius: 5px;
  color: #c8d2d6;
  font-size: 14px;
}
.nav-menu :deep(.el-menu-item .el-icon) { color: #91a3aa; font-size: 18px; }
.nav-menu :deep(.el-menu-item:hover) { background: rgba(255, 255, 255, 0.07); color: #fff; }
.nav-menu :deep(.el-menu-item.is-active) { background: #eef5f2; color: #235f46; font-weight: 600; }
.nav-menu :deep(.el-menu-item.is-active .el-icon) { color: #2f7650; }
.nav-count { margin-left: auto; min-width: 22px; padding: 0 6px; border-radius: 9px; background: #b6413b; color: #fff; font-size: 11px; line-height: 18px; text-align: center; }
.collapse-button {
  height: 48px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 22px;
  border: 0;
  border-top: 1px solid rgba(255, 255, 255, 0.09);
  background: transparent;
  color: #aab8bd;
  cursor: pointer;
  white-space: nowrap;
}
.collapse-button:hover { color: #fff; background: rgba(255, 255, 255, 0.05); }
.workspace { min-height: 100vh; margin-left: var(--sidebar-width); transition: margin-left 0.2s ease; }
.topbar {
  position: sticky;
  top: 0;
  z-index: 100;
  height: 64px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 24px;
  background: rgba(255, 255, 255, 0.96);
  border-bottom: 1px solid #dfe4e6;
}
.page-identity { display: flex; align-items: center; gap: 12px; }
.page-section { margin-bottom: 2px; color: #849197; font-size: 11px; line-height: 1; }
.page-identity h1 { color: #243238; font-size: 18px; line-height: 1.25; font-weight: 650; }
.header-actions { display: flex; align-items: center; gap: 12px; }
.icon-button, .mobile-menu-button {
  width: 36px;
  height: 36px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid transparent;
  border-radius: 5px;
  background: transparent;
  color: #536168;
  cursor: pointer;
  font-size: 18px;
}
.icon-button:hover, .mobile-menu-button:hover { background: #f0f3f4; color: #243238; }
.logout-button:hover { color: #b6413b; }
.account { display: flex; align-items: center; gap: 9px; padding-left: 3px; }
.account-avatar { width: 30px; height: 30px; display: grid; place-items: center; border-radius: 50%; background: #dceae3; color: #235f46; font-size: 13px; font-weight: 700; }
.username { max-width: 120px; color: #3f4d53; font-size: 13px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.layout-main { min-height: calc(100vh - 64px); padding: 24px; }
.mobile-menu-button, .mobile-overlay { display: none; }
.notify-panel { max-height: 400px; }
.notify-header { display: flex; justify-content: space-between; align-items: center; padding-bottom: 9px; border-bottom: 1px solid #e6eaec; margin-bottom: 5px; font-weight: 600; }
.notify-empty { text-align: center; color: #8a969b; padding: 26px 0; }
.notify-list { max-height: 320px; overflow-y: auto; }
.notify-item { display: flex; align-items: flex-start; gap: 9px; padding: 10px 2px; border-bottom: 1px solid #edf0f1; }
.notify-item:last-child { border-bottom: none; }
.notify-icon { flex-shrink: 0; margin-top: 2px; }
.notify-content { flex: 1; min-width: 0; }
.notify-text { color: #334147; font-size: 13px; line-height: 1.45; }
.notify-time { margin-top: 2px; color: #929da2; font-size: 11px; }
.sidebar-collapsed { --sidebar-width: 68px; }
.sidebar-collapsed .brand { padding: 0 19px; }
.sidebar-collapsed .brand-logo { display: none; }
.sidebar-collapsed .brand-mark { display: grid; }
.sidebar-collapsed .brand-name, .sidebar-collapsed .nav-group-label, .sidebar-collapsed .collapse-button span { display: none; }
.sidebar-collapsed .sidebar-nav { padding-inline: 7px; }
.sidebar-collapsed .nav-group + .nav-group { margin-top: 6px; }
.sidebar-collapsed .collapse-button { justify-content: center; padding: 0; }

@media (max-width: 900px) {
  .app-shell { --sidebar-width: 224px; }
  .sidebar { transform: translateX(-100%); width: 224px; }
  .workspace { margin-left: 0; }
  .mobile-menu-button { display: inline-flex; }
  .mobile-nav-open .sidebar { transform: translateX(0); }
  .mobile-nav-open .mobile-overlay { display: block; position: fixed; inset: 0; z-index: 110; background: rgba(22, 32, 36, 0.42); }
  .sidebar-collapsed .brand-name, .sidebar-collapsed .nav-group-label, .sidebar-collapsed .collapse-button span { display: initial; }
  .sidebar-collapsed .brand { padding: 0 18px; }
  .sidebar-collapsed .brand-logo { display: block; }
  .sidebar-collapsed .brand-mark { display: none; }
  .sidebar-collapsed .sidebar-nav { padding-inline: 10px; }
  .sidebar-collapsed .collapse-button { justify-content: flex-start; padding: 0 22px; }
}

@media (max-width: 600px) {
  .topbar { padding: 0 14px; }
  .layout-main { padding: 14px; }
  .page-section, .username { display: none; }
  .header-actions { gap: 4px; }
}
</style>
