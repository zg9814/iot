<template>
  <div class="ledger-page">
    <div class="page-head">
      <div>
        <h2>运行台账</h2>
        <div class="head-note">设备停运恢复、站房出入、关键参数变更、数据备份与废液管理</div>
      </div>
      <el-button :icon="Refresh" @click="refreshCurrent">刷新</el-button>
    </div>

    <div class="summary-strip">
      <button class="summary-item" @click="activeTab='access'">
        <span>站内未签退</span><strong>{{ summary.openAccess || 0 }}</strong>
      </button>
      <button class="summary-item danger" @click="activeTab='access'; accessFilters.openOnly=true; loadAccess()">
        <span>超12小时</span><strong>{{ summary.overdueAccess || 0 }}</strong>
      </button>
      <button class="summary-item warning" @click="activeTab='parameter'; setParameterFilter('pending', '', '')">
        <span>参数待审批</span><strong>{{ summary.pendingApprovals || 0 }}</strong>
      </button>
      <button class="summary-item warning" @click="activeTab='parameter'; setParameterFilter('approved', 'pending', '')">
        <span>待确认实施</span><strong>{{ summary.pendingImplementation || 0 }}</strong>
      </button>
      <button class="summary-item warning" @click="activeTab='parameter'; setParameterFilter('approved', 'applied', 'pending')">
        <span>参数待验证</span><strong>{{ summary.pendingParameters || 0 }}</strong>
      </button>
      <button class="summary-item danger" @click="activeTab='parameter'; setParameterFilter('approved', 'applied', 'fail')">
        <span>验证未通过</span><strong>{{ summary.failedParameters || 0 }}</strong>
      </button>
      <button class="summary-item warning" @click="openOperation('active', '')">
        <span>水站待补充监测</span><strong>{{ summary.pendingSupplementalMonitoring || 0 }}</strong>
      </button>
      <button class="summary-item warning" @click="openOperation('pending_approval', '')">
        <span>停运待审批</span><strong>{{ summary.pendingOperationApprovals || 0 }}</strong>
      </button>
      <button class="summary-item danger" @click="openOperation('active', '')">
        <span>设备停运中</span><strong>{{ summary.activeOperationEvents || 0 }}</strong>
      </button>
      <button class="summary-item danger" @click="openOperation('', 'overdue')">
        <span>备案已逾期</span><strong>{{ summary.overdueOperationFilings || 0 }}</strong>
      </button>
      <button class="summary-item danger" @click="openBackup('')">
        <span>空气站季度缺备份</span><strong>{{ summary.overdueAirStationBackups || 0 }}</strong>
      </button>
      <button class="summary-item warning" @click="openBackup('pending')">
        <span>备份待恢复验证</span><strong>{{ summary.pendingBackupVerification || 0 }}</strong>
      </button>
    </div>

    <el-tabs v-model="activeTab" @tab-change="tabChanged">
      <el-tab-pane label="进出站登记" name="access">
        <div class="toolbar">
          <el-select v-model="accessFilters.stationId" clearable filterable placeholder="站点" style="width:210px" @change="searchAccess"><el-option v-for="item in stations" :key="item.id" :label="item.name" :value="item.id" /></el-select>
          <el-checkbox v-model="accessFilters.openOnly" @change="searchAccess">仅未签退</el-checkbox>
          <el-button type="primary" :icon="Plus" class="push-right" @click="openAccessForm">进站登记</el-button>
        </div>
        <el-table v-loading="accessLoading" :data="accessRows" stripe class="ledger-table">
          <el-table-column label="状态" width="95"><template #default="{ row }"><el-tag :type="accessTag(row.accessStatus)" size="small">{{ accessName(row.accessStatus) }}</el-tag></template></el-table-column>
          <el-table-column prop="stationName" label="站点" min-width="140" />
          <el-table-column label="进站人员" min-width="140"><template #default="{ row }"><div class="item-name">{{ row.visitorName }}</div><div class="cell-sub">{{ row.organization || '-' }}</div></template></el-table-column>
          <el-table-column label="进站时间" width="170"><template #default="{ row }">{{ formatDateTime(row.entryAt) }}</template></el-table-column>
          <el-table-column label="离站时间" width="170"><template #default="{ row }">{{ formatDateTime(row.exitAt) }}</template></el-table-column>
          <el-table-column label="停留" width="95"><template #default="{ row }">{{ durationName(row.durationMinutes) }}</template></el-table-column>
          <el-table-column prop="reason" label="事由" min-width="190" show-overflow-tooltip />
          <el-table-column prop="escortName" label="陪同人" width="100" />
          <el-table-column prop="operatorName" label="登记人" width="100" />
          <el-table-column label="任务" width="85"><template #default="{ row }">{{ row.taskId || '-' }}</template></el-table-column>
          <el-table-column label="操作" width="90" fixed="right"><template #default="{ row }"><el-button v-if="!row.exitAt" type="primary" link :icon="SwitchButton" @click="checkout(row)">签退</el-button></template></el-table-column>
        </el-table>
        <Pagination :model="accessFilters" :total="accessTotal" @change="loadAccess" />
      </el-tab-pane>

      <el-tab-pane label="参数变更" name="parameter">
        <div class="toolbar">
          <el-select v-model="parameterFilters.deviceId" clearable filterable placeholder="设备" style="width:210px" @change="searchParameters"><el-option v-for="item in devices" :key="item.id" :label="item.name" :value="item.id" /></el-select>
          <el-select v-model="parameterFilters.approvalStatus" clearable placeholder="审批状态" style="width:130px" @change="searchParameters"><el-option label="待审批" value="pending" /><el-option label="已通过" value="approved" /><el-option label="已驳回" value="rejected" /></el-select>
          <el-select v-model="parameterFilters.applicationStatus" clearable placeholder="实施状态" style="width:130px" @change="searchParameters"><el-option label="待实施" value="pending" /><el-option label="已实施" value="applied" /></el-select>
          <el-select v-model="parameterFilters.verificationResult" clearable placeholder="验证状态" style="width:150px" @change="searchParameters"><el-option label="待验证" value="pending" /><el-option label="通过" value="pass" /><el-option label="未通过" value="fail" /></el-select>
          <el-button type="primary" :icon="Plus" class="push-right" @click="openParameterForm">提交变更申请</el-button>
        </div>
        <el-table v-loading="parameterLoading" :data="parameterRows" stripe class="ledger-table">
          <el-table-column label="审批" width="95"><template #default="{ row }"><el-tag :type="approvalTag(row.approvalStatus)" size="small">{{ approvalName(row.approvalStatus) }}</el-tag></template></el-table-column>
          <el-table-column label="验证" width="95"><template #default="{ row }"><el-tag :type="verifyTag(row.verificationResult)" size="small">{{ verifyName(row.verificationResult) }}</el-tag></template></el-table-column>
          <el-table-column prop="stationName" label="站点" min-width="120" />
          <el-table-column prop="deviceName" label="设备" min-width="140" />
          <el-table-column label="参数" min-width="160"><template #default="{ row }"><div class="item-name">{{ row.parameterName }}</div><div class="cell-sub">{{ row.factorName || row.factorCode || '设备参数' }}</div></template></el-table-column>
          <el-table-column label="变更前" width="125"><template #default="{ row }">{{ row.beforeValue }} {{ row.parameterUnit || '' }}</template></el-table-column>
          <el-table-column label="变更后" width="125"><template #default="{ row }"><strong>{{ row.afterValue }} {{ row.parameterUnit || '' }}</strong></template></el-table-column>
          <el-table-column prop="reason" label="变更原因" min-width="180" show-overflow-tooltip />
          <el-table-column label="计划时间" width="170"><template #default="{ row }">{{ formatDateTime(row.changedAt) }}</template></el-table-column>
          <el-table-column label="实际实施" width="170"><template #default="{ row }">{{ formatDateTime(row.appliedAt) }}</template></el-table-column>
          <el-table-column prop="operatorName" label="申请人" width="100" />
          <el-table-column label="审批人" width="110"><template #default="{ row }"><div>{{ row.reviewerName || '-' }}</div><div v-if="row.reviewRemark" class="cell-sub" :title="row.reviewRemark">{{ row.reviewRemark }}</div></template></el-table-column>
          <el-table-column label="质控记录" width="100"><template #default="{ row }">{{ row.qcRecordId || '-' }}</template></el-table-column>
          <el-table-column label="操作" width="220" fixed="right"><template #default="{ row }">
            <el-button v-if="row.approvalStatus === 'pending' && isAdmin" type="success" link :icon="Check" @click="approveParameter(row)">通过</el-button>
            <el-button v-if="row.approvalStatus === 'pending' && isAdmin" type="danger" link :icon="Close" @click="rejectParameter(row)">驳回</el-button>
            <el-button v-if="row.approvalStatus === 'approved' && !row.appliedAt && canApply(row)" type="primary" link :icon="Check" @click="confirmApplied(row)">确认实施</el-button>
            <el-button v-if="row.approvalStatus === 'approved' && row.appliedAt" type="primary" link :icon="Link" @click="openVerify(row)">{{ row.qcRecordId ? '重新验证' : '关联质控' }}</el-button>
          </template></el-table-column>
        </el-table>
        <Pagination :model="parameterFilters" :total="parameterTotal" @change="loadParameters" />
      </el-tab-pane>

      <el-tab-pane label="设备运行事件" name="operation">
        <OperationLedger ref="operationRef" :devices="devices" :stations="stations" @changed="loadSummary" />
      </el-tab-pane>

      <el-tab-pane label="数据备份" name="backup">
        <BackupLedger ref="backupRef" :stations="stations" @changed="loadSummary" />
      </el-tab-pane>

      <el-tab-pane label="废液管理" name="waste">
        <div v-if="inventory.length" class="inventory-strip">
          <div v-for="item in inventory" :key="item.id" class="inventory-item">
            <div><strong>{{ item.wasteType }}</strong><span>{{ item.stationName }}</span></div>
            <div class="inventory-right">
              <div class="inventory-quantity">{{ displayNumber(item.quantity) }}<span v-if="item.storageCapacity"> / {{ displayNumber(item.storageCapacity) }}</span> {{ item.unit }}</div>
              <el-button v-if="isAdmin" link :icon="Setting" @click="editCapacity(item)">设置容量</el-button>
            </div>
          </div>
        </div>
        <div class="toolbar">
          <el-select v-model="wasteFilters.stationId" clearable filterable placeholder="站点" style="width:210px" @change="searchWaste"><el-option v-for="item in stations" :key="item.id" :label="item.name" :value="item.id" /></el-select>
          <el-select v-model="wasteFilters.action" clearable placeholder="流水类型" style="width:140px" @change="searchWaste"><el-option label="收集" value="collect" /><el-option label="转运" value="transfer" /></el-select>
          <el-button type="primary" :icon="Plus" class="push-right" @click="openWasteForm">登记废液</el-button>
        </div>
        <el-table v-loading="wasteLoading" :data="wasteRows" stripe class="ledger-table">
          <el-table-column label="类型" width="85"><template #default="{ row }"><el-tag :type="row.action === 'collect' ? 'warning' : 'success'" size="small">{{ row.action === 'collect' ? '收集' : '转运' }}</el-tag></template></el-table-column>
          <el-table-column prop="stationName" label="站点" min-width="125" />
          <el-table-column prop="deviceName" label="来源设备" min-width="130" />
          <el-table-column prop="wasteType" label="废液类型" min-width="140" />
          <el-table-column label="本次数量" width="115" align="right"><template #default="{ row }"><span :class="row.quantity < 0 ? 'negative' : 'positive'">{{ row.quantity > 0 ? '+' : '' }}{{ displayNumber(row.quantity) }} {{ row.unit }}</span></template></el-table-column>
          <el-table-column label="结存" width="105" align="right"><template #default="{ row }">{{ displayNumber(row.balanceAfter) }} {{ row.unit }}</template></el-table-column>
          <el-table-column prop="containerNo" label="容器编号" width="120" />
          <el-table-column prop="destination" label="转运去向" min-width="150" show-overflow-tooltip />
          <el-table-column prop="manifestNo" label="联单/凭证" width="130" />
          <el-table-column label="时间" width="170"><template #default="{ row }">{{ formatDateTime(row.occurredAt) }}</template></el-table-column>
          <el-table-column prop="operatorName" label="操作人" width="100" />
        </el-table>
        <Pagination :model="wasteFilters" :total="wasteTotal" @change="loadWaste" />
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="accessVisible" title="进站登记" width="620px" destroy-on-close>
      <el-form ref="accessFormRef" :model="accessForm" :rules="accessRules" label-width="90px">
        <div class="form-grid">
          <el-form-item label="站点" prop="stationId"><el-select v-model="accessForm.stationId" filterable style="width:100%"><el-option v-for="item in stations" :key="item.id" :label="item.name" :value="item.id" /></el-select></el-form-item>
          <el-form-item label="进站时间" prop="entryAt"><el-date-picker v-model="accessForm.entryAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width:100%" /></el-form-item>
          <el-form-item label="进站人员" prop="visitorName"><el-input v-model="accessForm.visitorName" /></el-form-item>
          <el-form-item label="所属单位"><el-input v-model="accessForm.organization" /></el-form-item>
          <el-form-item label="联系方式"><el-input v-model="accessForm.contact" /></el-form-item>
          <el-form-item label="陪同人员"><el-input v-model="accessForm.escortName" /></el-form-item>
          <el-form-item label="关联任务"><el-input-number v-model="accessForm.taskId" :min="1" controls-position="right" style="width:100%" /></el-form-item>
        </div>
        <el-form-item label="进站事由" prop="reason"><el-input v-model="accessForm.reason" type="textarea" :rows="3" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="accessForm.remark" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="accessVisible=false">取消</el-button><el-button type="primary" :loading="saving" @click="saveAccess">登记</el-button></template>
    </el-dialog>

    <el-dialog v-model="parameterVisible" title="提交关键参数变更申请" width="700px" destroy-on-close>
      <el-form ref="parameterFormRef" :model="parameterForm" :rules="parameterRules" label-width="100px">
        <div class="form-grid">
          <el-form-item label="设备" prop="deviceId"><el-select v-model="parameterForm.deviceId" filterable style="width:100%" @change="parameterDeviceChanged"><el-option v-for="item in devices" :key="item.id" :label="item.name" :value="item.id" /></el-select></el-form-item>
          <el-form-item label="监测因子"><el-select v-model="parameterForm.factorCode" clearable filterable style="width:100%"><el-option v-for="item in parameterFactors" :key="item.factorCode" :label="factorLabel(item.factorCode)" :value="item.factorCode" /></el-select></el-form-item>
          <el-form-item label="参数名称" prop="parameterName"><el-input v-model="parameterForm.parameterName" placeholder="量程、斜率、截距、流量等" /></el-form-item>
          <el-form-item label="参数单位"><el-input v-model="parameterForm.parameterUnit" /></el-form-item>
          <el-form-item label="变更前" prop="beforeValue"><el-input v-model="parameterForm.beforeValue" /></el-form-item>
          <el-form-item label="变更后" prop="afterValue"><el-input v-model="parameterForm.afterValue" /></el-form-item>
          <el-form-item label="计划时间" prop="changedAt"><el-date-picker v-model="parameterForm.changedAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width:100%" /></el-form-item>
          <el-form-item label="关联任务"><el-input-number v-model="parameterForm.taskId" :min="1" controls-position="right" style="width:100%" /></el-form-item>
        </div>
        <el-form-item label="变更原因" prop="reason"><el-input v-model="parameterForm.reason" type="textarea" :rows="3" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="parameterForm.remark" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="parameterVisible=false">取消</el-button><el-button type="primary" :loading="saving" @click="saveParameter">提交申请</el-button></template>
    </el-dialog>

    <el-dialog v-model="verifyVisible" title="关联后续质控记录" width="540px" destroy-on-close>
      <div class="verify-context">{{ verifyTarget?.deviceName }} · {{ verifyTarget?.parameterName }}：{{ verifyTarget?.beforeValue }} → {{ verifyTarget?.afterValue }}</div>
      <el-select v-model="verifyQcId" filterable placeholder="选择变更后的质控记录" style="width:100%"><el-option v-for="item in availableQc" :key="item.id" :label="qcLabel(item)" :value="item.id" /></el-select>
      <template #footer><el-button @click="verifyVisible=false">取消</el-button><el-button type="primary" :disabled="!verifyQcId" :loading="saving" @click="saveVerification">确认关联</el-button></template>
    </el-dialog>

    <el-dialog v-model="wasteVisible" title="登记废液流水" width="680px" destroy-on-close>
      <el-form ref="wasteFormRef" :model="wasteForm" :rules="wasteRules" label-width="95px">
        <el-form-item label="操作类型"><el-segmented v-model="wasteForm.action" :options="wasteActions" /></el-form-item>
        <div class="form-grid">
          <el-form-item label="站点" prop="stationId"><el-select v-model="wasteForm.stationId" filterable style="width:100%" @change="wasteStationChanged"><el-option v-for="item in stations" :key="item.id" :label="item.name" :value="item.id" /></el-select></el-form-item>
          <el-form-item label="来源设备"><el-select v-model="wasteForm.deviceId" clearable filterable style="width:100%"><el-option v-for="item in wasteDevices" :key="item.id" :label="item.name" :value="item.id" /></el-select></el-form-item>
          <el-form-item label="废液类型" prop="wasteType"><el-input v-model="wasteForm.wasteType" placeholder="分析废液、清洗废液等" /></el-form-item>
          <el-form-item label="数量" prop="quantity"><div class="quantity-field"><el-input-number v-model="wasteForm.quantity" :min="0.0001" :precision="4" controls-position="right" /><el-select v-model="wasteForm.unit" style="width:90px"><el-option label="L" value="L" /><el-option label="kg" value="kg" /></el-select></div></el-form-item>
          <el-form-item label="容器编号"><el-input v-model="wasteForm.containerNo" /></el-form-item>
          <el-form-item label="发生时间" prop="occurredAt"><el-date-picker v-model="wasteForm.occurredAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width:100%" /></el-form-item>
          <el-form-item v-if="wasteForm.action === 'transfer'" label="转运去向" prop="destination"><el-input v-model="wasteForm.destination" /></el-form-item>
          <el-form-item v-if="wasteForm.action === 'transfer'" label="接收人" prop="receiver"><el-input v-model="wasteForm.receiver" /></el-form-item>
          <el-form-item v-if="wasteForm.action === 'transfer'" label="联单/凭证"><el-input v-model="wasteForm.manifestNo" /></el-form-item>
          <el-form-item label="关联任务"><el-input-number v-model="wasteForm.taskId" :min="1" controls-position="right" style="width:100%" /></el-form-item>
        </div>
        <el-form-item label="备注"><el-input v-model="wasteForm.remark" type="textarea" :rows="2" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="wasteVisible=false">取消</el-button><el-button type="primary" :loading="saving" @click="saveWaste">保存流水</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, defineComponent, h, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, ElPagination } from 'element-plus'
