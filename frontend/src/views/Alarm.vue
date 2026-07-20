<template>
  <div class="alarm-page">
    <el-tabs v-model="activeTab">
      <el-tab-pane label="报警列表" name="list">
        <el-card>
          <div class="filter-bar">
            <el-select v-model="filterType" placeholder="报警类型" clearable style="width: 140px" @change="loadAlarms">
              <el-option label="超标" value="upper" />
              <el-option label="低于下限" value="lower" />
              <el-option label="掉线" value="offline" />
            </el-select>
            <el-select v-model="filterStatus" placeholder="状态" clearable style="width: 140px; margin-left: 12px" @change="loadAlarms">
              <el-option label="活跃" value="active" />
              <el-option label="已处理" value="handled" />
              <el-option label="已解决" value="resolved" />
            </el-select>
            <el-select v-model="filterDevice" placeholder="设备" clearable filterable style="width: 200px; margin-left: 12px" @change="loadAlarms">
              <el-option v-for="d in deviceStore.list" :key="d.id" :label="d.name" :value="d.id" />
            </el-select>
          </div>

          <template v-if="loading && alarms.length === 0">
            <el-skeleton :rows="8" animated style="margin-top: 16px" />
          </template>
          <template v-else>
            <el-table :data="alarms" stripe style="margin-top: 16px" v-loading="loading">
              <el-table-column prop="deviceName" label="设备" width="140" />
              <el-table-column prop="factorName" label="因子" width="120" />
              <el-table-column prop="alarmType" label="类型" width="100">
                <template #default="{ row }">
                  <el-tag :type="row.alarmType === 'offline' ? 'info' : 'danger'" size="small">
                    {{ alarmTypeMap[row.alarmType] || row.alarmType }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="alarmValue" label="触发值" width="100" />
              <el-table-column prop="thresholdValue" label="阈值" width="100" />
              <el-table-column label="判断依据" min-width="180">
                <template #default="{ row }">
                  <el-tag :type="alarmSourceType[row.alarmSource] || 'info'" size="small">
                    {{ alarmSourceMap[row.alarmSource] || '原有阈值' }}
                  </el-tag>
                  <div v-if="row.standardCode" class="alarm-basis">
                    {{ row.standardCode }} {{ row.standardLevel || '' }}
                  </div>
                  <div v-if="row.dataType" class="alarm-basis">
                    {{ dataTypeMap[row.dataType] || row.dataType }}{{ row.statType ? ' / ' + row.statType : '' }}
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="数据时间" width="170">
                <template #default="{ row }">{{ formatDateTime(row.dataTime) }}</template>
              </el-table-column>
              <el-table-column prop="status" label="状态" width="100">
                <template #default="{ row }">
                  <el-tag :type="statusType(row.status)" size="small">{{ statusMap[row.status] }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="handleRemark" label="处理备注" />
              <el-table-column label="操作" width="300" fixed="right">
                <template #default="{ row }">
                  <div class="alarm-actions">
                    <el-button v-if="userRole !== 'analyst' && row.status === 'active'" type="warning" link size="small" @click="showHandleDialog(row)">处理</el-button>
                    <el-button v-if="userRole !== 'analyst' && row.status === 'handled'" type="success" link size="small" @click="resolveAlarmItem(row)">解决</el-button>
                    <el-button v-if="row.taskId" type="primary" link size="small" @click="openTask">任务 #{{ row.taskId }}</el-button>
                    <el-button v-else-if="canCreateTask && userRole !== 'user' && row.status !== 'resolved'" type="warning" link size="small" :icon="Tools" @click="generateTask(row)">生成任务</el-button>
                    <el-button v-if="userRole === 'admin'" type="danger" link size="small" @click="deleteAlarmItem(row)">删除</el-button>
                  </div>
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

      <el-tab-pane label="报警规则" name="rule">
        <el-card>
          <div class="filter-bar">
            <el-button v-if="userRole === 'admin'" type="primary" @click="showRuleDialog()">新增规则</el-button>
          </div>

          <template v-if="ruleLoading && rules.length === 0">
            <el-skeleton :rows="8" animated style="margin-top: 16px" />
          </template>
          <template v-else>
            <el-table :data="rules" stripe style="margin-top: 16px" v-loading="ruleLoading">
              <el-table-column prop="name" label="规则名称" />
              <el-table-column prop="alarmType" label="类型" width="100">
                <template #default="{ row }">
                  <el-tag :type="row.alarmType === 'offline' ? 'info' : 'danger'" size="small">
                    {{ alarmTypeMap[row.alarmType] || row.alarmType }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="threshold" label="阈值" width="100" />
              <el-table-column label="作用数据" min-width="160">
                <template #default="{ row }">
                  {{ dataTypeMap[row.dataType || '*'] || row.dataType }} / {{ statTypeMap[row.statType || '*'] || row.statType }}
                </template>
              </el-table-column>
              <el-table-column prop="duration" label="持续时间(秒)" width="120" />
              <el-table-column prop="enabled" label="状态" width="80">
                <template #default="{ row }">
                  <el-tag :type="row.enabled ? 'success' : 'info'" size="small">{{ row.enabled ? '启用' : '禁用' }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="140">
                <template #default="{ row }">
                  <el-button v-if="userRole === 'admin'" type="primary" link size="small" @click="showRuleDialog(row)">编辑</el-button>
                  <el-button v-if="userRole === 'admin'" type="danger" link size="small" @click="deleteRuleItem(row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>

            <el-pagination
              v-if="ruleTotal > 0"
              style="margin-top: 16px; justify-content: flex-end"
              :current-page="rulePage"
              :page-size="rulePageSize"
              :total="ruleTotal"
              layout="total, prev, pager, next"
              @current-change="handleRulePageChange"
            />
          </template>
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <!-- Handle Dialog -->
    <el-dialog v-model="handleDialogVisible" title="处理报警" width="400px">
      <el-form ref="handleFormRef" :model="handleForm" :rules="handleRules" label-width="80px">
        <el-form-item label="处理备注">
          <el-input v-model="handleForm.remark" type="textarea" :rows="3" placeholder="请输入处理备注" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="handleDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="handleAlarmItem">确认处理</el-button>
      </template>
    </el-dialog>

    <!-- Rule Dialog -->
    <el-dialog v-model="ruleDialogVisible" :title="ruleForm.id ? '编辑规则' : '新增规则'" width="500px">
      <el-form ref="ruleFormRef" :model="ruleForm" :rules="ruleFormRules" label-width="90px">
        <el-form-item label="规则名称"><el-input v-model="ruleForm.name" /></el-form-item>
        <el-form-item label="设备">
          <el-select v-model="ruleForm.deviceId" clearable filterable>
            <el-option v-for="d in deviceStore.list" :key="d.id" :label="d.name" :value="d.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="站点">
          <el-select v-model="ruleForm.stationId" clearable filterable>
            <el-option v-for="s in stationStore.list" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="因子编码"><el-input v-model="ruleForm.factorCode" /></el-form-item>
        <el-form-item label="报警类型">
          <el-select v-model="ruleForm.alarmType">
            <el-option label="超标" value="upper" />
            <el-option label="低于下限" value="lower" />
            <el-option label="掉线" value="offline" />
          </el-select>
        </el-form-item>
        <el-form-item label="阈值"><el-input-number v-model="ruleForm.threshold" :precision="2" /></el-form-item>
        <el-form-item label="数据周期" prop="dataType">
          <el-select v-model="ruleForm.dataType">
            <el-option v-for="item in dataTypeOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="统计值" prop="statType">
          <el-select v-model="ruleForm.statType">
            <el-option v-for="item in statTypeOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="持续时间">
          <el-input-number v-model="ruleForm.duration" :min="0" /> 秒
          <div class="form-hint">连续越限达到该时长后报警，0 表示立即报警。</div>
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="ruleForm.enabled" :active-value="1" :inactive-value="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="ruleDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveRule">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Tools } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus/es/components/message/index.mjs'
import { ElMessageBox } from 'element-plus/es/components/message-box/index.mjs'
import { getAlarmList, handleAlarm, resolveAlarm, createAlarmTask, deleteAlarm, getAlarmRuleList, createAlarmRule, updateAlarmRule, deleteAlarmRule } from '../api'
import { useDeviceStore } from '../stores/device'
import { useStationStore } from '../stores/station'
import { formatDateTime } from '../utils/format'
import { useAuth } from '../utils/auth'

const deviceStore = useDeviceStore()
const stationStore = useStationStore()
const { userRole, canCreateTask } = useAuth()
const router = useRouter()

const activeTab = ref('list')
const alarmTypeMap = { upper: '超标', lower: '低于下限', offline: '掉线' }
const dataTypeMap = { '*': '全部周期', realtime: '实时', minutely: '分钟', hourly: '小时', rolling_8h: '滑动8小时', daily: '日均', daily_eval: '日评价' }
const statTypeMap = { '*': '全部统计值', Rtd: '实测值', ZsRtd: '标态实测值', Avg: '平均值', ZsAvg: '标态平均值', Max8h: '8小时最大值' }
const dataTypeOptions = Object.entries(dataTypeMap).map(([value, label]) => ({ value, label }))
const statTypeOptions = Object.entries(statTypeMap).map(([value, label]) => ({ value, label }))
const statusMap = { active: '活跃', handled: '已处理', resolved: '已解决' }
const alarmSourceMap = { standard: '标准限值', custom: '自定义阈值', legacy: '原有阈值', system: '系统状态' }
const alarmSourceType = { standard: 'danger', custom: 'warning', legacy: 'info', system: 'info' }
const statusType = (s) => ({ active: 'danger', handled: 'warning', resolved: 'success' }[s] || 'info')

// Alarm list
const alarms = ref([])
const loading = ref(false)
const filterType = ref('')
const filterStatus = ref('')
const filterDevice = ref(null)
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)

const loadAlarms = async () => {
  loading.value = true
  try {
    const res = await getAlarmList({ alarmType: filterType.value, status: filterStatus.value, deviceId: filterDevice.value, page: page.value, size: pageSize.value })
    alarms.value = res.data?.records || []
    total.value = res.data?.total || 0
  } catch (e) { console.error(e) } finally { loading.value = false }
}

const handlePageChange = (p) => { page.value = p; loadAlarms() }

const handleDialogVisible = ref(false)
const handleFormRef = ref()
const handleForm = reactive({ id: null, remark: '' })
const handleRules = {
  remark: [{ required: true, message: '请输入处理备注', trigger: 'blur' }]
}

const showHandleDialog = (row) => {
  handleForm.id = row.id
  handleForm.remark = ''
  handleDialogVisible.value = true
}

const handleAlarmItem = async () => {
  if (handleFormRef.value) {
    try { await handleFormRef.value.validate() } catch { return }
  }
  try {
    await handleAlarm(handleForm.id, { remark: handleForm.remark })
    ElMessage.success('处理成功')
    handleDialogVisible.value = false
    loadAlarms()
  } catch (e) { console.error(e) }
}

const resolveAlarmItem = (row) => {
  ElMessageBox.confirm('确定将该报警标记为已解决？', '提示', { type: 'success' }).then(async () => {
    await resolveAlarm(row.id)
    ElMessage.success('已解决')
    loadAlarms()
  }).catch(() => {})
}

const openTask = () => router.push('/task')

const generateTask = (row) => {
  ElMessageBox.confirm('将该报警生成设备维修任务？', '生成运维任务', {
    type: 'warning',
    confirmButtonText: '生成任务'
  }).then(async () => {
    const res = await createAlarmTask(row.id)
    ElMessage.success(`运维任务已就绪：${res.data?.title || ''}`)
    loadAlarms()
  }).catch(() => {})
}

const deleteAlarmItem = (row) => {
  ElMessageBox.confirm('确定删除该报警记录？此操作不可恢复', '警告', { type: 'warning' }).then(async () => {
    await deleteAlarm(row.id)
    ElMessage.success('删除成功')
    const nextTotal = Math.max(total.value - 1, 0)
    if (page.value > 1 && nextTotal <= (page.value - 1) * pageSize.value) {
      page.value -= 1
    }
    loadAlarms()
  }).catch(() => {})
}

// Rules
const rules = ref([])
const ruleLoading = ref(false)
const ruleTotal = ref(0)
const rulePage = ref(1)
const rulePageSize = ref(10)

const loadRules = async () => {
  ruleLoading.value = true
  try {
    const res = await getAlarmRuleList({ page: rulePage.value, size: rulePageSize.value })
    rules.value = res.data?.records || []
    ruleTotal.value = res.data?.total || 0
  } catch (e) { console.error(e) } finally { ruleLoading.value = false }
}

const handleRulePageChange = (p) => { rulePage.value = p; loadRules() }

const ruleDialogVisible = ref(false)
const ruleFormRef = ref()
const emptyRule = () => ({ id: null, name: '', deviceId: null, stationId: null, factorCode: '', alarmType: 'upper', threshold: null, dataType: '*', statType: '*', duration: 60, enabled: 1 })
const ruleForm = reactive(emptyRule())
const ruleFormRules = {
  name: [{ required: true, message: '请输入规则名称', trigger: 'blur' }],
  factorCode: [{ required: true, message: '请输入因子编码', trigger: 'blur' }],
  alarmType: [{ required: true, message: '请选择报警类型', trigger: 'change' }],
  threshold: [{ required: true, message: '请输入阈值', trigger: 'blur' }],
  dataType: [{ required: true, message: '请选择数据周期', trigger: 'change' }],
  statType: [{ required: true, message: '请选择统计值', trigger: 'change' }]
}

const showRuleDialog = (row) => {
  if (row) {
    Object.assign(ruleForm, emptyRule(), row, {
      dataType: row.dataType || '*',
      statType: row.statType || '*'
    })
  } else {
    Object.assign(ruleForm, emptyRule())
  }
  ruleDialogVisible.value = true
}

const saveRule = async () => {
  if (ruleFormRef.value) {
    try { await ruleFormRef.value.validate() } catch { return }
  }
  try {
    if (ruleForm.id) {
      await updateAlarmRule(ruleForm.id, ruleForm)
    } else {
      await createAlarmRule(ruleForm)
    }
    ElMessage.success('保存成功')
    ruleDialogVisible.value = false
    loadRules()
  } catch (e) { console.error(e) }
}

const deleteRuleItem = (row) => {
  ElMessageBox.confirm('确定删除该规则？', '提示', { type: 'warning' }).then(async () => {
    await deleteAlarmRule(row.id)
    ElMessage.success('删除成功')
    loadRules()
  }).catch(() => {})
}

onMounted(() => {
  loadAlarms()
  loadRules()
  deviceStore.fetchAll()
  stationStore.fetchAll()
})
</script>

<style scoped>
.alarm-page {
  background: #fff;
  border-radius: 8px;
  padding: 20px;
}
.filter-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
}
.alarm-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 8px;
}
.alarm-actions :deep(.el-button) {
  margin-left: 0;
}
.alarm-basis {
  margin-top: 3px;
  color: #606266;
  font-size: 12px;
  line-height: 1.35;
}
.form-hint {
  flex-basis: 100%;
  margin-top: 4px;
  color: #606266;
  font-size: 12px;
  line-height: 1.4;
}
</style>
