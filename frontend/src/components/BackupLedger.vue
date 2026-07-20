<template>
  <div class="backup-ledger">
    <div class="toolbar">
      <el-select v-model="filters.stationId" clearable filterable placeholder="站点" style="width: 210px" @change="search">
        <el-option v-for="item in stations" :key="item.id" :label="item.name" :value="item.id" />
      </el-select>
      <el-select v-model="filters.backupType" clearable placeholder="备份范围" style="width: 150px" @change="search">
        <el-option v-for="item in backupTypes" :key="item.value" :label="item.label" :value="item.value" />
      </el-select>
      <el-select v-model="filters.status" clearable placeholder="备份结果" style="width: 130px" @change="search">
        <el-option label="成功" value="success" /><el-option label="失败" value="failed" />
      </el-select>
      <el-select v-model="filters.verificationStatus" clearable placeholder="恢复验证" style="width: 145px" @change="search">
        <el-option label="待验证" value="pending" /><el-option label="通过" value="pass" /><el-option label="未通过" value="fail" /><el-option label="不适用" value="not_applicable" />
      </el-select>
      <el-button type="primary" :icon="Plus" class="push-right" @click="openCreate">登记备份</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" stripe class="ledger-table">
      <el-table-column label="备份" width="90" fixed="left"><template #default="{ row }"><el-tag :type="row.status === 'success' ? 'success' : 'danger'" size="small">{{ row.status === 'success' ? '成功' : '失败' }}</el-tag></template></el-table-column>
      <el-table-column label="恢复验证" width="105"><template #default="{ row }"><el-tag :type="verificationTag(row.verificationStatus)" size="small">{{ verificationName(row.verificationStatus) }}</el-tag></template></el-table-column>
      <el-table-column prop="stationName" label="站点" min-width="145" />
      <el-table-column label="范围 / 数据周期" min-width="210"><template #default="{ row }"><div class="item-name">{{ backupTypeName(row.backupType) }} · {{ row.quarterLabel }}</div><div class="cell-sub">{{ row.periodStart }} 至 {{ row.periodEnd }}</div></template></el-table-column>
      <el-table-column label="备份集 / 存储位置" min-width="260"><template #default="{ row }"><div class="item-name">{{ row.backupSetName || '-' }}</div><div class="cell-sub" :title="row.storageLocation">{{ row.storageLocation || row.failureReason || '-' }}</div></template></el-table-column>
      <el-table-column label="大小" width="100" align="right"><template #default="{ row }">{{ formatSize(row.fileSizeBytes) }}</template></el-table-column>
      <el-table-column label="摘要校验" min-width="190"><template #default="{ row }"><div>{{ row.checksumAlgorithm || '-' }}</div><div class="checksum" :title="row.checksumValue">{{ row.checksumValue || '-' }}</div></template></el-table-column>
      <el-table-column label="完成时间" width="170"><template #default="{ row }">{{ formatDateTime(row.completedAt) }}</template></el-table-column>
      <el-table-column prop="operatorName" label="登记人" width="100" />
      <el-table-column label="验证证据" min-width="170"><template #default="{ row }"><div>{{ verificationMethodName(row.verificationMethod) }}</div><div v-if="row.restoredItemCount" class="cell-sub">已恢复/读取 {{ row.restoredItemCount }} 项 · {{ row.verifierName || '-' }}</div></template></el-table-column>
      <el-table-column v-if="isAdmin" label="操作" width="105" fixed="right"><template #default="{ row }"><el-button v-if="row.status === 'success' && row.verificationStatus !== 'pass'" type="primary" link :icon="CircleCheck" @click="openVerify(row)">恢复验证</el-button></template></el-table-column>
    </el-table>
    <div class="pagination"><el-pagination v-model:current-page="filters.page" :page-size="filters.size" :total="total" background layout="total, prev, pager, next" @current-change="load" /></div>

    <div class="standard-note">空气站监测数据按 HJ 818-2018 每季度至少备份一次；成功备份需记录文件摘要，并通过抽样或全量恢复验证证明备份可用。水站运行记录可使用同一台账归档。</div>

    <el-dialog v-model="createVisible" title="登记数据备份" width="760px" destroy-on-close>
      <el-form ref="createFormRef" :model="form" :rules="rules" label-width="105px">
        <div class="form-grid">
          <el-form-item label="站点" prop="stationId"><el-select v-model="form.stationId" filterable style="width: 100%"><el-option v-for="item in stations" :key="item.id" :label="item.name" :value="item.id" /></el-select></el-form-item>
          <el-form-item label="备份范围" prop="backupType"><el-select v-model="form.backupType" style="width: 100%"><el-option v-for="item in backupTypes" :key="item.value" :label="item.label" :value="item.value" /></el-select></el-form-item>
          <el-form-item label="数据开始" prop="periodStart"><el-date-picker v-model="form.periodStart" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
          <el-form-item label="数据结束" prop="periodEnd"><el-date-picker v-model="form.periodEnd" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
          <el-form-item label="开始时间" prop="startedAt"><el-date-picker v-model="form.startedAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width: 100%" /></el-form-item>
          <el-form-item label="完成时间" prop="completedAt"><el-date-picker v-model="form.completedAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width: 100%" /></el-form-item>
          <el-form-item label="备份结果" prop="status"><el-select v-model="form.status" style="width: 100%"><el-option label="成功" value="success" /><el-option label="失败" value="failed" /></el-select></el-form-item>
          <el-form-item v-if="form.status === 'success'" label="文件大小" prop="fileSizeMb"><el-input-number v-model="form.fileSizeMb" :min="0.001" :precision="3" controls-position="right" style="width: 100%"><template #suffix>MB</template></el-input-number></el-form-item>
          <el-form-item v-if="form.status === 'success'" label="备份集名称" prop="backupSetName"><el-input v-model="form.backupSetName" /></el-form-item>
          <el-form-item v-if="form.status === 'success'" label="摘要算法" prop="checksumAlgorithm"><el-select v-model="form.checksumAlgorithm" style="width: 100%"><el-option label="SHA-256" value="SHA-256" /><el-option label="SHA-512" value="SHA-512" /><el-option label="MD5" value="MD5" /></el-select></el-form-item>
        </div>
        <el-form-item v-if="form.status === 'success'" label="存储位置" prop="storageLocation"><el-input v-model="form.storageLocation" placeholder="NAS、对象存储桶或离线介质编号及路径" /></el-form-item>
        <el-form-item v-if="form.status === 'success'" label="摘要校验值" prop="checksumValue"><el-input v-model="form.checksumValue" class="monospace" placeholder="填写备份文件实际计算出的十六进制摘要" /></el-form-item>
        <el-form-item v-else label="失败原因" prop="failureReason"><el-input v-model="form.failureReason" type="textarea" :rows="3" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" :rows="2" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="createVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="saveCreate">保存记录</el-button></template>
    </el-dialog>

    <el-dialog v-model="verifyVisible" title="备份恢复验证" width="600px" destroy-on-close>
      <div class="verify-context">{{ verifyTarget?.stationName }} · {{ verifyTarget?.backupSetName }} · {{ verifyTarget?.periodStart }} 至 {{ verifyTarget?.periodEnd }}</div>
      <el-form ref="verifyFormRef" :model="verifyForm" :rules="verifyRules" label-width="110px">
        <el-form-item label="验证方式" prop="method"><el-select v-model="verifyForm.method" style="width: 100%"><el-option label="抽样恢复" value="sample_restore" /><el-option label="全量恢复" value="full_restore" /></el-select></el-form-item>
        <el-form-item label="验证结论" prop="result"><el-radio-group v-model="verifyForm.result"><el-radio-button value="pass">通过</el-radio-button><el-radio-button value="fail">未通过</el-radio-button></el-radio-group></el-form-item>
        <el-form-item label="恢复/读取数量" prop="restoredItemCount"><el-input-number v-model="verifyForm.restoredItemCount" :min="1" :precision="0" controls-position="right" style="width: 100%" /></el-form-item>
        <el-form-item label="验证说明" :required="verifyForm.result === 'fail'"><el-input v-model="verifyForm.remark" type="textarea" :rows="3" placeholder="记录恢复位置、抽样范围、读取结果；未通过时填写原因" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="verifyVisible = false">取消</el-button><el-button type="primary" :loading="saving" @click="saveVerify">确认验证</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { CircleCheck, Plus } from '@element-plus/icons-vue'
