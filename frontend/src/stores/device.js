import { ref } from 'vue'
import { defineStore } from 'pinia'
import { getDeviceAll } from '../api'

export const useDeviceStore = defineStore('device', () => {
  const list = ref([])
  const loaded = ref(false)
  const loading = ref(false)

  const fetchAll = async (force = false) => {
    if (loaded.value && !force) return list.value
    loading.value = true
    try {
      const res = await getDeviceAll()
      list.value = res.data || []
      loaded.value = true
      return list.value
    } catch (e) {
      console.error(e)
      return []
    } finally {
      loading.value = false
    }
  }

  const findById = (id) => list.value.find(d => d.id === id)

  const invalidate = () => {
    loaded.value = false
  }

  return { list, loaded, loading, fetchAll, findById, invalidate }
})
