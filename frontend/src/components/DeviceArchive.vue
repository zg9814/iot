<template>
  <div class="archive-page">
    <div class="summary-strip">
      <button class="summary-item warning" @click="setValidity('due')"><span>30天内到期</span><strong>{{ summary.expiringCertificates || 0 }}</strong></button>
      <button class="summary-item danger" @click="setValidity('expired')"><span>证书已过期</span><strong>{{ summary.expiredCertificates || 0 }}</strong></button>
      <div class="summary-item danger static"><span>缺有效证书设备</span><strong>{{ summary.devicesWithoutCurrentCertificate || 0 }}</strong></div>
      <div class="summary-item warning static"><span>技术档案不完整</span><strong>{{ summary.incompleteDeviceArchives || 0 }}</strong></div>
    </div>

    <div class="toolbar">
      <el-select v-model="filters.stationId" clearable filterable placeholder="站点" style="width: 190px" @change="search">
        <el-option v-for="item in stations" :key="item.id" :label="item.name" :value="item.id" />
      </el-select>
      <el-select v-model="filters.deviceId" clearable filterable placeholder="设备" style="width: 210px" @change="search">
        <el-option v-for="item in filteredDevices" :key="item.id" :label="item.name" :value="item.id" />
      </el-select>
      <el-select v-model="filters.certificateType" clearable placeholder="证书类型" style="width: 165px" @change="search">
        <el-option v-for="item in certificateTypes" :key="item.value" :label="item.label" :value="item.value" />
      </el-select>
      <el-select v-model="filters.validityStatus" clearable placeholder="有效状态" style="width: 145px" @change="search">
        <el-option label="有效" value="valid" /><el-option label="即将到期" value="due" /><el-option label="已过期" value="expired" />
        <el-option label="长期有效" value="no_expiry" /><el-option label="已替代" value="superseded" /><el-option label="已作废" value="invalid" />
      </el-select>
      <el-button v-if="isAdmin" type="primary" :icon="UploadFilled" class="push-right" @click="openUpload">上传证书</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" stripe class="archive-table">
      <el-table-column label="状态" width="100" fixed="left"><template #default="{ row }"><el-tag :type="validityTag(row.validityStatus)" size="small">{{ validityName(row.validityStatus) }}</el-tag></template></el-table-column>
      <el-table-column label="设备" min-width="175"><template #default="{ row }"><div class="item-name">{{ row.deviceName || '-' }}</div><div class="cell-sub">{{ row.stationName || '-' }}</div></template></el-table-column>
      <el-table-column label="证书类型" width="135"><template #default="{ row }">{{ certificateTypeName(row.certificateType) }}</template></el-table-column>
      <el-table-column label="证书编号 / 签发机构" min-width="230"><template #default="{ row }"><div class="item-name">{{ row.certificateNo }}</div><div class="cell-sub">{{ row.issuingOrganization }}</div></template></el-table-column>
      <el-table-column label="结论" width="80"><template #default="{ row }"><el-tag :type="row.result === 'pass' ? 'success' : 'danger'" size="small">{{ row.result === 'pass' ? '合格' : '不合格' }}</el-tag></template></el-table-column>
      <el-table-column label="签发日期" width="115"><template #default="{ row }">{{ row.issuedAt || '-' }}</template></el-table-column>
      <el-table-column label="有效期" width="210"><template #default="{ row }"><div>{{ row.validFrom || row.issuedAt || '-' }} 至 {{ row.expiresAt || '长期' }}</div><div v-if="row.daysUntilExpiry !== null && row.daysUntilExpiry !== undefined" class="cell-sub">{{ expiryText(row.daysUntilExpiry) }}</div></template></el-table-column>
      <el-table-column prop="scope" label="证书范围" min-width="180" show-overflow-tooltip />
      <el-table-column prop="operatorName" label="上传人" width="100" />
      <el-table-column label="附件" width="90"><template #default="{ row }"><el-button type="primary" link :icon="Download" @click="download(row)">下载</el-button></template></el-table-column>
      <el-table-column v-if="isAdmin" label="操作" width="90" fixed="right"><template #default="{ row }"><el-button v-if="row.status === 'active'" type="danger" link :icon="CircleClose" @click="invalidate(row)">作废</el-button></template></el-table-column>
    </el-table>
    <div class="pagination"><el-pagination v-model:current-page="filters.page" :page-size="filters.size" :total="total" background layout="total, prev, pager, next" @current-change="load" /></div>

    <el-dialog v-model="uploadVisible" title="上传设备证书或报告" width="720px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="105px">
        <div class="form-grid">
          <el-form-item label="设备" prop="deviceId"><el-select v-model="form.deviceId" filterable style="width: 100%"><el-option v-for="item in devices" :key="item.id" :label="item.name" :value="item.id" /></el-select></el-form-item>
          <el-form-item label="资料类型" prop="certificateType"><el-select v-model="form.certificateType" style="width: 100%" @change="typeChanged"><el-option v-for="item in certificateTypes" :key="item.value" :label="item.label" :value="item.value" /></el-select></el-form-item>
          <el-form-item label="证书编号" prop="certificateNo"><el-input v-model="form.certificateNo" /></el-form-item>
          <el-form-item label="签发机构" prop="issuingOrganization"><el-input v-model="form.issuingOrganization" /></el-form-item>
          <el-form-item label="签发日期" prop="issuedAt"><el-date-picker v-model="form.issuedAt" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
          <el-form-item label="有效期开始"><el-date-picker v-model="form.validFrom" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
          <el-form-item label="到期日期" :required="isPeriodicType"><el-date-picker v-model="form.expiresAt" type="date" value-format="YYYY-MM-DD" :disabled="!isPeriodicType" style="width: 100%" /></el-form-item>
          <el-form-item label="结论"><el-radio-group v-model="form.result"><el-radio-button v-for="item in resultOptions" :key="item.value" :value="item.value">{{ item.label }}</el-radio-button></el-radio-group></el-form-item>
        </div>
        <el-form-item label="证书范围"><el-input v-model="form.scope" placeholder="检定/校准项目、量程或适用范围" /></el-form-item>
        <el-form-item label="扫描件" required>
          <el-upload :auto-upload="false" :limit="1" accept=".pdf,.jpg,.jpeg,.png" :file-list="fileList" :on-change="fileChanged" :on-remove="fileRemoved">
            <el-button :icon="DocumentAdd">选择 PDF 或图片</el-button>
          </el-upload>
        </el-form-item>
        <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" :rows="3" /></el-form-item>
      </el-form>
      <div class="standard-note">合格的新版本会自动替代同设备、同类型的旧证书；旧版本和附件仍保留用于追溯。</div>
      <template #footer><el-button @click="uploadVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="save">上传归档</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CircleClose, DocumentAdd, Download, UploadFilled } from '@element-plus/icons-vue'
