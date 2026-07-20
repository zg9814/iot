import { reactive, computed } from 'vue'
import { me, logout as apiLogout } from '../api'

const state = reactive({
  user: null,
  loading: true
})

export function useAuth() {
  const isLoggedIn = computed(() => state.user !== null)
  const isAdmin = computed(() => (state.user?.role || '') === 'admin')
  const isAnalyst = computed(() => (state.user?.role || '') === 'analyst')
  const canManage = computed(() => isAdmin.value)
  const canCreateTask = computed(() => ['admin', 'analyst', 'user'].includes(state.user?.role || ''))
  const canExecuteTask = computed(() => (state.user?.role || '') === 'user')
  const userName = computed(() => state.user?.realName || state.user?.username || '用户')
  const userRole = computed(() => state.user?.role || 'user')

  async function fetchUser() {
    try {
      const res = await me()
      state.user = res.data
    } catch {
      state.user = null
    } finally {
      state.loading = false
    }
  }

  async function logout() {
    try { await apiLogout() } catch { /* ignore */ }
    state.user = null
  }

  function setUser(user) {
    state.user = user
    state.loading = false
  }

  return { state, isLoggedIn, isAdmin, isAnalyst, canManage, canCreateTask, canExecuteTask,
    userName, userRole, fetchUser, logout, setUser }
}
