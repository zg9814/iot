<template>
  <div class="qc-page">
    <div class="page-head">
      <div>
        <h2>质量控制</h2>
        <div class="head-note">HJ 915.3-2024 · HJ 817-2018 · HJ 818-2018</div>
      </div>
      <div class="head-actions">
        <el-button :icon="Refresh" @click="refreshCurrent">刷新</el-button>
        <el-button v-if="userRole !== 'analyst'" type="primary" :icon="Plus" @click="openRecord()">登记质控</el-button>
      </div>
    </div>

    <div class="summary-strip">
      <button class="summary-item danger" :class="{ active: dueFilter === 'failed' }" @click="dueFilter='failed'">
        <span>未通过</span><strong>{{ due.failed || 0 }}</strong>
      </button>
      <button class="summary-item danger" :class="{ active: dueFilter === 'overdue' }" @click="dueFilter='overdue'">
        <span>逾期</span><strong>{{ due.overdue || 0 }}</strong>
      </button>
      <button class="summary-item warning" :class="{ active: dueFilter === 'due_soon' }" @click="dueFilter='due_soon'">
        <span>7天内到期</span><strong>{{ due.dueSoon || 0 }}</strong>
      </button>
      <button class="summary-item" :class="{ active: dueFilter === '' }" @click="dueFilter=''">
        <span>全部待办</span><strong>{{ due.alerts || 0 }}</strong>
      </button>
    </div>

    <el-tabs v-model="activeTab" @tab-change="tabChanged">
      <el-tab-pane label="质控计划" name="due">
        <div class="toolbar">
          <el-select v-model="dueDeviceId" clearable filterable placeholder="筛选设备" style="width: 210px">
            <el-option v-for="item in devices" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
          <el-checkbox v-model="includeOk" @change="loadDue">显示未到期项目</el-checkbox>
        </div>
        <el-table v-loading="dueLoading" :data="filteredDueItems" stripe class="qc-table">
          <el-table-column label="状态" width="95" fixed="left">
            <template #default="{ row }"><el-tag :type="dueTag(row.status)" size="small">{{ dueName(row.status) }}</el-tag></template>
          </el-table-column>
          <el-table-column prop="stationName" label="站点" min-width="130" />
          <el-table-column prop="deviceName" label="设备" min-width="150" />
          <el-table-column label="质控项目" min-width="190">
            <template #default="{ row }"><div class="item-name">{{ row.planName }}</div><div class="cell-sub">{{ row.standardCode }}</div></template>
          </el-table-column>
          <el-table-column label="因子" width="130">
            <template #default="{ row }">{{ row.factorName }}<div class="cell-sub">{{ row.factorCode }}</div></template>
          </el-table-column>
          <el-table-column label="周期" width="100"><template #default="{ row }">{{ frequencyName(row.frequencyHours) }}</template></el-table-column>
          <el-table-column label="最近执行" width="170"><template #default="{ row }">{{ formatDateTime(row.lastPerformedAt) }}</template></el-table-column>
          <el-table-column label="下次到期" width="170"><template #default="{ row }"><span :class="{ 'danger-text': ['failed','overdue'].includes(row.status) }">{{ row.nextDueAt ? formatDateTime(row.nextDueAt) : '尚无记录' }}</span></template></el-table-column>
          <el-table-column label="操作" width="110" fixed="right"><template #default="{ row }"><el-button v-if="userRole !== 'analyst'" type="primary" link :icon="EditPen" @click="openRecord(row)">登记</el-button><span v-else>-</span></template></el-table-column>
        </el-table>
        <el-empty v-if="!dueLoading && filteredDueItems.length === 0" description="当前筛选条件下无质控计划" />
      </el-tab-pane>

      <el-tab-pane label="质控记录" name="records">
        <div class="toolbar">
          <el-select v-model="recordFilters.deviceId" clearable filterable placeholder="设备" style="width:210px" @change="searchRecords">
            <el-option v-for="item in devices" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
          <el-select v-model="recordFilters.result" clearable placeholder="判定结果" style="width:140px" @change="searchRecords">
            <el-option label="通过" value="pass" /><el-option label="未通过" value="fail" /><el-option label="待判定" value="pending" />
          </el-select>
          <el-button type="primary" :icon="Search" @click="searchRecords">查询</el-button>
        </div>
        <el-table v-loading="recordLoading" :data="records" stripe class="qc-table">
          <el-table-column label="执行时间" width="170"><template #default="{ row }">{{ formatDateTime(row.performedAt) }}</template></el-table-column>
          <el-table-column prop="stationName" label="站点" min-width="120" />
          <el-table-column prop="deviceName" label="设备" min-width="140" />
          <el-table-column label="质控项目" min-width="180"><template #default="{ row }"><div class="item-name">{{ row.planName }}</div><div class="cell-sub">{{ row.standardCode }}</div></template></el-table-column>
          <el-table-column label="来源" width="105"><template #default="{ row }"><el-tooltip :content="row.sourceQn ? `QN: ${row.sourceQn}` : ''" :disabled="!row.sourceQn"><el-tag :type="row.recordSource === 'hj212' ? 'primary' : 'info'" size="small">{{ sourceName(row.recordSource) }}</el-tag></el-tooltip></template></el-table-column>
          <el-table-column label="因子" width="125"><template #default="{ row }">{{ row.factorName || row.factorCode }}</template></el-table-column>
          <el-table-column label="标准值 / 实测值" width="155" align="right"><template #default="{ row }">{{ valuePairText(row) }}</template></el-table-column>
          <el-table-column label="计算结果" width="130" align="right"><template #default="{ row }">{{ metricText(row) }}</template></el-table-column>
          <el-table-column label="允许范围" width="145"><template #default="{ row }">{{ acceptanceText(row) }}</template></el-table-column>
          <el-table-column label="24h漂移" width="125"><template #default="{ row }"><span v-if="row.driftResult" :class="{ 'danger-text': row.driftResult === 'fail' }">{{ driftText(row) }}</span><span v-else>-</span></template></el-table-column>
          <el-table-column label="判定" width="90"><template #default="{ row }"><el-tag :type="resultTag(row.result)" size="small">{{ resultName(row.result) }}</el-tag></template></el-table-column>
          <el-table-column label="操作人" width="100"><template #default="{ row }">{{ row.operatorName || (row.recordSource === 'hj212' ? '设备自动' : '-') }}</template></el-table-column>
          <el-table-column prop="correctiveAction" label="整改措施" min-width="150" show-overflow-tooltip />
          <el-table-column label="任务" width="110" fixed="right"><template #default="{ row }"><el-button v-if="row.taskId" type="primary" link @click="openTask">查看 #{{ row.taskId }}</el-button><el-button v-else-if="row.result === 'fail' && canCreateTask && userRole !== 'user'" type="warning" link :icon="Tools" @click="generateTask(row)">生成任务</el-button><span v-else>-</span></template></el-table-column>
        </el-table>
        <div class="pagination"><el-pagination v-model:current-page="recordFilters.page" :page-size="recordFilters.size" background layout="total, prev, pager, next" :total="recordTotal" @current-change="loadRecords" /></div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="recordVisible" title="登记质控记录" width="760px" destroy-on-close>
      <el-form ref="recordFormRef" :model="recordForm" :rules="recordRules" label-width="105px">
        <div class="form-grid">
          <el-form-item label="设备" prop="deviceId">
            <el-select v-model="recordForm.deviceId" filterable style="width:100%" @change="deviceChanged"><el-option v-for="item in devices" :key="item.id" :label="item.name" :value="item.id" /></el-select>
          </el-form-item>
          <el-form-item label="质控项目" prop="planCode">
            <el-select v-model="recordForm.planCode" filterable style="width:100%" @change="planChanged"><el-option v-for="item in plans" :key="item.code" :label="item.name" :value="item.code" /></el-select>
          </el-form-item>
          <el-form-item label="监测因子" prop="factorCode">
            <el-select v-model="recordForm.factorCode" filterable style="width:100%"><el-option v-for="code in selectedPlan?.factorCodes || []" :key="code" :label="factorName(code)" :value="code" /></el-select>
          </el-form-item>
          <el-form-item label="执行时间" prop="performedAt"><el-date-picker v-model="recordForm.performedAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width:100%" /></el-form-item>
        </div>

        <div v-if="selectedPlan" class="plan-info">
          <div><strong>{{ selectedPlan.standardCode }}</strong> · {{ frequencyName(selectedPlan.frequencyHours) }}</div>
          <div>{{ selectedPlan.acceptanceDescription }}</div>
          <div v-if="selectedPlan.minIntervalHours">常规执行间隔不少于 {{ selectedPlan.minIntervalHours / 24 }} 天；失败复测不受此限制</div>
        </div>

        <template v-if="['correlation', 'two_point'].includes(selectedPlan?.comparisonMode)">
          <el-form-item :label="selectedPlan?.comparisonMode === 'two_point' ? '两点数据' : '四点数据'" required>
            <el-table :data="recordForm.points" size="small" border style="width:100%">
              <el-table-column prop="label" label="浓度点" width="100" />
              <el-table-column label="标准值"><template #default="{ row }"><el-input-number v-model="row.expectedValue" :precision="6" controls-position="right" style="width:100%" /></template></el-table-column>
              <el-table-column label="测量值"><template #default="{ row }"><el-input-number v-model="row.measuredValue" :precision="6" controls-position="right" style="width:100%" /></template></el-table-column>
            </el-table>
          </el-form-item>
        </template>
        <template v-else>
          <div class="form-grid">
            <el-form-item v-if="isDailyWaterStandard" label="核查上限 IC" required><el-input-number v-model="recordForm.checkUpperLimit" :min="0" :precision="6" controls-position="right" style="width:100%" /></el-form-item>
            <el-form-item v-if="selectedPlan?.comparisonMode !== 'direct'" label="标准/参考值"><el-input-number v-model="recordForm.expectedValue" :precision="6" controls-position="right" style="width:100%" /></el-form-item>
            <el-form-item :label="selectedPlan?.comparisonMode === 'direct' ? '质控结果' : '仪器测量值'"><el-input-number v-model="recordForm.measuredValue" :precision="6" controls-position="right" style="width:100%" /></el-form-item>
            <el-form-item label="允许下限"><el-input-number v-model="recordForm.acceptanceLower" :precision="6" controls-position="right" style="width:100%" placeholder="采用标准默认值" /></el-form-item>
            <el-form-item label="允许上限"><el-input-number v-model="recordForm.acceptanceUpper" :precision="6" controls-position="right" style="width:100%" placeholder="采用标准默认值" /></el-form-item>
          </div>
        </template>
        <el-form-item label="人工判定">
          <el-segmented v-model="recordForm.result" :options="manualResultOptions" />
          <el-text type="info" size="small" style="margin-left:10px">有数值和限值时由系统自动判定</el-text>
        </el-form-item>
        <el-form-item label="整改措施"><el-input v-model="recordForm.correctiveAction" type="textarea" :rows="2" placeholder="未通过时填写原因排查、维护或校准措施" /></el-form-item>
        <el-form-item label="复测情况"><el-input v-model="recordForm.retestResult" placeholder="可在整改后补充复测说明" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="recordForm.remark" type="textarea" :rows="2" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="recordVisible=false">取消</el-button><el-button type="primary" :loading="saving" @click="saveRecord">保存记录</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { EditPen, Plus, Refresh, Search, Tools } from '@element-plus/icons-vue'