import { Check, Close, Link, Plus, Refresh, Setting, SwitchButton } from '@element-plus/icons-vue'
import { applyParameterLog, checkoutAccessLog, createAccessLog, createParameterLog, createWasteLog, getAccessLogs, getDeviceAll, getDeviceFactors, getFactorAll, getLedgerSummary, getParameterLogs, getQcRecords, getStationAll, getWasteInventory, getWasteLogs, reviewParameterLog, setWasteCapacity, verifyParameterLog } from '../api'
import { useAuth } from '../utils/auth'
import { formatDateTime } from '../utils/format'
import OperationLedger from '../components/OperationLedger.vue'
import BackupLedger from '../components/BackupLedger.vue'

const Pagination = defineComponent({ props: { model: Object, total: Number }, emits: ['change'], setup(props, { emit }) { return () => h('div', { class: 'pagination' }, [h(ElPagination, { currentPage: props.model.page, pageSize: props.model.size, total: props.total, background: true, layout: 'total, prev, pager, next', 'onUpdate:currentPage': value => { props.model.page = value; emit('change') } })]) } })
const { state: authState, userName, isAdmin } = useAuth()
const activeTab = ref('access')
const stations = ref([])
const devices = ref([])
const factors = ref([])
const summary = ref({})
const operationRef = ref()
const backupRef = ref()
const saving = ref(false)
const localDateTime = () => new Date(Date.now() - new Date().getTimezoneOffset() * 60000).toISOString().slice(0, 19)
const displayNumber = value => Number(value || 0).toLocaleString('zh-CN', { maximumFractionDigits: 4 })

