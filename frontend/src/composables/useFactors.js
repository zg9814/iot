import { ref, reactive, onMounted } from 'vue'
import { ElMessage } from 'element-plus/es/components/message/index.mjs'
import { ElMessageBox } from 'element-plus/es/components/message-box/index.mjs'
import { getFactorList, getFactorAll, createFactor, updateFactor, deleteFactor } from '../api'

export function useFactors() {
  const factors = ref([])
  const allFactors = ref([])
  const keyword = ref('')
  const deviceType = ref('')
  const loading = ref(false)
  const total = ref(0)
  const page = ref(1)
  const pageSize = ref(10)

  const dialogVisible = ref(false)
  const formRef = ref()
  const form = reactive({ id: null, code: '', name: '', unit: '', deviceType: 'water', alarmUpper: null, alarmLower: null, enabled: 1 })
  const rules = {
    code: [{ required: true, message: '请输入因子编码', trigger: 'blur' }],
    name: [{ required: true, message: '请输入因子名称', trigger: 'blur' }],
    unit: [{ required: true, message: '请输入单位', trigger: 'blur' }],
    deviceType: [{ required: true, message: '请选择设备类型', trigger: 'change' }]
  }

  const loadFactors = async () => {
    loading.value = true
    try {
      const res = await getFactorList({ keyword: keyword.value, deviceType: deviceType.value, page: page.value, size: pageSize.value })
      factors.value = res.data?.records || []
      total.value = res.data?.total || 0
    } catch (e) { console.error(e) } finally { loading.value = false }
  }

  const loadAllFactors = async () => {
    try {
      const res = await getFactorAll()
      allFactors.value = res.data || []
    } catch (e) { console.error(e) }
  }

  const showDialog = (row) => {
    if (row) {
      Object.assign(form, row)
    } else {
      Object.assign(form, { id: null, code: '', name: '', unit: '', deviceType: 'water', alarmUpper: null, alarmLower: null, enabled: 1 })
    }
    dialogVisible.value = true
  }

  const save = async () => {
    if (formRef.value) {
      try { await formRef.value.validate() } catch { return }
    }
    try {
      if (form.id) {
        await updateFactor(form.id, form)
      } else {
        await createFactor(form)
      }
      ElMessage.success('保存成功')
      dialogVisible.value = false
      loadFactors()
      loadAllFactors()
    } catch (e) { console.error(e) }
  }

  const remove = (row) => {
    ElMessageBox.confirm('确定删除该因子？', '提示', { type: 'warning' }).then(async () => {
      await deleteFactor(row.id)
      ElMessage.success('删除成功')
      loadFactors()
      loadAllFactors()
    }).catch(() => {})
  }

  const handlePageChange = (p) => { page.value = p; loadFactors() }

  onMounted(() => {
    loadFactors()
    loadAllFactors()
  })

  return {
    factors, allFactors, keyword, deviceType, loading, total, page, pageSize,
    dialogVisible, formRef, form, rules,
    loadFactors, loadAllFactors, showDialog, save, remove, handlePageChange
  }
}