import { createQcRecord, createQcTask, getDeviceAll, getFactorAll, getQcDue, getQcPlans, getQcRecords } from '../api'
import { formatDateTime } from '../utils/format'
import { useAuth } from '../utils/auth'

const router = useRouter()
const { isAdmin, userRole, canCreateTask } = useAuth()

const activeTab = ref('due')
const devices = ref([])
const factors = ref([])
const due = ref({ items: [] })
const dueLoading = ref(false)
const dueFilter = ref('')
const dueDeviceId = ref(null)
const includeOk = ref(false)
const records = ref([])
const recordTotal = ref(0)
const recordLoading = ref(false)
const recordFilters = reactive({ deviceId: null, result: '', page: 1, size: 20 })
const recordVisible = ref(false)
const saving = ref(false)
const plans = ref([])
const recordFormRef = ref()
const localDateTime = () => new Date(Date.now() - new Date().getTimezoneOffset() * 60000).toISOString().slice(0, 19)
const emptyRecord = () => ({ deviceId: null, planCode: '', factorCode: '', performedAt: localDateTime(), expectedValue: null, measuredValue: null, acceptanceLower: null, acceptanceUpper: null, checkUpperLimit: null, result: '', correctiveAction: '', retestResult: '', remark: '', points: pointRows() })
const recordForm = reactive(emptyRecord())
const recordRules = { deviceId: [{ required: true, message: '请选择设备', trigger: 'change' }], planCode: [{ required: true, message: '请选择质控项目', trigger: 'change' }], factorCode: [{ required: true, message: '请选择监测因子', trigger: 'change' }], performedAt: [{ required: true, message: '请选择执行时间', trigger: 'change' }] }
const manualResultOptions = [{ label: '自动/待判', value: '' }, { label: '通过', value: 'pass' }, { label: '未通过', value: 'fail' }]
const selectedPlan = computed(() => plans.value.find(item => item.code === recordForm.planCode))
const isDailyWaterStandard = computed(() => ['water_low_standard', 'water_high_standard'].includes(recordForm.planCode))
const filteredDueItems = computed(() => (due.value.items || []).filter(item => (!dueFilter.value || item.status === dueFilter.value) && (!dueDeviceId.value || item.deviceId === dueDeviceId.value)))