const accessRows = ref([]), accessTotal = ref(0), accessLoading = ref(false)
const accessFilters = reactive({ stationId: null, openOnly: false, page: 1, size: 20 })
const accessVisible = ref(false), accessFormRef = ref()
const accessForm = reactive({})
const accessRules = { stationId: [{ required: true, message: '请选择站点', trigger: 'change' }], visitorName: [{ required: true, message: '请输入进站人员', trigger: 'blur' }], entryAt: [{ required: true, message: '请选择进站时间', trigger: 'change' }], reason: [{ required: true, message: '请输入进站事由', trigger: 'blur' }] }
const accessName = value => ({ open: '站内', overdue: '超时未退', closed: '已离站' }[value] || value)
const accessTag = value => value === 'overdue' ? 'danger' : value === 'open' ? 'warning' : 'success'
const durationName = minutes => minutes === null || minutes === undefined ? '-' : minutes < 60 ? `${minutes}分钟` : `${Math.floor(minutes / 60)}小时${minutes % 60}分`

const parameterRows = ref([]), parameterTotal = ref(0), parameterLoading = ref(false)
const parameterFilters = reactive({ deviceId: null, approvalStatus: '', applicationStatus: '', verificationResult: '', page: 1, size: 20 })
const parameterVisible = ref(false), parameterFormRef = ref(), parameterFactors = ref([]), availableQc = ref([])
const parameterForm = reactive({})
const parameterRules = { deviceId: [{ required: true, message: '请选择设备', trigger: 'change' }], parameterName: [{ required: true, message: '请输入参数名称', trigger: 'blur' }], beforeValue: [{ required: true, message: '请输入变更前值', trigger: 'blur' }], afterValue: [{ required: true, message: '请输入变更后值', trigger: 'blur' }], changedAt: [{ required: true, message: '请选择变更时间', trigger: 'change' }], reason: [{ required: true, message: '请输入变更原因', trigger: 'blur' }] }
const verifyVisible = ref(false), verifyTarget = ref(null), verifyQcId = ref(null)
const verifyName = value => ({ pending: '待验证', pass: '通过', fail: '未通过' }[value] || value)
const verifyTag = value => value === 'pass' ? 'success' : value === 'fail' ? 'danger' : 'warning'
const approvalName = value => ({ pending: '待审批', approved: '已通过', rejected: '已驳回' }[value] || value)
const approvalTag = value => value === 'approved' ? 'success' : value === 'rejected' ? 'danger' : 'warning'
const canApply = row => isAdmin.value || Number(row.operatorId) === Number(authState.user?.userId)
const factorLabel = code => { const item = factors.value.find(f => f.code === code); return item ? `${item.name} (${code})` : code }
const qcLabel = item => `#${item.id} ${item.planName} · ${item.factorName || item.factorCode} · ${formatDateTime(item.performedAt)} · ${verifyName(item.result)}`

