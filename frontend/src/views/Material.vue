<template>
  <div class="material-page">
    <div class="page-head">
      <div>
        <h2>物资台账</h2>
        <div class="head-note">标准物质、试剂、耗材与备件</div>
      </div>
      <div class="head-actions">
        <el-button :icon="Refresh" @click="loadAll">刷新</el-button>
        <el-button v-if="isAdmin" type="primary" :icon="Plus" @click="openEditor()">新增物资</el-button>
      </div>
    </div>

    <div class="summary-strip">
      <button class="summary-item" :class="{ active: filters.status === '' }" @click="setStatus('')">
        <span>在用物资</span><strong>{{ summary.total || 0 }}</strong>
      </button>
      <button class="summary-item danger" :class="{ active: filters.status === 'out_of_stock' }" @click="setStatus('out_of_stock')">
        <span>缺货</span><strong>{{ summary.outOfStock || 0 }}</strong>
      </button>
      <button class="summary-item warning" :class="{ active: filters.status === 'low_stock' }" @click="setStatus('low_stock')">
        <span>低库存</span><strong>{{ summary.lowStock || 0 }}</strong>
      </button>
      <button class="summary-item warning" :class="{ active: filters.status === 'expiring' }" @click="setStatus('expiring')">
        <span>30天内到期</span><strong>{{ summary.expiring || 0 }}</strong>
      </button>
      <button class="summary-item danger" :class="{ active: filters.status === 'expired' }" @click="setStatus('expired')">
        <span>已过期</span><strong>{{ summary.expired || 0 }}</strong>
      </button>
    </div>

    <div class="toolbar">
      <el-input v-model="filters.keyword" clearable placeholder="名称、批号或证书编号" style="width: 230px" @keyup.enter="search">
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
      <el-select v-model="filters.category" clearable placeholder="物资类别" style="width: 170px" @change="search">
        <el-option v-for="item in categories" :key="item.value" :label="item.label" :value="item.value" />
      </el-select>
      <el-select v-model="filters.stationId" clearable filterable placeholder="所属站点" style="width: 180px" @change="search">
        <el-option v-for="item in stations" :key="item.id" :label="item.name" :value="item.id" />
      </el-select>
      <el-checkbox v-if="isAdmin" v-model="filters.includeDisabled" @change="search">显示已停用</el-checkbox>
      <el-button type="primary" :icon="Search" @click="search">查询</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" stripe class="material-table">
      <el-table-column label="物资" min-width="180" fixed="left">
        <template #default="{ row }">
          <div class="material-name">{{ row.name }}</div>
          <div class="cell-sub">{{ categoryName(row.category) }} · {{ row.specification || '未填规格' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="站点 / 设备" min-width="150">
        <template #default="{ row }">
          <div>{{ row.stationName || '-' }}</div>
          <div class="cell-sub">{{ row.deviceName || '通用物资' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="批号 / 证书" min-width="170">
        <template #default="{ row }">
          <div>{{ row.batchNo || '-' }}</div>
          <div class="cell-sub">{{ row.certificateNo || '无证书编号' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="库存" width="125" align="right">
        <template #default="{ row }">
          <div class="stock-value">{{ displayNumber(row.stockQuantity) }} {{ row.unit }}</div>
          <el-tag :type="stockTag(row.stockStatus)" size="small">{{ stockName(row.stockStatus) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="有效期" width="145">
        <template #default="{ row }">
          <div>{{ row.expiryDate || '长期有效' }}</div>
          <el-tag v-if="row.expiryStatus !== 'no_expiry'" :type="expiryTag(row.expiryStatus)" size="small">
            {{ expiryName(row) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="storageLocation" label="存放位置" min-width="130" show-overflow-tooltip />
      <el-table-column label="状态" width="85">
        <template #default="{ row }"><el-tag :type="row.enabled ? 'success' : 'info'" size="small">{{ row.enabled ? '在用' : '停用' }}</el-tag></template>
      </el-table-column>
      <el-table-column label="操作" width="250" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" :icon="Tickets" @click="openHistory(row)">流水</el-button>
          <el-button link type="success" :icon="Box" :disabled="!row.enabled" @click="openTransaction(row)">出入库</el-button>
          <el-button v-if="isAdmin" link :icon="Edit" @click="openEditor(row)">编辑</el-button>
          <el-button v-if="isAdmin && row.enabled" link type="danger" :icon="CircleClose" @click="disableRow(row)">停用</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pagination">
      <el-pagination v-model:current-page="filters.page" v-model:page-size="filters.size" background layout="total, prev, pager, next" :total="total" @current-change="loadList" />
    </div>

    <el-dialog v-model="editorVisible" :title="form.id ? '编辑物资' : '新增物资'" width="720px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="95px">
        <div class="form-grid">
          <el-form-item label="物资名称" prop="name"><el-input v-model="form.name" /></el-form-item>
          <el-form-item label="物资类别" prop="category"><el-select v-model="form.category" style="width:100%"><el-option v-for="item in categories" :key="item.value" :label="item.label" :value="item.value" /></el-select></el-form-item>
          <el-form-item label="规格型号"><el-input v-model="form.specification" /></el-form-item>
          <el-form-item label="计量单位" prop="unit"><el-input v-model="form.unit" placeholder="瓶、支、个、L" /></el-form-item>
          <el-form-item label="所属站点"><el-select v-model="form.stationId" clearable filterable style="width:100%" @change="stationChanged"><el-option v-for="item in stations" :key="item.id" :label="item.name" :value="item.id" /></el-select></el-form-item>
          <el-form-item label="关联设备"><el-select v-model="form.deviceId" clearable filterable style="width:100%"><el-option v-for="item in filteredDevices" :key="item.id" :label="item.name" :value="item.id" /></el-select></el-form-item>
          <el-form-item label="批号"><el-input v-model="form.batchNo" /></el-form-item>
          <el-form-item label="证书编号"><el-input v-model="form.certificateNo" /></el-form-item>
          <el-form-item label="生产厂家"><el-input v-model="form.manufacturer" /></el-form-item>
          <el-form-item label="有效期"><el-date-picker v-model="form.expiryDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
          <el-form-item v-if="!form.id" label="初始库存"><el-input-number v-model="form.stockQuantity" :min="0" :precision="4" controls-position="right" style="width:100%" /></el-form-item>
          <el-form-item label="库存下限"><el-input-number v-model="form.minStock" :min="0" :precision="4" controls-position="right" style="width:100%" /></el-form-item>
          <el-form-item label="存放位置"><el-input v-model="form.storageLocation" /></el-form-item>
          <el-form-item label="备注"><el-input v-model="form.remark" /></el-form-item>
        </div>
      </el-form>
      <template #footer><el-button @click="editorVisible=false">取消</el-button><el-button type="primary" :loading="saving" @click="saveMaterial">保存</el-button></template>
    </el-dialog>

    <el-dialog v-model="transactionVisible" title="登记库存流水" width="520px" destroy-on-close>
      <div class="transaction-current">{{ current?.name }}：当前 {{ displayNumber(current?.stockQuantity) }} {{ current?.unit }}</div>
      <el-form :model="transaction" label-width="90px">
        <el-form-item label="操作类型">
          <el-segmented v-model="transaction.type" :options="transactionOptions" block />
        </el-form-item>
        <el-form-item :label="transaction.type === 'adjust' ? '盘点库存' : '数量'">
          <el-input-number v-model="transaction.quantity" :min="0" :precision="4" controls-position="right" style="width:100%" />
        </el-form-item>
        <el-form-item label="关联任务"><el-input-number v-model="transaction.taskId" :min="1" controls-position="right" style="width:100%" placeholder="可选" /></el-form-item>
        <el-form-item label="原因/用途"><el-input v-model="transaction.reason" type="textarea" :rows="3" placeholder="领用用途、补货来源或盘点说明" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="transactionVisible=false">取消</el-button><el-button type="primary" :loading="saving" @click="saveTransaction">确认登记</el-button></template>
    </el-dialog>

    <el-drawer v-model="historyVisible" :title="`${current?.name || ''} 库存流水`" size="680px">
      <el-table v-loading="historyLoading" :data="history" stripe>
        <el-table-column label="时间" width="165"><template #default="{ row }">{{ formatDateTime(row.occurredAt) }}</template></el-table-column>
        <el-table-column label="类型" width="90"><template #default="{ row }"><el-tag :type="transactionTag(row.type)" size="small">{{ transactionName(row.type) }}</el-tag></template></el-table-column>
        <el-table-column label="变化" width="105" align="right"><template #default="{ row }"><span :class="row.quantity > 0 ? 'positive' : row.quantity < 0 ? 'negative' : ''">{{ row.quantity > 0 ? '+' : '' }}{{ displayNumber(row.quantity) }}</span></template></el-table-column>
        <el-table-column prop="balanceAfter" label="结存" width="100" align="right" />
        <el-table-column prop="operatorName" label="操作人" width="100" />
        <el-table-column prop="reason" label="原因/用途" min-width="150" show-overflow-tooltip />
      </el-table>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Box, CircleClose, Edit, Plus, Refresh, Search, Tickets } from '@element-plus/icons-vue'
import { createMaterial, disableMaterial, getDeviceAll, getMaterialList, getMaterialSummary, getMaterialTransactions, getStationAll, transactMaterial, updateMaterial } from '../api'
import { useAuth } from '../utils/auth'
import { formatDateTime } from '../utils/format'

const { isAdmin } = useAuth()
const categories = [
  { value: 'standard_gas', label: '标准气体' },
  { value: 'reference_material', label: '标准物质/溶液' },
  { value: 'reagent', label: '试剂' },
  { value: 'consumable', label: '耗材' },
  { value: 'spare_part', label: '备品备件' }
]
const transactionOptions = [{ label: '入库', value: 'in' }, { label: '领用', value: 'out' }, { label: '盘点', value: 'adjust' }]
const filters = reactive({ keyword: '', category: '', status: '', stationId: null, includeDisabled: false, page: 1, size: 20 })
const summary = ref({})
const rows = ref([])
const total = ref(0)
const loading = ref(false)
const saving = ref(false)
const stations = ref([])
const devices = ref([])
const editorVisible = ref(false)
const transactionVisible = ref(false)
const historyVisible = ref(false)
const historyLoading = ref(false)
const history = ref([])
const current = ref(null)
const formRef = ref()
const emptyForm = () => ({ id: null, name: '', category: 'consumable', stationId: null, deviceId: null, specification: '', unit: '', batchNo: '', manufacturer: '', certificateNo: '', expiryDate: null, stockQuantity: 0, minStock: 0, storageLocation: '', remark: '' })
const form = reactive(emptyForm())
const transaction = reactive({ type: 'out', quantity: 1, reason: '', taskId: null })
const rules = { name: [{ required: true, message: '请输入物资名称', trigger: 'blur' }], category: [{ required: true, message: '请选择类别', trigger: 'change' }], unit: [{ required: true, message: '请输入计量单位', trigger: 'blur' }] }
const filteredDevices = computed(() => form.stationId ? devices.value.filter(d => d.stationId === form.stationId) : devices.value)

const loadList = async () => {
  loading.value = true
  try {
    const res = await getMaterialList(filters)
    rows.value = res.data?.records || []
    total.value = res.data?.total || 0
  } finally { loading.value = false }
}
const loadSummary = async () => { const res = await getMaterialSummary(); summary.value = res.data || {} }
const loadAll = () => Promise.all([loadList(), loadSummary()])
const search = () => { filters.page = 1; loadList() }
const setStatus = (value) => { filters.status = value; search() }
const categoryName = value => categories.find(item => item.value === value)?.label || value
const displayNumber = value => Number(value || 0).toLocaleString('zh-CN', { maximumFractionDigits: 4 })
const stockName = value => ({ normal: '充足', low_stock: '低库存', out_of_stock: '缺货' }[value] || '-')
const stockTag = value => value === 'out_of_stock' ? 'danger' : value === 'low_stock' ? 'warning' : 'success'
const expiryTag = value => value === 'expired' ? 'danger' : value === 'expiring' ? 'warning' : 'success'
const expiryName = row => row.expiryStatus === 'expired' ? `过期 ${Math.abs(row.expiryDays)} 天` : row.expiryStatus === 'expiring' ? `${row.expiryDays} 天后到期` : '有效'
const transactionName = value => ({ initial: '初始', in: '入库', out: '领用', adjust: '盘点' }[value] || value)
const transactionTag = value => value === 'out' ? 'warning' : value === 'in' || value === 'initial' ? 'success' : 'info'

const openEditor = row => {
  Object.assign(form, emptyForm(), row ? { ...row } : {})
  editorVisible.value = true
}
const stationChanged = () => {
  if (form.deviceId && !filteredDevices.value.some(item => item.id === form.deviceId)) form.deviceId = null
}
const saveMaterial = async () => {
  await formRef.value.validate()
  saving.value = true
  try {
    form.id ? await updateMaterial(form.id, form) : await createMaterial(form)
    ElMessage.success('物资台账已保存')
    editorVisible.value = false
    await loadAll()
  } finally { saving.value = false }
}
const disableRow = async row => {
  await ElMessageBox.confirm(`确定停用“${row.name}”？历史库存流水将保留。`, '停用物资', { type: 'warning' })
  await disableMaterial(row.id)
  ElMessage.success('已停用')
  await loadAll()
}
const openTransaction = row => {
  current.value = row
  Object.assign(transaction, { type: 'out', quantity: 1, reason: '', taskId: null })
  transactionVisible.value = true
}
const saveTransaction = async () => {
  if (transaction.quantity === null || transaction.quantity === undefined) return ElMessage.warning('请输入数量')
  saving.value = true
  try {
    await transactMaterial(current.value.id, transaction)
    ElMessage.success('库存流水已登记')
    transactionVisible.value = false
    await loadAll()
  } finally { saving.value = false }
}
const openHistory = async row => {
  current.value = row
  historyVisible.value = true
  historyLoading.value = true
  try { const res = await getMaterialTransactions(row.id); history.value = res.data || [] } finally { historyLoading.value = false }
}

onMounted(async () => {
  const [stationRes, deviceRes] = await Promise.all([getStationAll(), getDeviceAll()])
  stations.value = stationRes.data || []
  devices.value = deviceRes.data || []
  await loadAll()
})
</script>

<style scoped>
.material-page { max-width: 1500px; margin: 0 auto; }
.page-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 16px; }
.page-head h2 { margin: 0; font-size: 22px; color: #303133; letter-spacing: 0; }
.head-note { margin-top: 4px; color: #909399; font-size: 13px; }
.head-actions { display: flex; gap: 8px; }
.summary-strip { display: grid; grid-template-columns: repeat(5, minmax(120px, 1fr)); background: #fff; border: 1px solid #ebeef5; margin-bottom: 16px; }
.summary-item { display: flex; align-items: center; justify-content: space-between; min-height: 68px; padding: 0 20px; border: 0; border-right: 1px solid #ebeef5; background: #fff; color: #606266; cursor: pointer; font-size: 14px; }
.summary-item:last-child { border-right: 0; }
.summary-item strong { color: #303133; font-size: 24px; }
.summary-item.active { box-shadow: inset 0 -3px #409eff; }
.summary-item.warning strong { color: #e6a23c; }
.summary-item.danger strong { color: #f56c6c; }
.toolbar { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; padding: 14px 16px; background: #fff; border: 1px solid #ebeef5; border-bottom: 0; }
.material-table { width: 100%; border: 1px solid #ebeef5; }
.material-name { color: #303133; font-weight: 600; }
.cell-sub { margin-top: 3px; color: #909399; font-size: 12px; }
.stock-value { margin-bottom: 4px; font-weight: 600; white-space: nowrap; }
.pagination { display: flex; justify-content: flex-end; padding: 16px; background: #fff; border: 1px solid #ebeef5; border-top: 0; }
.form-grid { display: grid; grid-template-columns: 1fr 1fr; column-gap: 18px; }
.transaction-current { padding: 10px 12px; margin-bottom: 16px; background: #f5f7fa; color: #303133; }
.positive { color: #67c23a; }
.negative { color: #e6a23c; }
@media (max-width: 1000px) { .summary-strip { grid-template-columns: repeat(3, 1fr); } .summary-item { border-bottom: 1px solid #ebeef5; } }
</style>
