import { createRouter, createWebHistory } from 'vue-router'
import { me } from '../api'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('../views/Login.vue')
  },
  {
    path: '/',
    component: () => import('../views/Layout.vue'),
    redirect: '/dashboard',
    children: [
      { path: 'dashboard', name: 'Dashboard', component: () => import('../views/Dashboard.vue'), meta: { title: '首页' } },
      { path: 'data', name: 'Data', component: () => import('../views/Data.vue'), meta: { title: '数据' } },
      { path: 'device', name: 'Device', component: () => import('../views/Device.vue'), meta: { title: '设备' } },
      { path: 'alarm', name: 'Alarm', component: () => import('../views/Alarm.vue'), meta: { title: '报警' } },
      { path: 'task', name: 'Task', component: () => import('../views/Task.vue'), meta: { title: '任务' } },
      { path: 'qc', name: 'Qc', component: () => import('../views/Qc.vue'), meta: { title: '质控' } },
      { path: 'material', name: 'Material', component: () => import('../views/Material.vue'), meta: { title: '物资' } },
      { path: 'ledger', name: 'Ledger', component: () => import('../views/Ledger.vue'), meta: { title: '台账' } },
      { path: 'project', name: 'Project', component: () => import('../views/Project.vue'), meta: { title: '项目' } },
      { path: 'map', name: 'Map', component: () => import('../views/Map.vue'), meta: { title: '地图' } }
    ]
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

let authPromise = null

router.beforeEach(async (to, from, next) => {
  if (to.path === '/login') {
    return next()
  }
  try {
    if (!authPromise) {
      authPromise = me().then(() => true).catch(() => false)
    }
    const ok = await authPromise
    if (ok) {
      next()
    } else {
      authPromise = null
      next('/login')
    }
  } catch {
    authPromise = null
    next('/login')
  }
})

export function clearAuthCheck() {
  authPromise = null
}

export default router