const wasteRows = ref([]), wasteTotal = ref(0), wasteLoading = ref(false), inventory = ref([])
const wasteFilters = reactive({ stationId: null, action: '', page: 1, size: 20 })
const wasteVisible = ref(false), wasteFormRef = ref()
const wasteForm = reactive({})
const wasteActions = [{ label: '收集入库', value: 'collect' }, { label: '转运出库', value: 'transfer' }]
const wasteRules = { stationId: [{ required: true, message: '请选择站点', trigger: 'change' }], wasteType: [{ required: true, message: '请输入废液类型', trigger: 'blur' }], quantity: [{ required: true, message: '请输入数量', trigger: 'change' }], occurredAt: [{ required: true, message: '请选择时间', trigger: 'change' }], destination: [{ validator: (_, value, callback) => wasteForm.action === 'transfer' && !value ? callback(new Error('请输入转运去向')) : callback(), trigger: 'blur' }], receiver: [{ validator: (_, value, callback) => wasteForm.action === 'transfer' && !value ? callback(new Error('请输入接收人')) : callback(), trigger: 'blur' }] }
const wasteDevices = computed(() => wasteForm.stationId ? devices.value.filter(item => item.stationId === wasteForm.stationId) : devices.value)

const loadSummary = async () => { const res = await getLedgerSummary(); summary.value = res.data || {} }
const loadAccess = async () => { accessLoading.value = true; try { const res = await getAccessLogs(accessFilters); accessRows.value = res.data?.records || []; accessTotal.value = res.data?.total || 0 } finally { accessLoading.value = false } }
const loadParameters = async () => { parameterLoading.value = true; try { const res = await getParameterLogs(parameterFilters); parameterRows.value = res.data?.records || []; parameterTotal.value = res.data?.total || 0 } finally { parameterLoading.value = false } }
const loadWaste = async () => { wasteLoading.value = true; try { const [logs, stock] = await Promise.all([getWasteLogs(wasteFilters), getWasteInventory({ stationId: wasteFilters.stationId })]); wasteRows.value = logs.data?.records || []; wasteTotal.value = logs.data?.total || 0; inventory.value = stock.data || [] } finally { wasteLoading.value = false } }
const searchAccess = () => { accessFilters.page = 1; loadAccess() }
const searchParameters = () => { parameterFilters.page = 1; loadParameters() }
const setParameterFilter = (approvalStatus, applicationStatus, verificationResult) => { Object.assign(parameterFilters, { approvalStatus, applicationStatus, verificationResult, page: 1 }); loadParameters() }
const searchWaste = () => { wasteFilters.page = 1; loadWaste() }
const tabChanged = name => name === 'access' ? loadAccess() : name === 'parameter' ? loadParameters() : name === 'operation' ? operationRef.value?.load() : name === 'backup' ? backupRef.value?.load() : loadWaste()
const refreshCurrent = () => Promise.all([loadSummary(), activeTab.value === 'access' ? loadAccess() : activeTab.value === 'parameter' ? loadParameters() : activeTab.value === 'operation' ? operationRef.value?.load() : activeTab.value === 'backup' ? backupRef.value?.load() : loadWaste()])
const openOperation = async (status, filingStatus) => { activeTab.value = 'operation'; await nextTick(); operationRef.value?.focus(status, filingStatus) }
const openBackup = async verificationStatus => { activeTab.value = 'backup'; await nextTick(); backupRef.value?.focus(verificationStatus) }

