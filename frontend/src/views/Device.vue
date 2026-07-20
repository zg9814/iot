<template>
  <div class="device-page">
    <el-tabs v-model="activeTab">
      <el-tab-pane label="设备管理" name="device">
        <el-card>
          <div class="filter-bar">
            <el-input v-model="keyword" placeholder="搜索设备名称/MN号" clearable style="width: 240px" @clear="loadDevices" @keyup.enter="loadDevices" />
            <el-select v-model="filterType" placeholder="设备类型" clearable style="width: 140px; margin-left: 12px" @change="loadDevices">
              <el-option label="空气" value="air" />
              <el-option label="水质" value="water" />
              <el-option label="噪声" value="noise" />
            </el-select>
            <el-select v-model="filterStation" placeholder="所属站点" clearable filterable style="width: 200px; margin-left: 12px" @change="loadDevices">
              <el-option v-for="s in stationStore.list" :key="s.id" :label="s.name" :value="s.id" />
            </el-select>
            <el-button v-if="isAdmin" type="primary" style="margin-left: auto" @click="showDeviceDialog()">新增设备</el-button>
          </div>

          <template v-if="loading && devices.length === 0">
            <el-skeleton :rows="8" animated style="margin-top: 16px" />
          </template>
          <template v-else>
            <el-table :data="devices" stripe style="margin-top: 16px" v-loading="loading">
              <el-table-column prop="name" label="设备名称" />
              <el-table-column prop="mn" label="MN编号" width="160" />
              <el-table-column prop="type" label="类型" width="80">
                <template #default="{ row }">{{ deviceTypeMap[row.type] || row.type }}</template>
              </el-table-column>
              <el-table-column prop="monitoringMode" label="监测场景" width="120">
                <template #default="{ row }">{{ monitoringModeMap[row.monitoringMode] || '-' }}</template>
              </el-table-column>
              <el-table-column label="水体类型" width="110">
                <template #default="{ row }">{{ row.monitoringMode === 'surface_water' ? (waterBodyTypeMap[row.waterBodyType || 'river'] || '-') : '-' }}</template>
              </el-table-column>
              <el-table-column prop="stationName" label="所属站点" />
              <el-table-column label="运维负责人" min-width="150">
                <template #default="{ row }">{{ getOwnerNames(row) }}</template>
              </el-table-column>
              <el-table-column label="档案完整度" width="135">
                <template #default="{ row }"><el-progress :percentage="row.archiveCompleteness || 0" :status="row.archiveCompleteness === 100 ? 'success' : 'warning'" :stroke-width="8" /></template>
              </el-table-column>
              <el-table-column prop="status" label="状态" width="80">
                <template #default="{ row }">
                  <el-tag :type="row.status === 'online' ? 'success' : 'danger'" size="small">
                    {{ row.status === 'online' ? '在线' : '离线' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="最后在线" width="170">
              <template #default="{ row }">{{ formatDateTime(row.lastOnlineAt) }}</template>
            </el-table-column>
              <el-table-column label="操作" width="250">
                <template #default="{ row }">
                  <el-button v-if="isAdmin" type="primary" link size="small" @click="showDeviceDialog(row)">编辑</el-button>
                  <el-button type="primary" link size="small" @click="viewDeviceData(row)">数据</el-button>
                  <el-button type="primary" link size="small" @click="showArchive(row)">档案</el-button>
                  <el-button v-if="isAdmin" type="danger" link size="small" @click="deleteDeviceItem(row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>

            <el-pagination
              v-if="total > 0"
              style="margin-top: 16px; justify-content: flex-end"
              :current-page="page"
              :page-size="pageSize"
              :total="total"
              layout="total, prev, pager, next"
              @current-change="handlePageChange"
            />
          </template>
        </el-card>
      </el-tab-pane>
      <el-tab-pane label="技术档案与证书" name="archive">
        <DeviceArchive ref="archiveRef" :devices="allDevices" :stations="stationStore.list" />
      </el-tab-pane>
    </el-tabs>

    <!-- Device Dialog -->
    <el-dialog v-model="deviceDialogVisible" :title="deviceForm.id ? '编辑设备' : '新增设备'" width="800px">
      <el-form ref="deviceFormRef" :model="deviceForm" :rules="deviceRules" label-width="110px">
        <el-form-item label="设备名称"><el-input v-model="deviceForm.name" /></el-form-item>
        <el-form-item label="MN编号"><el-input v-model="deviceForm.mn" /></el-form-item>
        <el-form-item label="设备类型">
          <el-select v-model="deviceForm.type" @change="onDeviceTypeChange">
            <el-option label="空气" value="air" />
            <el-option label="水质" value="water" />
            <el-option label="噪声" value="noise" />
          </el-select>
        </el-form-item>
        <el-form-item label="监测场景">
          <el-select v-model="deviceForm.monitoringMode" clearable placeholder="请选择监测场景" @change="onMonitoringModeChange">
            <el-option v-for="item in monitoringModeOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="deviceForm.monitoringMode === 'surface_water'" label="水体类型">
          <el-select v-model="deviceForm.waterBodyType" @change="onWaterBodyTypeChange">
            <el-option v-for="item in waterBodyTypeOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
          <el-text type="info" size="small" class="standard-description">
            湖泊和非河流型水库采用湖库总磷限值，并计算营养状态指数
          </el-text>
        </el-form-item>
        <el-form-item label="标准档案">
          <el-select v-model="deviceForm.standardProfile" clearable filterable placeholder="未选择时沿用现有阈值">
            <el-option v-for="item in availableStandardProfiles" :key="item.code" :label="item.name" :value="item.code" />
          </el-select>
          <el-text v-if="selectedStandardProfile?.description" type="info" size="small" class="standard-description">
            {{ selectedStandardProfile.description }}
          </el-text>
        </el-form-item>
        <el-form-item v-if="deviceForm.monitoringMode === 'ambient_air'" label="自动质控">
          <el-switch v-model="deviceForm.autoQcEnabled" />
          <el-text type="info" size="small" class="standard-description">
            开启时零点和跨度按每日计划，关闭时按每周计划
          </el-text>
        </el-form-item>
        <el-divider>设备技术档案</el-divider>
        <div class="archive-form-grid">
          <el-form-item label="制造商"><el-input v-model="deviceForm.manufacturer" /></el-form-item>
          <el-form-item label="型号"><el-input v-model="deviceForm.model" /></el-form-item>
          <el-form-item label="序列号"><el-input v-model="deviceForm.serialNumber" /></el-form-item>
          <el-form-item label="设备编号"><el-input v-model="deviceForm.assetCode" /></el-form-item>
          <el-form-item label="测量原理"><el-input v-model="deviceForm.measurementPrinciple" placeholder="紫外荧光法、电极法等" /></el-form-item>
          <el-form-item label="分析方法"><el-input v-model="deviceForm.analysisMethod" /></el-form-item>
          <el-form-item label="测量范围"><el-input v-model="deviceForm.measurementRange" placeholder="含单位" /></el-form-item>
          <el-form-item label="资产状态"><el-select v-model="deviceForm.assetStatus" style="width: 100%"><el-option label="在用" value="in_service" /><el-option label="备用" value="standby" /><el-option label="维修" value="maintenance" /><el-option label="已报废" value="retired" /></el-select></el-form-item>
          <el-form-item label="安装日期"><el-date-picker v-model="deviceForm.installedAt" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
          <el-form-item label="投运日期"><el-date-picker v-model="deviceForm.commissionedAt" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
          <el-form-item label="验收日期"><el-date-picker v-model="deviceForm.acceptedAt" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
          <el-form-item v-if="deviceForm.assetStatus === 'retired'" label="报废日期" required><el-date-picker v-model="deviceForm.retiredAt" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
        </div>
        <el-form-item label="所属站点">
          <el-select v-model="deviceForm.stationId" clearable filterable>
            <el-option v-for="s in stationStore.list" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="运维负责人">
          <el-select v-model="deviceForm.engineerIds" multiple clearable filterable style="width: 100%">
            <el-option v-for="m in executionMembers" :key="m.id" :label="m.name" :value="m.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="主要负责人">
          <el-select v-model="deviceForm.primaryEngineerId" clearable filterable style="width: 100%" placeholder="优先接收设备故障工单">
            <el-option v-for="m in selectedDeviceEngineers" :key="m.id" :label="m.name" :value="m.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="IP地址"><el-input v-model="deviceForm.ipAddress" /></el-form-item>
        <el-form-item label="端口"><el-input-number v-model="deviceForm.port" :min="1" :max="65535" /></el-form-item>
        <el-form-item label="纬度"><el-input-number v-model="deviceForm.latitude" :precision="6" :min="-90" :max="90" style="width: 200px" /></el-form-item>
        <el-form-item label="经度"><el-input-number v-model="deviceForm.longitude" :precision="6" :min="-180" :max="180" style="width: 200px" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="deviceForm.remark" type="textarea" /></el-form-item>
      </el-form>

      <template v-if="deviceForm.id">
        <el-divider>因子配置</el-divider>
        <p style="color: #909399; font-size: 12px; margin-bottom: 8px">为该设备配置监测因子的单位和报警阈值（不填则使用全局默认值）</p>
        <el-table :data="deviceFactors" size="small" stripe>
          <el-table-column prop="factorCode" label="因子编码" width="120" />
          <el-table-column prop="factorName" label="因子名称" width="120" />
          <el-table-column label="单位" width="130">
            <template #default="{ row }">
              <el-input v-model="row.unit" size="small" placeholder="覆盖单位" />
            </template>
          </el-table-column>
          <el-table-column label="报警上限" width="130">
            <template #default="{ row }">
              <el-input-number v-model="row.alarmUpper" :precision="2" size="small" style="width: 100%" />
            </template>
          </el-table-column>
          <el-table-column label="报警下限" width="130">
            <template #default="{ row }">
              <el-input-number v-model="row.alarmLower" :precision="2" size="small" style="width: 100%" />
            </template>
          </el-table-column>
          <el-table-column label="启用" width="60">
            <template #default="{ row }">
              <el-switch v-model="row.enabled" :active-value="1" :inactive-value="0" size="small" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="60">
            <template #default="{ row, $index }">
              <el-button type="danger" link size="small" @click="deviceFactors.splice($index, 1)">移除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <div style="margin-top: 8px; display: flex; gap: 8px; align-items: center">
          <el-select v-model="addFactorCode" placeholder="选择因子（可自定义）" size="small" filterable clearable style="width: 200px" @change="onAddFactorSelect">
            <el-option v-for="f in availableFactors" :key="f.code" :label="f.name + ' (' + f.code + ')'" :value="f.code" />
          </el-select>
          <el-input v-model="addFactorCode" placeholder="因子编码" size="small" style="width: 140px" />
          <el-input v-model="addFactorName" placeholder="因子名称" size="small" style="width: 160px" />
          <el-button type="primary" size="small" :disabled="!addFactorCode" @click="doAddFactor">添加</el-button>
        </div>
      </template>

      <template #footer>
        <el-button @click="deviceDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveDevice">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, nextTick, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus/es/components/message/index.mjs'
import { ElMessageBox } from 'element-plus/es/components/message-box/index.mjs'
import { getDeviceList, getDeviceAll, createDevice, updateDevice, deleteDevice, getDeviceFactors, saveDeviceFactors, getFactorAll, getDeviceDataByType, getStandardProfiles } from '../api'
import { useStationStore } from '../stores/station'
import { useMemberStore } from '../stores/member'
import { formatDateTime } from '../utils/format'
import { useAuth } from '../utils/auth'
import DeviceArchive from '../components/DeviceArchive.vue'

const { isAdmin } = useAuth()

const router = useRouter()
const stationStore = useStationStore()
const memberStore = useMemberStore()
const activeTab = ref('device')
const archiveRef = ref()
const deviceTypeMap = { air: '空气', water: '水质', noise: '噪声' }
const monitoringModeMap = {
  ambient_air: '环境空气',
  emission_air: '固定污染源',
  surface_water: '地表水',
  wastewater: '废水排放',
  noise: '噪声'
}
const waterBodyTypeMap = {
  river: '河流',
  lake: '湖泊',
  reservoir: '水库',
  river_reservoir: '河流型水库'
}
const waterBodyTypeOptions = Object.entries(waterBodyTypeMap)
  .map(([value, label]) => ({ value, label }))
const monitoringModesByType = {
  air: ['ambient_air', 'emission_air'],
  water: ['surface_water', 'wastewater'],
  noise: ['noise']
}

// Device
const devices = ref([])
const allDevices = ref([])
const loading = ref(false)
const keyword = ref('')
const filterType = ref('')
const filterStation = ref('')
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)

const loadDevices = async () => {
  loading.value = true
  try {
    const res = await getDeviceList({ keyword: keyword.value, type: filterType.value, stationId: filterStation.value, page: page.value, size: pageSize.value })
    devices.value = res.data?.records || []
    total.value = res.data?.total || 0
  } catch (e) { console.error(e) } finally { loading.value = false }
}

const handlePageChange = (p) => { page.value = p; loadDevices() }

const deviceDialogVisible = ref(false)
const deviceFormRef = ref()
const emptyDeviceForm = () => ({ id: null, name: '', mn: '', type: 'water', monitoringMode: 'surface_water', waterBodyType: 'river', standardProfile: '', autoQcEnabled: false, manufacturer: '', model: '', serialNumber: '', assetCode: '', measurementPrinciple: '', analysisMethod: '', measurementRange: '', installedAt: '', commissionedAt: '', acceptedAt: '', assetStatus: 'in_service', retiredAt: '', stationId: null, engineerIds: [], primaryEngineerId: null, ipAddress: '', port: null, latitude: null, longitude: null, remark: '' })
const deviceForm = reactive(emptyDeviceForm())
const executionMembers = computed(() => memberStore.list.filter(m => m.position === '运维工程师' && m.userId))
const selectedDeviceEngineers = computed(() => executionMembers.value
  .filter(m => deviceForm.engineerIds.includes(m.id)))
const getOwnerNames = row => {
  if (!row.engineerIds?.length) return '-'
  return row.engineerIds.map(id => {
    const member = memberStore.list.find(m => m.id === id)
    return member ? `${member.name}${id === row.primaryEngineerId ? '（主要）' : ''}` : id
  }).join('、')
}
const standardProfiles = ref([])
const monitoringModeOptions = computed(() => (monitoringModesByType[deviceForm.type] || [])
  .map(value => ({ value, label: monitoringModeMap[value] })))
const availableStandardProfiles = computed(() => standardProfiles.value
  .filter(item => item.monitoringMode === deviceForm.monitoringMode)
  .filter(item => {
    if (deviceForm.monitoringMode !== 'surface_water') return true
    const lakeBody = ['lake', 'reservoir'].includes(deviceForm.waterBodyType)
    return lakeBody
      ? item.code.startsWith('surface_water_lake_reservoir_')
      : item.code.startsWith('surface_water_river_')
  }))
const selectedStandardProfile = computed(() => standardProfiles.value
  .find(item => item.code === deviceForm.standardProfile))
const deviceRules = {
  name: [{ required: true, message: '请输入设备名称', trigger: 'blur' }],
  mn: [{ required: true, message: '请输入MN编号', trigger: 'blur' }],
  type: [{ required: true, message: '请选择设备类型', trigger: 'change' }]
}

const showDeviceDialog = (row) => {
  if (row) {
    Object.assign(deviceForm, row)
    if (row.monitoringMode === 'surface_water' && !row.waterBodyType) deviceForm.waterBodyType = 'river'
    loadDeviceFactors(row.id)
  } else {
    Object.assign(deviceForm, emptyDeviceForm())
    deviceFactors.value = []
  }
  deviceDialogVisible.value = true
}

const loadAllDevices = async () => {
  try {
    const res = await getDeviceAll()
    allDevices.value = res.data || []
  } catch (e) { console.error(e) }
}

const onDeviceTypeChange = () => {
  const modes = monitoringModesByType[deviceForm.type] || []
  if (!modes.includes(deviceForm.monitoringMode)) {
    deviceForm.monitoringMode = modes[0] || ''
    deviceForm.standardProfile = ''
  }
  onMonitoringModeChange()
}

const onMonitoringModeChange = () => {
  if (deviceForm.monitoringMode === 'surface_water' && !deviceForm.waterBodyType) {
    deviceForm.waterBodyType = 'river'
  }
  if (deviceForm.monitoringMode !== 'surface_water') deviceForm.waterBodyType = null
  if (!availableStandardProfiles.value.some(item => item.code === deviceForm.standardProfile)) {
    deviceForm.standardProfile = ''
  }
}

const onWaterBodyTypeChange = () => {
  if (!availableStandardProfiles.value.some(item => item.code === deviceForm.standardProfile)) {
    deviceForm.standardProfile = ''
  }
}

const loadStandardProfiles = async () => {
  try {
    const res = await getStandardProfiles()
    standardProfiles.value = res.data || []
  } catch (e) { console.error(e) }
}

const saveDevice = async () => {
  if (deviceFormRef.value) {
    try { await deviceFormRef.value.validate() } catch { return }
  }
  try {
    if (deviceForm.primaryEngineerId && !deviceForm.engineerIds.includes(deviceForm.primaryEngineerId)) {
      ElMessage.warning('主要负责人必须包含在运维负责人中')
      return
    }
    let deviceId = deviceForm.id
    if (deviceId) {
      await updateDevice(deviceId, deviceForm)
    } else {
      const res = await createDevice(deviceForm)
      deviceId = res.data?.id
    }
    if (deviceId && deviceFactors.value.length > 0) {
      await saveDeviceFactors(deviceId, deviceFactors.value)
    }
    ElMessage.success('保存成功')
    deviceDialogVisible.value = false
    await Promise.all([loadDevices(), loadAllDevices()])
  } catch (e) { console.error(e) }
}

const deleteDeviceItem = (row) => {
  ElMessageBox.confirm('确定删除该设备？', '提示', { type: 'warning' }).then(async () => {
    await deleteDevice(row.id)
    ElMessage.success('删除成功')
    await Promise.all([loadDevices(), loadAllDevices()])
  }).catch(() => {})
}

// Device Factors
const deviceFactors = ref([])
const allGlobalFactors = ref([])

const loadDeviceFactors = async (deviceId) => {
  try {
    const [dfRes, gfRes] = await Promise.all([
      getDeviceFactors(deviceId),
      getFactorAll()
    ])
    allGlobalFactors.value = gfRes.data || []
    const savedConfig = {}
    for (const f of (dfRes.data || [])) {
      savedConfig[f.factorCode] = f
    }

    // 从设备实际数据中拉取因子编码
    let dataFactorCodes = []
    try {
      let res = await getDeviceDataByType(deviceId, 'hourly')
      let data = res.data || []
      if (data.length === 0) {
        res = await getDeviceDataByType(deviceId, 'minutely')
        data = res.data || []
      }
      dataFactorCodes = [...new Set(data.map(d => d.factorCode))]
    } catch { /* no data */ }

    // 合并：数据因子 + 已保存配置的因子
    const allCodes = new Set([...dataFactorCodes, ...Object.keys(savedConfig)])
    deviceFactors.value = [...allCodes].map(code => {
      const existing = savedConfig[code]
      // N 后缀 = 标态值，从基础因子推导名称
      let gf = allGlobalFactors.value.find(g => g.code === code)
      if (!gf && code.endsWith('N')) {
        const baseCode = code.slice(0, -1)
        gf = allGlobalFactors.value.find(g => g.code === baseCode)
        if (gf) {
          gf = { ...gf, name: gf.name + '(标态)', code: code }
        }
      }
      if (existing) {
        return { ...existing, factorName: gf?.name || existing.factorName || code, unit: existing.unit || gf?.unit || '' }
      }
      return {
        factorCode: code,
        factorName: gf?.name || code,
        unit: gf?.unit || '',
        alarmUpper: gf?.alarmUpper ?? null,
        alarmLower: gf?.alarmLower ?? null,
        enabled: 1
      }
    })
  } catch (e) { console.error(e) }
}

// 添加因子
const addFactorCode = ref('')
const addFactorName = ref('')

const onAddFactorSelect = (code) => {
  const gf = allGlobalFactors.value.find(g => g.code === code)
  if (gf) {
    addFactorCode.value = gf.code
    addFactorName.value = gf.name
  }
}

const doAddFactor = () => {
  if (!addFactorCode.value) return
  const existingCodes = deviceFactors.value.map(f => f.factorCode)
  if (existingCodes.includes(addFactorCode.value)) {
    ElMessage.warning('该因子已添加')
    return
  }
  const gf = allGlobalFactors.value.find(g => g.code === addFactorCode.value)
  deviceFactors.value.push({
    factorCode: addFactorCode.value,
    factorName: addFactorName.value || gf?.name || addFactorCode.value,
    unit: gf?.unit || '',
    alarmUpper: gf?.alarmUpper ?? null,
    alarmLower: gf?.alarmLower ?? null,
    enabled: 1
  })
  ElMessage.success('已添加 ' + (addFactorName.value || gf?.name || addFactorCode.value))
  addFactorCode.value = ''
  addFactorName.value = ''
}

const availableFactors = computed(() => {
  const existing = deviceFactors.value.map(f => f.factorCode)
  return allGlobalFactors.value.filter(f => !existing.includes(f.code))
})

const viewDeviceData = (row) => {
  router.push({ path: '/data', query: { deviceId: row.id } })
}

const showArchive = async row => {
  activeTab.value = 'archive'
  await nextTick()
  archiveRef.value?.focus(row.id)
}

onMounted(() => {
  loadDevices()
  loadAllDevices()
  stationStore.fetchAll()
  memberStore.fetchAll()
  loadStandardProfiles()
})
</script>

<style scoped>
.device-page {
  background: #fff;
  border-radius: 8px;
  padding: 20px;
}
.filter-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
}
.archive-form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  column-gap: 18px;
}
.standard-description {
  display: block;
  width: 100%;
  margin-top: 6px;
  line-height: 1.5;
}
@media (max-width: 900px) {
  .archive-form-grid {
    grid-template-columns: 1fr;
  }
}
</style>
