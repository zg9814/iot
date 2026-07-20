<template>
  <div class="operation-ledger">
    <div class="toolbar">
      <el-select v-model="filters.stationId" clearable filterable placeholder="站点" style="width: 190px" @change="search">
        <el-option v-for="item in stations" :key="item.id" :label="item.name" :value="item.id" />
      </el-select>
      <el-select v-model="filters.deviceId" clearable filterable placeholder="设备" style="width: 210px" @change="search">
        <el-option v-for="item in filteredDevices" :key="item.id" :label="item.name" :value="item.id" />
      </el-select>
      <el-select v-model="filters.eventType" clearable placeholder="事件类型" style="width: 150px" @change="search">
        <el-option v-for="item in eventTypes" :key="item.value" :label="item.label" :value="item.value" />
      </el-select>
      <el-select v-model="filters.status" clearable placeholder="运行状态" style="width: 135px" @change="search">
        <el-option label="待审批" value="pending_approval" />
        <el-option label="待开始" value="approved" />
        <el-option label="停运中" value="active" />
        <el-option label="已恢复" value="closed" />
        <el-option label="已驳回" value="rejected" />
      </el-select>
      <el-select v-model="filters.filingStatus" clearable placeholder="备案状态" style="width: 135px" @change="search">
        <el-option label="待备案" value="pending" />
        <el-option label="已逾期" value="overdue" />
        <el-option label="已备案" value="filed" />
        <el-option label="无需备案" value="not_required" />
      </el-select>
      <el-button type="primary" :icon="Plus" class="push-right" @click="openCreate">登记运行事件</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" stripe class="operation-table">
      <el-table-column label="状态" width="96" fixed="left">
        <template #default="{ row }"><el-tag :type="statusTag(row.status)" size="small">{{ statusName(row.status) }}</el-tag></template>
      </el-table-column>
      <el-table-column label="类型" width="125">
        <template #default="{ row }">{{ eventTypeName(row.eventType) }}</template>
      </el-table-column>
      <el-table-column label="站点 / 设备" min-width="175">
        <template #default="{ row }"><div class="item-name">{{ row.deviceName || '-' }}</div><div class="cell-sub">{{ row.stationName || '-' }}</div></template>
      </el-table-column>
      <el-table-column prop="reason" label="原因" min-width="190" show-overflow-tooltip />
      <el-table-column label="计划时间" width="190">
        <template #default="{ row }">
          <div>{{ formatDateTime(row.plannedStart) }}</div>
          <div v-if="row.plannedEnd" class="cell-sub">至 {{ formatDateTime(row.plannedEnd) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="实际时间" width="190">
        <template #default="{ row }">
          <div>{{ formatDateTime(row.actualStart) }}</div>
          <div v-if="row.actualEnd" class="cell-sub">恢复 {{ formatDateTime(row.actualEnd) }}</div>
          <div v-else-if="row.actualStart" class="cell-sub">已停运 {{ durationName(row.durationHours) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="人工补测" width="125">
        <template #default="{ row }">
          <el-tag :type="supplementalTag(row.supplementalMonitoringStatus)" size="small">{{ supplementalName(row.supplementalMonitoringStatus) }}</el-tag>
          <div v-if="row.stationWide" class="cell-sub">整站停运</div>
        </template>
      </el-table-column>
      <el-table-column label="备用 / 更换仪器" min-width="175">
        <template #default="{ row }">
          <div>{{ row.substituteName || '-' }}</div>
          <div v-if="row.substituteSerial || row.substituteMn" class="cell-sub">{{ row.substituteSerial || row.substituteMn }}</div>
        </template>
      </el-table-column>
      <el-table-column label="审批" width="105">
        <template #default="{ row }">
          <el-tag :type="approvalTag(row.approvalStatus)" size="small">{{ approvalName(row.approvalStatus) }}</el-tag>
          <div v-if="row.reviewerName" class="cell-sub">{{ row.reviewerName }}</div>
        </template>
      </el-table-column>
      <el-table-column label="恢复质控" width="105">
        <template #default="{ row }">
          <el-tag :type="recoveryTag(row.recoveryResult)" size="small">{{ recoveryName(row.recoveryResult) }}</el-tag>
          <div v-if="row.recoveryQcRecordId" class="cell-sub">#{{ row.recoveryQcRecordId }}</div>
        </template>
      </el-table-column>
      <el-table-column label="备案" width="145">
        <template #default="{ row }">
          <el-tag :type="filingTag(row.filingStatus)" size="small">{{ filingName(row.filingStatus) }}</el-tag>
          <div v-if="row.filingDeadline && row.filingStatus !== 'filed'" class="cell-sub">限 {{ formatDateTime(row.filingDeadline) }}</div>
          <div v-if="row.filingReference" class="cell-sub" :title="row.filingReference">{{ row.filingReference }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="operatorName" label="登记人" width="100" />
      <el-table-column label="操作" width="390" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.status === 'pending_approval' && isAdmin" type="success" link :icon="Check" @click="approve(row)">通过</el-button>
          <el-button v-if="row.status === 'pending_approval' && isAdmin" type="danger" link :icon="Close" @click="reject(row)">驳回</el-button>
          <el-button v-if="canFile(row)" type="warning" link :icon="DocumentChecked" @click="openFiling(row)">登记备案</el-button>
          <el-button v-if="row.status === 'approved' && canOperate(row) && canStart(row)" type="primary" link :icon="VideoPlay" @click="start(row)">开始停运</el-button>
          <el-button v-if="row.stationWide && row.supplementalMonitoringStatus !== 'not_required'" type="warning" link :icon="Files" @click="supplementaryRef.open(row)">{{ row.supplementalMonitoringStatus === 'pending' ? '补充监测' : '补测记录' }}</el-button>
          <el-button v-if="row.status === 'active' && canOperate(row) && row.supplementalMonitoringStatus !== 'pending'" type="primary" link :icon="CircleCheck" @click="openRecovery(row)">恢复验证</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pagination"><el-pagination v-model:current-page="filters.page" :page-size="filters.size" :total="total" background layout="total, prev, pager, next" @current-change="load" /></div>

    <el-dialog v-model="createVisible" title="登记设备运行事件" width="760px" destroy-on-close>
      <el-form ref="createFormRef" :model="form" :rules="formRules" label-width="105px">
        <el-form-item label="事件类型" prop="eventType">
          <el-radio-group v-model="form.eventType" class="event-type-group">
            <el-radio-button v-for="item in eventTypes" :key="item.value" :value="item.value">{{ item.label }}</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="设备" prop="deviceId"><el-select v-model="form.deviceId" filterable style="width: 100%"><el-option v-for="item in devices" :key="item.id" :label="item.name" :value="item.id" /></el-select></el-form-item>
          <el-form-item label="关联任务"><el-input-number v-model="form.taskId" :min="1" controls-position="right" style="width: 100%" /></el-form-item>
          <template v-if="form.eventType === 'planned_shutdown'">
            <el-form-item label="计划开始" prop="plannedStart"><el-date-picker v-model="form.plannedStart" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width: 100%" /></el-form-item>
            <el-form-item label="计划结束" prop="plannedEnd"><el-date-picker v-model="form.plannedEnd" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width: 100%" /></el-form-item>
          </template>
          <el-form-item v-else label="实际开始" prop="actualStart"><el-date-picker v-model="form.actualStart" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width: 100%" /></el-form-item>
          <template v-if="canRegisterStationWide">
            <el-form-item label="停运范围"><el-checkbox v-model="form.stationWide" :true-value="1" :false-value="0">地表水站整站停止监测</el-checkbox></el-form-item>
            <el-form-item v-if="form.stationWide" label="中断原因" required>
              <el-select v-model="form.interruptionCause" style="width: 100%"><el-option v-for="item in interruptionCauses" :key="item.value" :label="item.label" :value="item.value" /></el-select>
            </el-form-item>
          </template>
          <template v-if="requiresSubstitute(form.eventType)">
            <el-form-item label="仪器名称" prop="substituteName"><el-input v-model="form.substituteName" /></el-form-item>
            <el-form-item label="型号"><el-input v-model="form.substituteModel" /></el-form-item>
            <el-form-item label="序列号"><el-input v-model="form.substituteSerial" /></el-form-item>
            <el-form-item label="MN"><el-input v-model="form.substituteMn" /></el-form-item>
          </template>
        </div>
        <el-form-item v-if="canRegisterStationWide && form.stationWide && form.interruptionCause === 'force_majeure'" label="豁免依据" required><el-input v-model="form.supplementalExemptionReason" type="textarea" :rows="2" placeholder="说明无法安全到达、无法采样等客观原因" /></el-form-item>
        <el-form-item label="原因" prop="reason"><el-input v-model="form.reason" type="textarea" :rows="3" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" :rows="2" /></el-form-item>
      </el-form>
      <div class="standard-note">计划停运须经运维主管审批；预计超过3天须先完成备案。地表水站整站停运须完成人工补充监测并经主管审核，恢复运行前还须关联对应质控记录。</div>
      <template #footer><el-button @click="createVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="saveCreate">保存</el-button></template>
    </el-dialog>

    <el-dialog v-model="recoveryVisible" title="恢复运行质控验证" width="620px" destroy-on-close>
      <div class="context-line"><strong>{{ recoveryTarget?.deviceName }}</strong><span>{{ eventTypeName(recoveryTarget?.eventType) }}</span><span>开始于 {{ formatDateTime(recoveryTarget?.actualStart) }}</span></div>
      <el-form label-width="105px">
        <el-form-item label="质控要求"><el-tag type="info">{{ expectedRecoveryPlanName }}</el-tag></el-form-item>
        <el-form-item label="质控记录" required>
          <el-select v-model="recoveryForm.qcRecordId" filterable placeholder="选择停运开始后的质控记录" style="width: 100%">
            <el-option v-for="item in recoveryQcRecords" :key="item.id" :label="qcLabel(item)" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="恢复时间"><el-date-picker v-model="recoveryForm.actualEnd" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width: 100%" /></el-form-item>
        <el-form-item label="恢复说明"><el-input v-model="recoveryForm.remark" type="textarea" :rows="3" /></el-form-item>
      </el-form>
      <div v-if="!recoveryQcRecords.length" class="empty-note">暂无符合要求的质控记录，请先在质控页面完成对应恢复核查。</div>
      <template #footer><el-button @click="recoveryVisible = false">取消</el-button><el-button type="primary" :disabled="!recoveryForm.qcRecordId" :loading="saving" @click="saveRecovery">提交验证</el-button></template>
    </el-dialog>

    <el-dialog v-model="filingVisible" title="登记主管部门备案" width="580px" destroy-on-close>
      <div class="context-line"><strong>{{ filingTarget?.deviceName }}</strong><span>{{ eventTypeName(filingTarget?.eventType) }}</span><span v-if="filingTarget?.filingDeadline">截止 {{ formatDateTime(filingTarget.filingDeadline) }}</span></div>
      <el-form ref="filingFormRef" :model="filingForm" :rules="filingRules" label-width="100px">
        <el-form-item label="备案编号" prop="reference"><el-input v-model="filingForm.reference" placeholder="备案文号、回执编号或凭证名称" /></el-form-item>
        <el-form-item label="备案时间" prop="filedAt"><el-date-picker v-model="filingForm.filedAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width: 100%" /></el-form-item>
        <el-form-item label="备案说明"><el-input v-model="filingForm.remark" type="textarea" :rows="3" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="filingVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="saveFiling">确认备案</el-button></template>
    </el-dialog>
    <SupplementaryMonitoring ref="supplementaryRef" @changed="refreshAll" />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Check, CircleCheck, Close, DocumentChecked, Files, Plus, VideoPlay } from '@element-plus/icons-vue'
import 'element-plus/es/components/radio-button/style/css'
import 'element-plus/es/components/radio-group/style/css'
import { createOperationEvent, fileOperationEvent, getOperationEvents, getQcRecords, recoverOperationEvent, reviewOperationEvent, startOperationEvent } from '../api'
import { useAuth } from '../utils/auth'
import { formatDateTime } from '../utils/format'
import SupplementaryMonitoring from './SupplementaryMonitoring.vue'

const props = defineProps({ devices: { type: Array, default: () => [] }, stations: { type: Array, default: () => [] } })
const emit = defineEmits(['changed'])
const { state: authState, isAdmin } = useAuth()
const eventTypes = [
  { label: '计划停运', value: 'planned_shutdown' },
  { label: '故障停运', value: 'fault_shutdown' },
  { label: '维修停运', value: 'maintenance_shutdown' },
  { label: '启用备用', value: 'backup_activation' },
  { label: '仪器更换', value: 'instrument_replacement' }
]
const interruptionCauses = [
  { label: '取水、供电等基础设施故障', value: 'infrastructure_failure' },
  { label: '水情复杂无法保证自动监测准确性', value: 'complex_water_condition' },
  { label: '水站升级改造', value: 'station_upgrade' },
  { label: '仪器或系统故障', value: 'instrument_failure' },
  { label: '计划维护', value: 'planned_maintenance' },
  { label: '不可抗力且无法人工采样', value: 'force_majeure' },
  { label: '其他原因', value: 'other' }
]
const rows = ref([]), total = ref(0), loading = ref(false), saving = ref(false)
const filters = reactive({ stationId: null, deviceId: null, eventType: '', status: '', filingStatus: '', page: 1, size: 20 })
const filteredDevices = computed(() => filters.stationId ? props.devices.filter(item => Number(item.stationId) === Number(filters.stationId)) : props.devices)
const createVisible = ref(false), createFormRef = ref(), form = reactive({})
const recoveryVisible = ref(false), recoveryTarget = ref(null), recoveryQcRecords = ref([]), recoveryForm = reactive({})
const filingVisible = ref(false), filingTarget = ref(null), filingFormRef = ref(), filingForm = reactive({})
const supplementaryRef = ref()
const nowValue = () => new Date(Date.now() - new Date().getTimezoneOffset() * 60000).toISOString().slice(0, 19)
const plusHours = hours => new Date(Date.now() + hours * 3600000 - new Date().getTimezoneOffset() * 60000).toISOString().slice(0, 19)
const userId = computed(() => authState.user?.userId ?? authState.user?.id)
const requiresSubstitute = type => type === 'backup_activation' || type === 'instrument_replacement'
const eventTypeName = value => eventTypes.find(item => item.value === value)?.label || value || '-'
const statusName = value => ({ pending_approval: '待审批', approved: '待开始', active: '停运中', closed: '已恢复', rejected: '已驳回' }[value] || value)
const statusTag = value => ({ pending_approval: 'warning', approved: 'primary', active: 'danger', closed: 'success', rejected: 'info' }[value] || 'info')
const approvalName = value => ({ pending: '待审批', approved: '已通过', rejected: '已驳回', not_required: '无需审批' }[value] || value)
const approvalTag = value => ({ pending: 'warning', approved: 'success', rejected: 'danger', not_required: 'info' }[value] || 'info')
const recoveryName = value => ({ pending: '待验证', pass: '通过', fail: '未通过' }[value] || value)
const recoveryTag = value => ({ pending: 'warning', pass: 'success', fail: 'danger' }[value] || 'info')
const filingName = value => ({ pending: '待备案', overdue: '已逾期', filed: '已备案', not_required: '无需备案' }[value] || value)
const filingTag = value => ({ pending: 'warning', overdue: 'danger', filed: 'success', not_required: 'info' }[value] || 'info')
const supplementalName = value => ({ pending: '待补测', completed: '已完成', exempt: '已豁免', not_required: '无需补测' }[value] || value || '-')
const supplementalTag = value => ({ pending: 'warning', completed: 'success', exempt: 'info', not_required: 'info' }[value] || 'info')
const durationName = hours => hours === null || hours === undefined ? '-' : hours < 24 ? `${hours}小时` : `${Math.floor(hours / 24)}天${hours % 24}小时`
const canOperate = row => isAdmin.value || Number(row.operatorId) === Number(userId.value)
const canStart = row => !row.filingRequired || row.filingStatus === 'filed'
const canFile = row => isAdmin.value && row.filingRequired && row.filingStatus !== 'filed' && (row.eventType !== 'planned_shutdown' || row.approvalStatus === 'approved')
const createDevice = computed(() => props.devices.find(item => Number(item.id) === Number(form.deviceId)))
const canRegisterStationWide = computed(() => ['planned_shutdown', 'fault_shutdown', 'maintenance_shutdown'].includes(form.eventType) && createDevice.value?.monitoringMode === 'surface_water')
const selectedDevice = computed(() => props.devices.find(item => Number(item.id) === Number(recoveryTarget.value?.deviceId)))
const isWaterDevice = computed(() => `${selectedDevice.value?.monitoringMode || ''} ${selectedDevice.value?.type || ''}`.toLowerCase().includes('water') || `${selectedDevice.value?.monitoringMode || ''} ${selectedDevice.value?.type || ''}`.includes('水'))
const expectedRecoveryPlan = computed(() => isWaterDevice.value ? 'water_restart_verification' : 'air_maintenance_verification')
const expectedRecoveryPlanName = computed(() => isWaterDevice.value ? '停运恢复质控核查（HJ 915.3-2024）' : '维护后校准与恢复确认（HJ 817/HJ 818）')
const qcLabel = item => `#${item.id} ${item.planName} · ${formatDateTime(item.performedAt)} · ${recoveryName(item.result)}`

const validatePlannedStart = (_, value, callback) => form.eventType === 'planned_shutdown' && !value ? callback(new Error('请选择计划开始时间')) : callback()
const validatePlannedEnd = (_, value, callback) => form.eventType === 'planned_shutdown' && !value ? callback(new Error('请选择计划结束时间')) : callback()
const validateActualStart = (_, value, callback) => form.eventType !== 'planned_shutdown' && !value ? callback(new Error('请选择实际开始时间')) : callback()
const validateSubstituteName = (_, value, callback) => requiresSubstitute(form.eventType) && !value?.trim() ? callback(new Error('请输入备用或更换仪器名称')) : callback()
const formRules = {
  eventType: [{ required: true, message: '请选择事件类型', trigger: 'change' }],
  deviceId: [{ required: true, message: '请选择设备', trigger: 'change' }],
  reason: [{ required: true, message: '请输入原因', trigger: 'blur' }],
  plannedStart: [{ validator: validatePlannedStart, trigger: 'change' }],
  plannedEnd: [{ validator: validatePlannedEnd, trigger: 'change' }],
  actualStart: [{ validator: validateActualStart, trigger: 'change' }],
  substituteName: [{ validator: validateSubstituteName, trigger: 'blur' }]
}
const filingRules = { reference: [{ required: true, message: '请输入备案编号或凭证', trigger: 'blur' }], filedAt: [{ required: true, message: '请选择备案时间', trigger: 'change' }] }

const load = async () => { loading.value = true; try { const res = await getOperationEvents(filters); rows.value = res.data?.records || []; total.value = res.data?.total || 0 } finally { loading.value = false } }
const search = () => { filters.page = 1; load() }
const focus = (status = '', filingStatus = '') => { Object.assign(filters, { status, filingStatus, page: 1 }); load() }
const refreshAll = async () => { await load(); emit('changed') }
const openCreate = () => { Object.assign(form, { deviceId: null, taskId: null, eventType: 'fault_shutdown', stationWide: 0, interruptionCause: '', supplementalExemptionReason: '', reason: '', plannedStart: plusHours(24), plannedEnd: plusHours(48), actualStart: nowValue(), substituteName: '', substituteMn: '', substituteModel: '', substituteSerial: '', remark: '' }); createVisible.value = true }
const saveCreate = async () => { await createFormRef.value.validate(); if (requiresSubstitute(form.eventType) && !form.substituteSerial?.trim() && !form.substituteMn?.trim()) return ElMessage.warning('请填写备用或更换仪器的序列号或MN'); if (canRegisterStationWide.value && form.stationWide && !form.interruptionCause) return ElMessage.warning('请选择整站监测中断原因'); if (form.stationWide && form.interruptionCause === 'force_majeure' && !form.supplementalExemptionReason?.trim()) return ElMessage.warning('请填写不可抗力无法人工采样的豁免依据'); const payload = { ...form }; if (!canRegisterStationWide.value) Object.assign(payload, { stationWide: 0, interruptionCause: '', supplementalExemptionReason: '' }); saving.value = true; try { await createOperationEvent(payload); ElMessage.success(form.eventType === 'planned_shutdown' ? '计划停运申请已提交' : '设备运行事件已登记'); createVisible.value = false; await refreshAll() } finally { saving.value = false } }
const approve = async row => { await ElMessageBox.confirm('确认批准该计划停运申请？超过3天的计划仍须在开始前完成备案。', '审批计划停运', { type: 'warning' }); await reviewOperationEvent(row.id, 'approved', '同意按计划实施，恢复前须完成质控验证'); ElMessage.success('计划停运已批准'); await refreshAll() }
const reject = async row => { const { value } = await ElMessageBox.prompt('请填写驳回原因', '驳回计划停运', { inputType: 'textarea', inputValidator: value => value?.trim() ? true : '驳回原因不能为空' }); await reviewOperationEvent(row.id, 'rejected', value.trim()); ElMessage.success('计划停运已驳回'); await refreshAll() }
const start = async row => { await ElMessageBox.confirm('确认设备已经开始停运？实际开始时间将记录为当前时间。', '开始停运', { type: 'warning' }); await startOperationEvent(row.id, nowValue()); ElMessage.success('已记录设备实际停运'); await refreshAll() }
const openRecovery = async row => { recoveryTarget.value = row; Object.assign(recoveryForm, { qcRecordId: null, actualEnd: nowValue(), remark: '' }); const res = await getQcRecords({ deviceId: row.deviceId, page: 1, size: 100 }); recoveryQcRecords.value = (res.data?.records || []).filter(item => item.planCode === expectedRecoveryPlan.value && item.performedAt >= row.actualStart); recoveryVisible.value = true }
const saveRecovery = async () => { saving.value = true; try { const res = await recoverOperationEvent(recoveryTarget.value.id, recoveryForm); if (res.data?.recoveryResult === 'pass') { ElMessage.success('恢复质控通过，设备运行事件已闭环'); recoveryVisible.value = false } else { ElMessage.warning('恢复质控未通过，设备仍保持停运状态'); recoveryVisible.value = false }; await refreshAll() } finally { saving.value = false } }
const openFiling = row => { filingTarget.value = row; Object.assign(filingForm, { reference: '', filedAt: nowValue(), remark: '' }); filingVisible.value = true }
const saveFiling = async () => { await filingFormRef.value.validate(); saving.value = true; try { await fileOperationEvent(filingTarget.value.id, filingForm); ElMessage.success('备案信息已登记'); filingVisible.value = false; await refreshAll() } finally { saving.value = false } }

defineExpose({ load, focus })
onMounted(load)
</script>

<style scoped>
.toolbar { display: flex; align-items: center; gap: 10px; padding: 12px 16px; overflow-x: auto; background: #fff; border: 1px solid #ebeef5; border-bottom: 0; }
.push-right { margin-left: auto; flex: 0 0 auto; }
.operation-table { width: 100%; border: 1px solid #ebeef5; }
.item-name { color: #303133; font-weight: 600; }
.cell-sub { margin-top: 3px; overflow: hidden; color: #909399; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.pagination { display: flex; justify-content: flex-end; padding: 16px; background: #fff; border: 1px solid #ebeef5; border-top: 0; }
.form-grid { display: grid; grid-template-columns: 1fr 1fr; column-gap: 18px; }
.standard-note, .empty-note { padding: 10px 12px; background: #f5f7fa; color: #606266; font-size: 13px; line-height: 1.6; }
.empty-note { margin-top: 8px; color: #e6a23c; }
.context-line { display: flex; align-items: center; gap: 16px; margin-bottom: 18px; padding: 10px 12px; background: #f5f7fa; color: #606266; }
.context-line strong { color: #303133; }
.event-type-group { display: flex; flex-wrap: wrap; }
@media (max-width: 900px) { .form-grid { grid-template-columns: 1fr; } }
</style>