const openAccessForm = () => { Object.assign(accessForm, { stationId: null, taskId: null, visitorName: userName.value, organization: '', contact: '', entryAt: localDateTime(), reason: '', escortName: '', remark: '' }); accessVisible.value = true }
const saveAccess = async () => { await accessFormRef.value.validate(); saving.value = true; try { await createAccessLog(accessForm); ElMessage.success('进站记录已登记'); accessVisible.value = false; await Promise.all([loadAccess(), loadSummary()]) } finally { saving.value = false } }
const checkout = async row => { await ElMessageBox.confirm(`确认“${row.visitorName}”已离开站房？`, '离站签退', { type: 'warning' }); await checkoutAccessLog(row.id); ElMessage.success('已签退'); await Promise.all([loadAccess(), loadSummary()]) }

const openParameterForm = () => { Object.assign(parameterForm, { deviceId: null, taskId: null, factorCode: '', parameterName: '', parameterUnit: '', beforeValue: '', afterValue: '', reason: '', changedAt: localDateTime(), remark: '' }); parameterFactors.value = []; parameterVisible.value = true }
const parameterDeviceChanged = async () => { parameterForm.factorCode = ''; if (!parameterForm.deviceId) { parameterFactors.value = []; return }; const factorRes = await getDeviceFactors(parameterForm.deviceId); parameterFactors.value = (factorRes.data || []).filter(item => item.enabled === 1) }
const saveParameter = async () => { await parameterFormRef.value.validate(); saving.value = true; try { await createParameterLog(parameterForm); ElMessage.success('参数变更申请已提交'); parameterVisible.value = false; await Promise.all([loadParameters(), loadSummary()]) } finally { saving.value = false } }
const approveParameter = async row => { await ElMessageBox.confirm(`确认批准“${row.parameterName}”由 ${row.beforeValue} 调整为 ${row.afterValue}？`, '审批参数变更', { type: 'warning' }); await reviewParameterLog(row.id, 'approved', '同意按申请实施，实施后须完成质控验证'); ElMessage.success('申请已批准'); await Promise.all([loadParameters(), loadSummary()]) }
const rejectParameter = async row => { const { value } = await ElMessageBox.prompt('请填写驳回原因', `驳回“${row.parameterName}”变更申请`, { inputType: 'textarea', inputValidator: value => value?.trim() ? true : '驳回原因不能为空' }); await reviewParameterLog(row.id, 'rejected', value.trim()); ElMessage.success('申请已驳回'); await Promise.all([loadParameters(), loadSummary()]) }
const confirmApplied = async row => { await ElMessageBox.confirm('仅在现场参数已经按审批内容完成调整后确认。确认时间将作为实际实施时间。', '确认参数已实施', { type: 'warning', confirmButtonText: '确认已实施' }); await applyParameterLog(row.id); ElMessage.success('已记录实际实施时间，请完成后续质控验证'); await Promise.all([loadParameters(), loadSummary()]) }
const openVerify = async row => { verifyTarget.value = row; verifyQcId.value = row.qcRecordId; const res = await getQcRecords({ deviceId: row.deviceId, page: 1, size: 100 }); availableQc.value = res.data?.records || []; verifyVisible.value = true }
const saveVerification = async () => { saving.value = true; try { await verifyParameterLog(verifyTarget.value.id, verifyQcId.value); ElMessage.success('质控验证已关联'); verifyVisible.value = false; await Promise.all([loadParameters(), loadSummary()]) } finally { saving.value = false } }

