<template>
  <div class="map-page">
    <div class="map-sidebar">
      <h3>设备列表</h3>
      <el-input v-model="searchKey" placeholder="搜索设备" clearable size="small" style="margin-bottom: 12px" />
      <div class="device-list">
        <div
          v-for="device in filteredDevices"
          :key="device.id"
          class="device-item"
          :class="{ active: selectedDevice?.id === device.id }"
          @click="selectDevice(device)"
        >
          <div class="device-name">
            <el-tag :type="device.status === 'online' ? 'success' : 'danger'" size="small" style="margin-right: 6px">
              {{ device.status === 'online' ? '在线' : '离线' }}
            </el-tag>
            {{ device.name }}
          </div>
          <div class="device-meta">{{ device.type === 'air' ? '空气' : device.type === 'water' ? '水质' : '噪声' }} · {{ device.stationName || '-' }}</div>
        </div>
        <el-empty v-if="filteredDevices.length === 0" description="暂无设备" :image-size="60" />
      </div>
    </div>
    <div class="map-main">
      <div ref="mapRef" class="map-container"></div>
      <transition name="el-fade-in">
        <div v-if="selectedDevice" class="device-popup">
          <div class="popup-header">
            <h3>{{ selectedDevice.name }}</h3>
            <el-button type="primary" link @click="selectedDevice = null">✕</el-button>
          </div>
          <div class="popup-info">
            <p>MN: {{ selectedDevice.mn }}</p>
            <p>站点: {{ selectedDevice.stationName || '-' }}</p>
            <p>状态: <el-tag :type="selectedDevice.status === 'online' ? 'success' : 'danger'" size="small">{{ selectedDevice.status === 'online' ? '在线' : '离线' }}</el-tag></p>
          </div>
          <el-divider style="margin: 8px 0" />
          <div class="popup-data">
            <div v-for="d in selectedDevice.latestData" :key="d.factorCode" class="data-row">
              <span class="data-label">{{ d.factorName }}</span>
              <span class="data-value" :class="{ alarm: isAlarm(d) }">{{ d.value != null ? d.value : '-' }} {{ d.unit }}</span>
            </div>
            <el-empty v-if="!selectedDevice.latestData?.length" description="暂无数据" :image-size="40" />
          </div>
          <div class="popup-footer">
            <el-button type="primary" size="small" @click="goToData">查看数据</el-button>
            <el-button type="info" size="small" @click="goToDevice">设备管理</el-button>
          </div>
        </div>
      </transition>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, nextTick, watch } from 'vue'
import { useRouter } from 'vue-router'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { getDeviceMapData } from '../api'

const router = useRouter()
const mapRef = ref()
const devices = ref([])
const selectedDevice = ref(null)
const searchKey = ref('')
let map = null
let markers = {}

const filteredDevices = computed(() => {
  if (!searchKey.value) return devices.value
  const key = searchKey.value.toLowerCase()
  return devices.value.filter(d =>
    d.name?.toLowerCase().includes(key) || d.mn?.toLowerCase().includes(key)
  )
})

const isAlarm = (d) => {
  if (d.value == null) return false
  if (d.alarmUpper != null && d.value > d.alarmUpper) return true
  if (d.alarmLower != null && d.value < d.alarmLower) return true
  return false
}

const iconOnline = L.divIcon({
  html: '<div style="width:24px;height:24px;background:#409eff;border-radius:50%;border:3px solid #fff;box-shadow:0 2px 8px rgba(0,0,0,0.3)"></div>',
  iconSize: [24, 24],
  iconAnchor: [12, 12],
  className: ''
})

const iconOffline = L.divIcon({
  html: '<div style="width:24px;height:24px;background:#f56c6c;border-radius:50%;border:3px solid #fff;box-shadow:0 2px 8px rgba(0,0,0,0.3)"></div>',
  iconSize: [24, 24],
  iconAnchor: [12, 12],
  className: ''
})

const initMap = () => {
  map = L.map(mapRef.value, { zoomControl: false }).setView([31.5, 120.3], 10)
  L.control.zoom({ position: 'topright' }).addTo(map)
  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 18,
    attribution: '&copy; OpenStreetMap'
  }).addTo(map)
}

const addMarkers = () => {
  Object.values(markers).forEach(m => map.removeLayer(m))
  markers = {}
  for (const device of devices.value) {
    if (device.latitude == null || device.longitude == null) continue
    const icon = device.status === 'online' ? iconOnline : iconOffline
    const marker = L.marker([device.latitude, device.longitude], { icon }).addTo(map)
    marker.on('click', () => selectDevice(device))
    marker.bindTooltip(device.name, { direction: 'top', offset: [0, -12] })
    markers[device.id] = marker
  }
}

const selectDevice = (device) => {
  selectedDevice.value = device
  if (device.latitude && device.longitude) {
    map.flyTo([device.latitude, device.longitude], 14, { duration: 0.8 })
  }
}

const goToData = () => {
  router.push({ path: '/data', query: { deviceId: selectedDevice.value.id } })
}

const goToDevice = () => {
  router.push({ path: '/device', query: { search: selectedDevice.value.name } })
}

onMounted(async () => {
  await nextTick()
  initMap()
  try {
    const res = await getDeviceMapData()
    devices.value = res.data || []
    await nextTick()
    addMarkers()
    if (devices.value.length > 0) {
      const bounds = L.latLngBounds(devices.value.filter(d => d.latitude && d.longitude).map(d => [d.latitude, d.longitude]))
      if (bounds.isValid()) map.fitBounds(bounds, { padding: [50, 50] })
    }
  } catch (e) { console.error(e) }
})

watch(filteredDevices, () => {
  addMarkers()
})

onUnmounted(() => {
  if (map) map.remove()
})
</script>

<style scoped>
.map-page {
  display: flex;
  height: calc(100vh - 100px);
  border-radius: 8px;
  overflow: hidden;
}
.map-sidebar {
  width: 280px;
  background: #fff;
  padding: 16px;
  display: flex;
  flex-direction: column;
  border-right: 1px solid #ebeef5;
}
.map-sidebar h3 {
  margin: 0 0 12px;
  font-size: 16px;
}
.device-list {
  flex: 1;
  overflow-y: auto;
}
.device-item {
  padding: 10px 12px;
  border-radius: 6px;
  cursor: pointer;
  margin-bottom: 4px;
  transition: background 0.2s;
}
.device-item:hover {
  background: #f5f7fa;
}
.device-item.active {
  background: #ecf5ff;
}
.device-name {
  font-size: 14px;
  font-weight: 500;
  display: flex;
  align-items: center;
}
.device-meta {
  font-size: 12px;
  color: #909399;
  margin-top: 4px;
}
.map-main {
  flex: 1;
  position: relative;
}
.map-container {
  width: 100%;
  height: 100%;
}
.device-popup {
  position: absolute;
  top: 16px;
  left: 16px;
  width: 320px;
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 4px 16px rgba(0,0,0,0.15);
  padding: 16px;
  z-index: 1000;
}
.popup-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.popup-header h3 {
  margin: 0;
  font-size: 16px;
}
.popup-info p {
  margin: 4px 0;
  font-size: 13px;
  color: #606266;
}
.popup-data {
  max-height: 200px;
  overflow-y: auto;
}
.data-row {
  display: flex;
  justify-content: space-between;
  padding: 4px 0;
  font-size: 13px;
}
.data-label {
  color: #909399;
}
.data-value {
  font-weight: 500;
}
.data-value.alarm {
  color: #f56c6c;
}
.popup-footer {
  margin-top: 12px;
  display: flex;
  gap: 8px;
}
</style>