import 'element-plus/es/components/radio-button/style/css'
import 'element-plus/es/components/radio-group/style/css'
import { createBackupRecord, getBackupRecords, verifyBackupRecord } from '../api'
import { useAuth } from '../utils/auth'
import { formatDateTime } from '../utils/format'

const props = defineProps({ stations: { type: Array, default: () => [] } })
const emit = defineEmits(['changed'])
const { isAdmin } = useAuth()
const backupTypes = [{ label: '监测数据', value: 'monitoring_data' }, { label: '运行记录', value: 'operation_records' }, { label: '完整备份', value: 'full' }]
const rows = ref([]), total = ref(0), loading = ref(false), saving = ref(false)
const filters = reactive({ stationId: null, backupType: '', status: '', verificationStatus: '', page: 1, size: 20 })
const createVisible = ref(false), createFormRef = ref(), form = reactive({})
const verifyVisible = ref(false), verifyFormRef = ref(), verifyForm = reactive({}), verifyTarget = ref(null)
const rules = { stationId: [{ required: true, message: '请选择站点', trigger: 'change' }], backupType: [{ required: true, message: '请选择备份范围', trigger: 'change' }], periodStart: [{ required: true, message: '请选择数据开始日期', trigger: 'change' }], periodEnd: [{ required: true, message: '请选择数据结束日期', trigger: 'change' }], startedAt: [{ required: true, message: '请选择开始时间', trigger: 'change' }], completedAt: [{ required: true, message: '请选择完成时间', trigger: 'change' }], status: [{ required: true, message: '请选择备份结果', trigger: 'change' }] }
const verifyRules = { method: [{ required: true, message: '请选择验证方式', trigger: 'change' }], result: [{ required: true, message: '请选择验证结论', trigger: 'change' }], restoredItemCount: [{ required: true, message: '请输入恢复或读取数量', trigger: 'change' }] }
const pad = value => String(value).padStart(2, '0')
const localDate = value => `${value.getFullYear()}-${pad(value.getMonth() + 1)}-${pad(value.getDate())}`
const localDateTime = value => `${localDate(value)}T${pad(value.getHours())}:${pad(value.getMinutes())}:${pad(value.getSeconds())}`
const previousQuarter = () => { const now = new Date(); const currentStartMonth = Math.floor(now.getMonth() / 3) * 3; const end = new Date(now.getFullYear(), currentStartMonth, 0); const start = new Date(end.getFullYear(), end.getMonth() - 2, 1); return [localDate(start), localDate(end)] }
const backupTypeName = value => backupTypes.find(item => item.value === value)?.label || value
const verificationName = value => ({ pending: '待验证', pass: '通过', fail: '未通过', not_applicable: '不适用' }[value] || value)
const verificationTag = value => ({ pending: 'warning', pass: 'success', fail: 'danger', not_applicable: 'info' }[value] || 'info')
const verificationMethodName = value => ({ sample_restore: '抽样恢复', full_restore: '全量恢复' }[value] || '-')
const formatSize = value => !value ? '-' : value >= 1073741824 ? `${(value / 1073741824).toFixed(2)} GB` : `${(value / 1048576).toFixed(2)} MB`
const load = async () => { loading.value = true; try { const res = await getBackupRecords(filters); rows.value = res.data?.records || []; total.value = res.data?.total || 0 } finally { loading.value = false } }
const search = () => { filters.page = 1; load() }
const focus = verificationStatus => { Object.assign(filters, { verificationStatus: verificationStatus || '', page: 1 }); load() }
const openCreate = () => { const [periodStart, periodEnd] = previousQuarter(); const now = new Date(); Object.assign(form, { stationId: filters.stationId || null, backupType: 'monitoring_data', periodStart, periodEnd, startedAt: localDateTime(new Date(now.getTime() - 5 * 60000)), completedAt: localDateTime(now), status: 'success', backupSetName: '', storageLocation: '', fileSizeMb: 1, checksumAlgorithm: 'SHA-256', checksumValue: '', failureReason: '', remark: '' }); createVisible.value = true }
const saveCreate = async () => { await createFormRef.value.validate(); if (form.status === 'success' && (!form.backupSetName || !form.storageLocation || !form.checksumValue || !form.fileSizeMb)) return ElMessage.warning('成功备份必须填写备份集、存储位置、文件大小和摘要校验值'); if (form.status === 'failed' && !form.failureReason?.trim()) return ElMessage.warning('备份失败必须填写失败原因'); saving.value = true; try { const payload = { ...form, fileSizeBytes: form.status === 'success' ? Math.round(form.fileSizeMb * 1048576) : null }; delete payload.fileSizeMb; await createBackupRecord(payload); ElMessage.success('备份记录已保存'); createVisible.value = false; await load(); emit('changed') } finally { saving.value = false } }
const openVerify = row => { verifyTarget.value = row; Object.assign(verifyForm, { method: 'sample_restore', result: 'pass', restoredItemCount: 1, remark: '' }); verifyVisible.value = true }
const saveVerify = async () => { await verifyFormRef.value.validate(); if (verifyForm.result === 'fail' && !verifyForm.remark?.trim()) return ElMessage.warning('验证未通过时必须填写原因'); saving.value = true; try { await verifyBackupRecord(verifyTarget.value.id, verifyForm); ElMessage.success('恢复验证已记录'); verifyVisible.value = false; await load(); emit('changed') } finally { saving.value = false } }