function pointRows(labels = ['零点', '低点', '中点', '高点']) { return labels.map(label => ({ label, expectedValue: null, measuredValue: null })) }
const factorName = code => { const item = factors.value.find(f => f.code === code); return item ? `${item.name} (${code})` : code }
const frequencyName = hours => hours === 0 ? '触发时执行' : hours === 24 ? '每日' : hours === 168 ? '每周' : hours === 720 ? '每月' : hours === 2160 ? '每季度' : hours === 4380 ? '每半年' : `${hours}小时`
const dueName = value => ({ failed: '未通过', overdue: '逾期', due_soon: '即将到期', ok: '未到期' }[value] || value)
const dueTag = value => value === 'failed' || value === 'overdue' ? 'danger' : value === 'due_soon' ? 'warning' : 'success'
const resultName = value => ({ pass: '通过', fail: '未通过', pending: '待判定' }[value] || value)
const resultTag = value => value === 'pass' ? 'success' : value === 'fail' ? 'danger' : 'warning'
const sourceName = value => value === 'hj212' ? 'HJ212上报' : '人工登记'
const valuePairText = row => {
  const expected = row.expectedValue === null || row.expectedValue === undefined ? '-' : row.expectedValue
  const measured = row.measuredValue === null || row.measuredValue === undefined ? '-' : row.measuredValue
  return `${expected} / ${measured}`
}
const metricText = row => row.calculatedValue === null || row.calculatedValue === undefined ? '-' : `${Number(row.calculatedValue).toFixed(row.metricUnit === 'r' ? 4 : 3)} ${row.metricUnit || ''}`
const acceptanceText = row => {
  if (row.acceptanceLower !== null && row.acceptanceLower !== undefined && row.acceptanceUpper !== null && row.acceptanceUpper !== undefined) return `${row.acceptanceLower} ~ ${row.acceptanceUpper} ${row.metricUnit || ''}`
  if (row.acceptanceLower !== null && row.acceptanceLower !== undefined) return `≥ ${row.acceptanceLower} ${row.metricUnit || ''}`
  if (row.acceptanceUpper !== null && row.acceptanceUpper !== undefined) return `≤ ${row.acceptanceUpper} ${row.metricUnit || ''}`
  return '人工判定'
}
const driftText = row => row.driftResult === 'pending' ? '首日待比较' : `${Number(row.driftValue).toFixed(2)}% / ${row.driftResult === 'pass' ? '通过' : '未通过'}`

