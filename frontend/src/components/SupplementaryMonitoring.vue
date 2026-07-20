<template>
  <el-dialog v-model="visible" title="人工补充监测" width="min(980px, 94vw)" destroy-on-close append-to-body>
    <div v-if="event" class="event-context">
      <div><strong>{{ event.stationName || '-' }}</strong><span>{{ event.deviceName }}</span></div>
      <el-tag :type="supplementalTag(event.supplementalMonitoringStatus)">{{ supplementalName(event.supplementalMonitoringStatus) }}</el-tag>
    </div>

    <template v-if="creating">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="105px">
        <div class="form-grid">
          <el-form-item label="采样时间" prop="sampledAt"><el-date-picker v-model="form.sampledAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width: 100%" /></el-form-item>
          <el-form-item label="报告编号" prop="reportNo"><el-input v-model="form.reportNo" /></el-form-item>
          <el-form-item label="采样位置" prop="samplingLocation"><el-input v-model="form.samplingLocation" /></el-form-item>
          <el-form-item label="检测实验室" prop="laboratory"><el-input v-model="form.laboratory" /></el-form-item>
        </div>
        <el-form-item label="监测项目">
          <el-table :data="form.items" border size="small" class="factor-table">
            <el-table-column label="纳入" width="58" align="center"><template #default="{ row }"><el-checkbox v-model="row.included" /></template></el-table-column>
            <el-table-column label="因子" min-width="145"><template #default="{ row }"><strong>{{ row.factorName }}</strong><div class="cell-sub">{{ row.factorCode }}</div></template></el-table-column>
            <el-table-column label="结果" min-width="135"><template #default="{ row }"><el-input v-model="row.resultValue" :disabled="!row.included" placeholder="如 1.25 或 <0.01" /></template></el-table-column>
            <el-table-column label="单位" width="120"><template #default="{ row }"><el-input v-model="row.unit" :disabled="!row.included" /></template></el-table-column>
            <el-table-column label="分析方法" min-width="190"><template #default="{ row }"><el-input v-model="row.analysisMethod" :disabled="!row.included" placeholder="标准方法或方法编号" /></template></el-table-column>
          </el-table>
        </el-form-item>
        <el-form-item label="监测报告" required>
          <el-upload ref="uploadRef" :auto-upload="false" :limit="1" accept=".pdf,.jpg,.jpeg,.png" :on-change="fileChanged" :on-remove="fileRemoved">
            <el-button :icon="Upload">选择报告</el-button>
            <template #tip><div class="el-upload__tip">支持 PDF、JPG、JPEG、PNG，审核通过后方可恢复运行。</div></template>
          </el-upload>
        </el-form-item>
        <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" :rows="2" /></el-form-item>
      </el-form>
      <el-alert v-if="excludedCount" type="warning" :closable="false" show-icon :title="`当前有 ${excludedCount} 个站点监测因子未纳入，记录将标记为覆盖不完整且不能审核通过。`" />
    </template>

    <template v-else>
      <div class="section-head">
        <span>补充监测记录</span>
        <el-button v-if="event?.status === 'active' && event?.supplementalMonitoringStatus === 'pending'" type="primary" :icon="Plus" @click="beginCreate">登记人工监测</el-button>
      </div>
      <el-table v-loading="loading" :data="records" border class="records-table" empty-text="暂无补充监测记录">
        <el-table-column label="采样时间" width="165"><template #default="{ row }">{{ formatDateTime(row.sampledAt) }}</template></el-table-column>
        <el-table-column label="报告" min-width="165"><template #default="{ row }"><div>{{ row.reportNo }}</div><div class="cell-sub">{{ row.laboratory }}</div></template></el-table-column>
        <el-table-column label="因子覆盖" width="125"><template #default="{ row }"><el-tag :type="row.coverageStatus === 'complete' ? 'success' : 'warning'" size="small">{{ row.coveredFactorCount }}/{{ row.expectedFactorCount }}</el-tag><div v-if="row.missingFactorCodes" class="cell-sub" :title="row.missingFactorCodes">缺 {{ row.missingFactorCodes }}</div></template></el-table-column>
        <el-table-column label="审核" width="110"><template #default="{ row }"><el-tag :type="reviewTag(row.reviewStatus)" size="small">{{ reviewName(row.reviewStatus) }}</el-tag><div v-if="row.reviewerName" class="cell-sub">{{ row.reviewerName }}</div></template></el-table-column>
        <el-table-column label="操作" width="210" fixed="right"><template #default="{ row }">
          <el-button link type="primary" :icon="Download" @click="download(row)">报告</el-button>
          <el-button v-if="isAdmin && row.reviewStatus === 'pending'" link type="success" :icon="Check" @click="approve(row)">通过</el-button>
          <el-button v-if="isAdmin && row.reviewStatus === 'pending'" link type="danger" :icon="Close" @click="reject(row)">驳回</el-button>
        </template></el-table-column>
      </el-table>
    </template>

    <template #footer>
      <template v-if="creating"><el-button @click="creating = false">返回记录</el-button><el-button type="primary" :loading="saving" @click="submit">提交记录</el-button></template>
      <el-button v-else @click="visible = false">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Check, Close, Download, Plus, Upload } from '@element-plus/icons-vue'
import { downloadSupplementaryMonitoring, getSupplementaryFactors, getSupplementaryMonitoring, reviewSupplementaryMonitoring, uploadSupplementaryMonitoring } from '../api'
import { useAuth } from '../utils/auth'
import { formatDateTime } from '../utils/format'