import 'element-plus/es/components/radio-button/style/css'
import 'element-plus/es/components/radio-group/style/css'
import { downloadDeviceCertificate, getDeviceCertificates, getDeviceCertificateSummary, invalidateDeviceCertificate, uploadDeviceCertificate } from '../api'
import { useAuth } from '../utils/auth'

const props = defineProps({ devices: { type: Array, default: () => [] }, stations: { type: Array, default: () => [] } })
const { isAdmin } = useAuth()
const certificateTypes = [
  { value: 'metrology_verification', label: '计量检定证书' },
  { value: 'calibration_report', label: '校准报告' },
  { value: 'installation_acceptance', label: '安装验收报告' },
  { value: 'performance_test', label: '性能测试报告' },
  { value: 'traceability_report', label: '量值溯源报告' }
]
const periodicTypes = ['metrology_verification', 'calibration_report', 'traceability_report']
const resultOptions = [{ label: '合格', value: 'pass' }, { label: '不合格', value: 'fail' }]
const summary = ref({}), rows = ref([]), total = ref(0), loading = ref(false), saving = ref(false)
const filters = reactive({ stationId: null, deviceId: null, certificateType: '', validityStatus: '', page: 1, size: 20 })
const filteredDevices = computed(() => filters.stationId ? props.devices.filter(item => Number(item.stationId) === Number(filters.stationId)) : props.devices)
const uploadVisible = ref(false), formRef = ref(), form = reactive({}), uploadFile = ref(null), fileList = ref([])
const isPeriodicType = computed(() => periodicTypes.includes(form.certificateType))
const localDate = value => {
  const year = value.getFullYear()
  const month = String(value.getMonth() + 1).padStart(2, '0')
  const day = String(value.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}
const today = () => localDate(new Date())
const nextYear = () => { const d = new Date(); d.setFullYear(d.getFullYear() + 1); return localDate(d) }
const certificateTypeName = value => certificateTypes.find(item => item.value === value)?.label || value
const validityName = value => ({ valid: '有效', due: '即将到期', expired: '已过期', no_expiry: '长期有效', superseded: '已替代', invalid: '已作废' }[value] || value)
const validityTag = value => ({ valid: 'success', due: 'warning', expired: 'danger', no_expiry: 'success', superseded: 'info', invalid: 'danger' }[value] || 'info')
const expiryText = days => days < 0 ? `已过期 ${Math.abs(days)} 天` : days === 0 ? '今天到期' : `剩余 ${days} 天`
const rules = { deviceId: [{ required: true, message: '请选择设备', trigger: 'change' }], certificateType: [{ required: true, message: '请选择资料类型', trigger: 'change' }], certificateNo: [{ required: true, message: '请输入证书编号', trigger: 'blur' }], issuingOrganization: [{ required: true, message: '请输入签发机构', trigger: 'blur' }], issuedAt: [{ required: true, message: '请选择签发日期', trigger: 'change' }] }

const loadSummary = async () => { const res = await getDeviceCertificateSummary(); summary.value = res.data || {} }
const load = async () => { loading.value = true; try { const res = await getDeviceCertificates(filters); rows.value = res.data?.records || []; total.value = res.data?.total || 0 } finally { loading.value = false } }
const search = () => { filters.page = 1; load() }
const setValidity = value => { filters.validityStatus = value; filters.page = 1; load() }
const focus = deviceId => { Object.assign(filters, { deviceId, page: 1 }); load() }
const refresh = () => Promise.all([load(), loadSummary()])
const openUpload = () => { Object.assign(form, { deviceId: filters.deviceId || null, certificateType: 'metrology_verification', certificateNo: '', issuingOrganization: '', issuedAt: today(), validFrom: today(), expiresAt: nextYear(), result: 'pass', scope: '', remark: '' }); uploadFile.value = null; fileList.value = []; uploadVisible.value = true }
const typeChanged = () => { form.expiresAt = isPeriodicType.value ? (form.expiresAt || nextYear()) : '' }
const fileChanged = item => { uploadFile.value = item.raw; fileList.value = [item] }
const fileRemoved = () => { uploadFile.value = null; fileList.value = [] }
const save = async () => { await formRef.value.validate(); if (isPeriodicType.value && !form.expiresAt) return ElMessage.warning('周期证书必须填写到期日期'); if (!uploadFile.value) return ElMessage.warning('请选择证书扫描件'); saving.value = true; try { await uploadDeviceCertificate(form.deviceId, form, uploadFile.value); ElMessage.success('设备证书已归档'); uploadVisible.value = false; await refresh() } finally { saving.value = false } }
const invalidate = async row => { const { value } = await ElMessageBox.prompt('作废后记录和附件仍会保留，请填写作废原因', `作废 ${row.certificateNo}`, { inputType: 'textarea', inputValidator: value => value?.trim() ? true : '作废原因不能为空' }); await invalidateDeviceCertificate(row.id, value.trim()); ElMessage.success('证书已作废'); await refresh() }
const download = async row => { const response = await downloadDeviceCertificate(row.id); const url = URL.createObjectURL(response.data); const link = document.createElement('a'); link.href = url; link.download = row.fileName || `${row.certificateNo}.pdf`; link.click(); URL.revokeObjectURL(url) }

defineExpose({ load, focus })
onMounted(refresh)
</script>

<style scoped>
.summary-strip { display: grid; grid-template-columns: repeat(4, minmax(160px, 1fr)); margin-bottom: 14px; background: #fff; border: 1px solid #ebeef5; }
.summary-item { display: flex; align-items: center; justify-content: space-between; min-height: 64px; padding: 0 18px; border: 0; border-right: 1px solid #ebeef5; background: #fff; color: #606266; cursor: pointer; font-size: 14px; }
.summary-item.static { cursor: default; }
.summary-item:last-child { border-right: 0; }
.summary-item strong { color: #303133; font-size: 23px; }
.summary-item.warning strong { color: #e6a23c; }
.summary-item.danger strong { color: #f56c6c; }
.toolbar { display: flex; align-items: center; gap: 10px; padding: 12px 16px; overflow-x: auto; background: #fff; border: 1px solid #ebeef5; border-bottom: 0; }
.push-right { margin-left: auto; flex: 0 0 auto; }
.archive-table { width: 100%; border: 1px solid #ebeef5; }
.item-name { color: #303133; font-weight: 600; }
.cell-sub { margin-top: 3px; overflow: hidden; color: #909399; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.pagination { display: flex; justify-content: flex-end; padding: 16px; background: #fff; border: 1px solid #ebeef5; border-top: 0; }
.form-grid { display: grid; grid-template-columns: 1fr 1fr; column-gap: 18px; }
.standard-note { padding: 10px 12px; background: #f5f7fa; color: #606266; font-size: 13px; }
@media (max-width: 900px) { .summary-strip, .form-grid { grid-template-columns: 1fr 1fr; } }
</style>