const loadDue = async () => {
  dueLoading.value = true
  try { const res = await getQcDue({ days: 7, includeOk: includeOk.value }); due.value = res.data || { items: [] } } finally { dueLoading.value = false }
}
const loadRecords = async () => {
  recordLoading.value = true
  try { const res = await getQcRecords(recordFilters); records.value = res.data?.records || []; recordTotal.value = res.data?.total || 0 } finally { recordLoading.value = false }
}
const searchRecords = () => { recordFilters.page = 1; loadRecords() }
const tabChanged = name => { if (name === 'records') loadRecords(); else loadDue() }
const refreshCurrent = () => activeTab.value === 'records' ? loadRecords() : loadDue()
const openTask = () => router.push('/task')
const generateTask = row => {
  ElMessageBox.confirm('将该未通过质控记录生成校准质控任务？', '生成运维任务', {
    type: 'warning',
    confirmButtonText: '生成任务'
  }).then(async () => {
    const res = await createQcTask(row.id)
    row.taskId = res.data?.id
    ElMessage.success(`运维任务已就绪：${res.data?.title || ''}`)
  }).catch(() => {})
}

const openRecord = async row => {
  Object.assign(recordForm, emptyRecord(), row ? { deviceId: row.deviceId, planCode: row.planCode, factorCode: row.factorCode } : {})
  plans.value = []
  if (recordForm.deviceId) {
    const res = await getQcPlans({ deviceId: recordForm.deviceId })
    plans.value = res.data || []
    planChanged(false)
  }
  recordVisible.value = true
}
const deviceChanged = async () => {
  recordForm.planCode = ''; recordForm.factorCode = ''; plans.value = []
  if (!recordForm.deviceId) return
  const res = await getQcPlans({ deviceId: recordForm.deviceId })
  plans.value = res.data || []
}
const planChanged = resetFactor => {
  if (resetFactor !== false) recordForm.factorCode = ''
  recordForm.expectedValue = null; recordForm.measuredValue = null
  recordForm.acceptanceLower = selectedPlan.value?.acceptanceLower ?? null
  recordForm.acceptanceUpper = selectedPlan.value?.acceptanceUpper ?? null
  recordForm.checkUpperLimit = null
  recordForm.points = selectedPlan.value?.comparisonMode === 'two_point' ? pointRows(['低浓度', '高浓度']) : pointRows()
}
const saveRecord = async () => {
  await recordFormRef.value.validate()
  if (isDailyWaterStandard.value && (!recordForm.checkUpperLimit || recordForm.checkUpperLimit <= 0)) return ElMessage.warning('请填写标样核查上限值 IC')
  if (['correlation', 'two_point'].includes(selectedPlan.value?.comparisonMode) && recordForm.points.some(item => item.expectedValue === null || item.measuredValue === null)) return ElMessage.warning('请填写完整的校正点数据')
  saving.value = true
  try {
    const res = await createQcRecord(recordForm)
    const result = res.data?.result
    ElMessage({ type: result === 'fail' ? 'warning' : 'success', message: result === 'fail' ? '记录已保存，结果未通过并保留为待整改' : '质控记录已保存' })
    recordVisible.value = false
    await Promise.all([loadDue(), activeTab.value === 'records' ? loadRecords() : Promise.resolve()])
  } finally { saving.value = false }
}