const openWasteForm = () => { Object.assign(wasteForm, { stationId: null, deviceId: null, taskId: null, action: 'collect', wasteType: '', quantity: 1, unit: 'L', containerNo: '', destination: '', manifestNo: '', receiver: '', occurredAt: localDateTime(), remark: '' }); wasteVisible.value = true }
const wasteStationChanged = () => { if (wasteForm.deviceId && !wasteDevices.value.some(item => item.id === wasteForm.deviceId)) wasteForm.deviceId = null }
const saveWaste = async () => { await wasteFormRef.value.validate(); if (wasteForm.action === 'collect' && !wasteForm.containerNo) return ElMessage.warning('收集废液时请填写容器编号'); saving.value = true; try { await createWasteLog(wasteForm); ElMessage.success('废液流水已登记'); wasteVisible.value = false; await Promise.all([loadWaste(), loadSummary()]) } finally { saving.value = false } }
const editCapacity = async item => { const { value } = await ElMessageBox.prompt(`当前结存 ${displayNumber(item.quantity)} ${item.unit}`, `设置 ${item.wasteType} 暂存容量`, { inputValue: item.storageCapacity || '', inputPattern: /^\d+(\.\d+)?$/, inputErrorMessage: '请输入大于0的数字' }); await setWasteCapacity(item.id, Number(value)); ElMessage.success('暂存容量已更新'); await Promise.all([loadWaste(), loadSummary()]) }