defineExpose({ load, focus })
</script>

<style scoped>
.toolbar { display: flex; align-items: center; gap: 10px; padding: 12px 16px; overflow-x: auto; border: 1px solid #ebeef5; border-bottom: 0; background: #fff; }
.push-right { margin-left: auto; flex: 0 0 auto; }
.ledger-table { width: 100%; border: 1px solid #ebeef5; }
.item-name { color: #303133; font-weight: 600; }
.cell-sub { margin-top: 3px; overflow: hidden; color: #909399; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.checksum { max-width: 175px; margin-top: 3px; overflow: hidden; color: #909399; font-family: Consolas, monospace; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.pagination { display: flex; justify-content: flex-end; padding: 16px; border: 1px solid #ebeef5; border-top: 0; background: #fff; }
.standard-note { margin-top: 14px; padding: 11px 13px; border-left: 3px solid #409eff; background: #f5f7fa; color: #606266; font-size: 13px; line-height: 1.6; }
.form-grid { display: grid; grid-template-columns: 1fr 1fr; column-gap: 18px; }
.monospace :deep(input) { font-family: Consolas, monospace; }
.verify-context { margin-bottom: 16px; padding: 10px 12px; background: #f5f7fa; color: #606266; }
@media (max-width: 900px) { .form-grid { grid-template-columns: 1fr; } }
</style>