onMounted(async () => {
  const [deviceRes, factorRes] = await Promise.all([getDeviceAll(), getFactorAll()])
  devices.value = deviceRes.data || []
  factors.value = factorRes.data || []
  await loadDue()
})
</script>

<style scoped>
.qc-page { max-width: 1500px; margin: 0 auto; }
.page-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 16px; }
.page-head h2 { margin: 0; color: #303133; font-size: 22px; letter-spacing: 0; }
.head-note { margin-top: 4px; color: #909399; font-size: 13px; }
.head-actions { display: flex; gap: 8px; }
.summary-strip { display: grid; grid-template-columns: repeat(4, minmax(130px, 1fr)); margin-bottom: 16px; background: #fff; border: 1px solid #ebeef5; }
.summary-item { display: flex; align-items: center; justify-content: space-between; min-height: 68px; padding: 0 22px; border: 0; border-right: 1px solid #ebeef5; background: #fff; color: #606266; cursor: pointer; font-size: 14px; }
.summary-item:last-child { border-right: 0; }
.summary-item strong { color: #303133; font-size: 24px; }
.summary-item.danger strong { color: #f56c6c; }
.summary-item.warning strong { color: #e6a23c; }
.summary-item.active { box-shadow: inset 0 -3px #409eff; }
.toolbar { display: flex; align-items: center; gap: 12px; padding: 12px 16px; background: #fff; border: 1px solid #ebeef5; border-bottom: 0; }
.qc-table { width: 100%; border: 1px solid #ebeef5; }
.item-name { font-weight: 600; color: #303133; }
.cell-sub { margin-top: 3px; color: #909399; font-size: 12px; }
.danger-text { color: #f56c6c; font-weight: 600; }
.pagination { display: flex; justify-content: flex-end; padding: 16px; background: #fff; border: 1px solid #ebeef5; border-top: 0; }
.form-grid { display: grid; grid-template-columns: 1fr 1fr; column-gap: 18px; }
.plan-info { margin: 0 0 18px 105px; padding: 10px 12px; background: #f5f7fa; color: #606266; font-size: 13px; line-height: 1.7; }
@media (max-width: 900px) { .summary-strip { grid-template-columns: repeat(2, 1fr); } .form-grid { grid-template-columns: 1fr; } }
</style>