const emit = defineEmits(['changed'])
const { isAdmin } = useAuth()
const visible = ref(false), creating = ref(false), loading = ref(false), saving = ref(false)
const event = ref(null), records = ref([]), factors = ref([]), reportFile = ref(null), formRef = ref(), uploadRef = ref()
const form = reactive({ sampledAt: '', samplingLocation: '', laboratory: '', reportNo: '', items: [], remark: '' })
const rules = {
  sampledAt: [{ required: true, message: '请选择采样时间', trigger: 'change' }],
  samplingLocation: [{ required: true, message: '请输入采样位置', trigger: 'blur' }],
  laboratory: [{ required: true, message: '请输入检测实验室', trigger: 'blur' }],
  reportNo: [{ required: true, message: '请输入报告编号', trigger: 'blur' }]
}
const nowValue = () => new Date(Date.now() - new Date().getTimezoneOffset() * 60000).toISOString().slice(0, 19)
const excludedCount = computed(() => form.items.filter(item => !item.included).length)
const supplementalName = value => ({ pending: '待补充监测', completed: '已完成', exempt: '不可抗力豁免', not_required: '无需补测' }[value] || value || '-')
const supplementalTag = value => ({ pending: 'warning', completed: 'success', exempt: 'info', not_required: 'info' }[value] || 'info')
const reviewName = value => ({ pending: '待审核', approved: '已通过', rejected: '已驳回', incomplete: '覆盖不完整' }[value] || value)
const reviewTag = value => ({ pending: 'warning', approved: 'success', rejected: 'danger', incomplete: 'info' }[value] || 'info')

const load = async () => {
  loading.value = true
  try {
    const [recordsRes, factorsRes] = await Promise.all([getSupplementaryMonitoring(event.value.id), getSupplementaryFactors(event.value.id)])
    records.value = recordsRes.data || []
    factors.value = factorsRes.data || []
  } finally { loading.value = false }
}
const open = async row => { event.value = row; creating.value = false; visible.value = true; await load() }
const beginCreate = () => {
  Object.assign(form, {
    sampledAt: nowValue(), samplingLocation: event.value.stationName || '', laboratory: '', reportNo: '', remark: '',
    items: factors.value.map(item => ({ ...item, included: true, resultValue: '', analysisMethod: '' }))
  })
  reportFile.value = null
  uploadRef.value?.clearFiles()
  creating.value = true
}
const fileChanged = file => { reportFile.value = file.raw }
const fileRemoved = () => { reportFile.value = null }
const submit = async () => {
  await formRef.value.validate()
  const items = form.items.filter(item => item.included).map(({ factorCode, resultValue, unit, analysisMethod }) => ({ factorCode, resultValue, unit, analysisMethod }))
  if (!items.length) return ElMessage.warning('至少纳入一个监测因子')
  const missing = items.find(item => !item.resultValue?.trim() || !item.unit?.trim() || !item.analysisMethod?.trim())
  if (missing) return ElMessage.warning(`${missing.factorCode} 的结果、单位和分析方法必须填写完整`)
  if (!reportFile.value) return ElMessage.warning('请选择人工监测报告')
  if (excludedCount.value) await ElMessageBox.confirm('当前记录未覆盖站点全部启用监测因子，将不能审核通过。确认仍要保存？', '因子覆盖不完整', { type: 'warning' })
  saving.value = true
  try {
    const payload = { sampledAt: form.sampledAt, samplingLocation: form.samplingLocation, laboratory: form.laboratory, reportNo: form.reportNo, items, remark: form.remark }
    await uploadSupplementaryMonitoring(event.value.id, payload, reportFile.value)
    ElMessage.success(excludedCount.value ? '记录已保存，请补齐缺失监测项目' : '补充监测记录已提交审核')
    creating.value = false
    await load()
    emit('changed')
  } finally { saving.value = false }
}
const download = async row => { const response = await downloadSupplementaryMonitoring(row.id); const url = URL.createObjectURL(response.data); const link = document.createElement('a'); link.href = url; link.download = row.fileName || `${row.reportNo}.pdf`; link.click(); URL.revokeObjectURL(url) }
const approve = async row => { await ElMessageBox.confirm('确认该报告覆盖站点全部监测项目，且采样、分析和结果记录符合要求？', '审核人工补充监测', { type: 'warning' }); await reviewSupplementaryMonitoring(row.id, 'approved', '报告及监测项目覆盖审核通过'); ElMessage.success('补充监测已审核通过'); await load(); emit('changed') }
const reject = async row => { const { value } = await ElMessageBox.prompt('请填写驳回原因', '驳回人工补充监测', { inputType: 'textarea', inputValidator: value => value?.trim() ? true : '驳回原因不能为空' }); await reviewSupplementaryMonitoring(row.id, 'rejected', value.trim()); ElMessage.success('记录已驳回'); await load(); emit('changed') }

defineExpose({ open })
</script>

<style scoped>
.event-context { display: flex; align-items: center; justify-content: space-between; margin-bottom: 16px; padding: 10px 12px; border: 1px solid #dcdfe6; background: #f5f7fa; }
.event-context div { display: flex; align-items: center; gap: 14px; color: #606266; }
.event-context strong { color: #303133; }
.form-grid { display: grid; grid-template-columns: 1fr 1fr; column-gap: 18px; }
.section-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; color: #303133; font-weight: 600; }
.records-table, .factor-table { width: 100%; }
.cell-sub { margin-top: 3px; overflow: hidden; color: #909399; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
@media (max-width: 760px) { .form-grid { grid-template-columns: 1fr; } }
</style>