onMounted(async () => { const [stationRes, deviceRes, factorRes] = await Promise.all([getStationAll(), getDeviceAll(), getFactorAll()]); stations.value = stationRes.data || []; devices.value = deviceRes.data || []; factors.value = factorRes.data || []; await Promise.all([loadAccess(), loadSummary()]) })
</script>

<style scoped>
.ledger-page { max-width: 1500px; margin: 0 auto; }
.page-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 16px; }
.page-head h2 { margin: 0; color: #303133; font-size: 22px; letter-spacing: 0; }
.head-note { margin-top: 4px; color: #909399; font-size: 13px; }
.summary-strip { display: grid; grid-template-columns: repeat(4, minmax(150px, 1fr)); margin-bottom: 16px; background: #fff; border: 1px solid #ebeef5; }
.summary-item { display: flex; align-items: center; justify-content: space-between; min-height: 68px; padding: 0 20px; border: 0; border-right: 1px solid #ebeef5; background: #fff; color: #606266; cursor: pointer; font-size: 14px; }
.summary-item:last-child { border-right: 0; }
.summary-item strong { color: #303133; font-size: 24px; }
.summary-item.warning strong { color: #e6a23c; }
.summary-item.danger strong { color: #f56c6c; }
.toolbar { display: flex; align-items: center; gap: 12px; padding: 12px 16px; background: #fff; border: 1px solid #ebeef5; border-bottom: 0; }
.push-right { margin-left: auto; }
.ledger-table { width: 100%; border: 1px solid #ebeef5; }
.item-name { color: #303133; font-weight: 600; }
.cell-sub { margin-top: 3px; color: #909399; font-size: 12px; }
.pagination { display: flex; justify-content: flex-end; padding: 16px; background: #fff; border: 1px solid #ebeef5; border-top: 0; }
.form-grid { display: grid; grid-template-columns: 1fr 1fr; column-gap: 18px; }
.inventory-strip { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 1px; margin-bottom: 14px; background: #ebeef5; border: 1px solid #ebeef5; }
.inventory-item { display: flex; align-items: center; justify-content: space-between; min-height: 62px; padding: 10px 14px; background: #fff; }
.inventory-item span { display: block; margin-top: 3px; color: #909399; font-size: 12px; }
.inventory-quantity { color: #303133; font-size: 18px; font-weight: 600; }
.inventory-quantity span { display: inline; margin: 0; color: #909399; font-size: 14px; font-weight: 400; }
.inventory-right { text-align: right; }
.quantity-field { display: flex; gap: 8px; width: 100%; }
.quantity-field .el-input-number { flex: 1; }
.positive { color: #e6a23c; }
.negative { color: #67c23a; }
.verify-context { margin-bottom: 16px; padding: 10px 12px; background: #f5f7fa; color: #606266; }
@media (max-width: 1000px) { .summary-strip { grid-template-columns: repeat(2, minmax(150px, 1fr)); } .form-grid { grid-template-columns: 1fr; } }
</style>
