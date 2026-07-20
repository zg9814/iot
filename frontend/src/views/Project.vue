<template>
  <div class="project-page">
    <el-tabs v-model="activeTab">
      <el-tab-pane label="项目管理" name="project">
        <el-card>
          <div class="filter-bar">
            <el-input v-model="keyword" placeholder="搜索项目" clearable style="width: 200px" @clear="loadProjects" @keyup.enter="loadProjects" />
            <el-button v-if="isAdmin" type="primary" style="margin-left: auto" @click="showProjectDialog()">新增项目</el-button>
          </div>
          <el-table :data="projects" stripe style="margin-top: 16px" v-loading="loading">
            <el-table-column prop="name" label="项目名称" />
            <el-table-column prop="manager" label="负责人" width="120" />
            <el-table-column prop="startDate" label="开始日期" width="120" />
            <el-table-column prop="endDate" label="结束日期" width="120" />
            <el-table-column prop="status" label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="row.status === 'active' ? 'success' : row.status === 'completed' ? 'info' : 'warning'" size="small">{{ statusMap[row.status] }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="description" label="描述" show-overflow-tooltip />
            <el-table-column label="操作" width="140">
              <template #default="{ row }">
                <el-button v-if="isAdmin" type="primary" link size="small" @click="showProjectDialog(row)">编辑</el-button>
                <el-button v-if="isAdmin" type="danger" link size="small" @click="deleteProjectItem(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination v-if="total > 0" style="margin-top: 16px; justify-content: flex-end" :current-page="page" :page-size="pageSize" :total="total" layout="total, prev, pager, next" @current-change="handlePageChange" />
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="人员管理" name="member">
        <el-card>
          <div class="filter-bar">
            <el-input v-model="memberKeyword" placeholder="搜索人员" clearable style="width: 200px" @clear="loadMembers" @keyup.enter="loadMembers" />
            <el-button v-if="isAdmin" type="primary" style="margin-left: auto" @click="showMemberDialog()">新增人员</el-button>
          </div>
          <el-table :data="memberList" stripe style="margin-top: 16px" v-loading="memberLoading">
            <el-table-column prop="name" label="姓名" width="120" />
            <el-table-column prop="position" label="职位" width="120" />
            <el-table-column prop="phone" label="电话" width="140" />
            <el-table-column prop="email" label="邮箱" />
            <el-table-column label="操作" width="140">
              <template #default="{ row }">
                <el-button v-if="isAdmin" type="primary" link size="small" @click="showMemberDialog(row)">编辑</el-button>
                <el-button v-if="isAdmin" type="danger" link size="small" @click="deleteMemberItem(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination v-if="memberTotal > 0" style="margin-top: 16px; justify-content: flex-end" :current-page="memberPage" :page-size="memberPageSize" :total="memberTotal" layout="total, prev, pager, next" @current-change="(p) => { memberPage = p; loadMembers() }" />
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="站点管理" name="station">
        <el-card>
          <div class="filter-bar">
            <el-button v-if="isAdmin" type="primary" style="margin-left: auto" @click="showStationDialog()">新增站点</el-button>
          </div>
          <el-table :data="stationList" stripe style="margin-top: 16px" v-loading="stationLoading">
            <el-table-column prop="name" label="站点名称" width="160" />
            <el-table-column prop="location" label="位置" />
            <el-table-column prop="projectName" label="所属项目" width="160" />
            <el-table-column label="运维工程师" width="200">
              <template #default="{ row }">{{ getEngineerNames(row) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="140">
              <template #default="{ row }">
                <el-button v-if="isAdmin" type="primary" link size="small" @click="showStationDialog(row)">编辑</el-button>
                <el-button v-if="isAdmin" type="danger" link size="small" @click="deleteStationItem(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-pagination v-if="stationTotal > 0" style="margin-top: 16px; justify-content: flex-end" :current-page="stationPage" :page-size="10" :total="stationTotal" layout="total, prev, pager, next" @current-change="(p) => { stationPage = p; loadStations() }" />
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="projectDialogVisible" :title="projectForm.id ? '编辑项目' : '新增项目'" width="600px">
      <el-form ref="projectFormRef" :model="projectForm" :rules="projectRules" label-width="90px">
        <el-form-item label="项目名称"><el-input v-model="projectForm.name" /></el-form-item>
        <el-form-item label="负责人"><el-input v-model="projectForm.manager" /></el-form-item>
        <el-form-item label="起止日期">
          <el-date-picker v-model="projectDateRange" type="daterange" range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="projectForm.status">
            <el-option label="进行中" value="active" />
            <el-option label="已完成" value="completed" />
            <el-option label="已暂停" value="paused" />
          </el-select>
        </el-form-item>
        <el-form-item label="关联站点">
          <el-select v-model="projectForm.stationIds" multiple clearable filterable>
            <el-option v-for="s in stationStore.list" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="关联人员">
          <el-select v-model="projectForm.memberIds" multiple clearable filterable>
            <el-option v-for="m in memberStore.list" :key="m.id" :label="m.name" :value="m.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="描述"><el-input v-model="projectForm.description" type="textarea" :rows="3" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="projectDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveProject">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="memberDialogVisible" :title="memberForm.id ? '编辑人员' : '新增人员'" width="500px">
      <el-form ref="memberFormRef" :model="memberForm" :rules="memberRules" label-width="80px">
        <el-form-item label="姓名"><el-input v-model="memberForm.name" /></el-form-item>
        <el-form-item label="职位">
          <el-select v-model="memberForm.position">
            <el-option label="运维工程师" value="运维工程师" />
            <el-option label="数据分析人员" value="数据分析人员" />
            <el-option label="运维主管" value="运维主管" />
          </el-select>
        </el-form-item>
        <el-form-item label="账号"><el-input v-model="memberForm.username" placeholder="登录用户名" /></el-form-item>
        <el-form-item label="密码"><el-input v-model="memberForm.password" type="password" placeholder="默认123456" /></el-form-item>
        <el-form-item label="电话"><el-input v-model="memberForm.phone" /></el-form-item>
        <el-form-item label="邮箱"><el-input v-model="memberForm.email" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="memberDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveMember">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="stationDialogVisible" :title="stationForm.id ? '编辑站点' : '新增站点'" width="500px">
      <el-form ref="stationFormRef" :model="stationForm" :rules="stationRules" label-width="90px">
        <el-form-item label="站点名称"><el-input v-model="stationForm.name" /></el-form-item>
        <el-form-item label="位置"><el-input v-model="stationForm.location" /></el-form-item>
        <el-form-item label="所属项目">
          <el-select v-model="stationForm.projectId" clearable filterable>
            <el-option v-for="p in projectList" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="运维工程师">
          <el-select v-model="stationForm.engineerIds" multiple clearable filterable>
            <el-option v-for="m in executionMembers" :key="m.id" :label="m.name" :value="m.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="主要负责人">
          <el-select v-model="stationForm.primaryEngineerId" clearable filterable placeholder="多人负责时请选择">
            <el-option v-for="m in selectedStationEngineers" :key="m.id" :label="m.name" :value="m.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="stationDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveStation">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus/es/components/message/index.mjs'
import { ElMessageBox } from 'element-plus/es/components/message-box/index.mjs'
import { getProjectList, getProjectById, createProject, updateProject, deleteProject, getMemberList, createMember, updateMember, deleteMember, getStationList, getStationById, createStation, updateStation, deleteStation } from '../api'
import { useStationStore } from '../stores/station'
import { useMemberStore } from '../stores/member'
import { formatLocalDateForApi } from '../utils/format'

const stationStore = useStationStore()
const memberStore = useMemberStore()
const executionMembers = computed(() => memberStore.list.filter(m => m.position === '运维工程师' && m.userId))

import { useAuth } from '../utils/auth'

const activeTab = ref('project')
const { isAdmin } = useAuth()
const statusMap = { active: '进行中', completed: '已完成', paused: '已暂停' }

// Project
const projects = ref([])
const loading = ref(false)
const keyword = ref('')
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)

const loadProjects = async () => {
  loading.value = true
  try {
    const res = await getProjectList({ keyword: keyword.value, page: page.value, size: pageSize.value })
    projects.value = res.data?.records || []
    total.value = res.data?.total || 0
  } catch (e) { console.error(e) } finally { loading.value = false }
}
const handlePageChange = (p) => { page.value = p; loadProjects() }

const projectDateRange = ref([])
const projectDialogVisible = ref(false)
const projectFormRef = ref()
const projectForm = reactive({ id: null, name: '', manager: '', startDate: '', endDate: '', status: 'active', stationIds: [], memberIds: [], description: '' })
const projectRules = {
  name: [{ required: true, message: '请输入项目名称', trigger: 'blur' }],
  manager: [{ required: true, message: '请输入负责人', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }]
}

const showProjectDialog = async (row) => {
  if (row) {
    try {
      const res = await getProjectById(row.id)
      const detail = res.data
      Object.assign(projectForm, {
        id: detail.id, name: detail.name, manager: detail.manager || '',
        startDate: detail.startDate, endDate: detail.endDate, status: detail.status || 'active',
        stationIds: (detail.stations || []).map(s => s.id),
        memberIds: (detail.members || []).map(m => m.id), description: detail.description || ''
      })
    } catch (e) { Object.assign(projectForm, { ...row, stationIds: [], memberIds: [] }) }
    projectDateRange.value = row.startDate && row.endDate ? [new Date(row.startDate), new Date(row.endDate)] : []
  } else {
    Object.assign(projectForm, { id: null, name: '', manager: '', startDate: '', endDate: '', status: 'active', stationIds: [], memberIds: [], description: '' })
    projectDateRange.value = []
  }
  projectDialogVisible.value = true
}

const saveProject = async () => {
  try { await projectFormRef.value.validate() } catch { return }
  if (projectDateRange.value?.length === 2) {
    projectForm.startDate = formatLocalDateForApi(projectDateRange.value[0])
    projectForm.endDate = formatLocalDateForApi(projectDateRange.value[1])
  }
  try {
    if (projectForm.id) { await updateProject(projectForm.id, projectForm) }
    else { await createProject(projectForm) }
    ElMessage.success('保存成功')
    projectDialogVisible.value = false
    loadProjects()
  } catch (e) { console.error(e) }
}

const deleteProjectItem = (row) => {
  ElMessageBox.confirm('确定删除该项目？', '提示', { type: 'warning' }).then(async () => {
    await deleteProject(row.id)
    ElMessage.success('删除成功')
    loadProjects()
  }).catch(() => {})
}

// Member
const memberList = ref([])
const memberLoading = ref(false)
const memberKeyword = ref('')
const memberTotal = ref(0)
const memberPage = ref(1)
const memberPageSize = ref(10)

const loadMembers = async () => {
  memberLoading.value = true
  try {
    const res = await getMemberList({ keyword: memberKeyword.value, page: memberPage.value, size: memberPageSize.value })
    memberList.value = res.data?.records || []
    memberTotal.value = res.data?.total || 0
  } catch (e) { console.error(e) } finally { memberLoading.value = false }
}

const memberDialogVisible = ref(false)
const memberFormRef = ref()
const memberForm = reactive({ id: null, name: '', position: '运维工程师', phone: '', email: '', username: '', password: '' })
const memberRules = {
  name: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  phone: [{ pattern: /^1[3-9]\d{9}$/, message: '请输入正确的手机号', trigger: 'blur' }]
}

const showMemberDialog = (row) => {
  if (row) { Object.assign(memberForm, row) }
  else { Object.assign(memberForm, { id: null, name: '', position: '运维工程师', phone: '', email: '', username: '', password: '' }) }
  memberDialogVisible.value = true
}

const saveMember = async () => {
  if (memberFormRef.value) { try { await memberFormRef.value.validate() } catch { return } }
  try {
    if (memberForm.id) { await updateMember(memberForm.id, memberForm) }
    else { await createMember(memberForm) }
    ElMessage.success('保存成功')
    memberDialogVisible.value = false
    loadMembers()
    memberStore.invalidate()
  } catch (e) { console.error(e) }
}

const deleteMemberItem = (row) => {
  ElMessageBox.confirm('确定删除该人员？', '提示', { type: 'warning' }).then(async () => {
    await deleteMember(row.id)
    ElMessage.success('删除成功')
    loadMembers()
    memberStore.invalidate()
  }).catch(() => {})
}

// Station
const stationList = ref([])
const stationLoading = ref(false)
const stationTotal = ref(0)
const stationPage = ref(1)
const projectList = ref([])

const loadStations = async () => {
  stationLoading.value = true
  try {
    const res = await getStationList({ page: stationPage.value, size: 10 })
    stationList.value = res.data?.records || []
    stationTotal.value = res.data?.total || 0
  } catch (e) { console.error(e) } finally { stationLoading.value = false }
}

const getEngineerNames = (row) => {
  if (!row.engineerIds || row.engineerIds.length === 0) return '-'
  return row.engineerIds.map(id => {
    const m = memberStore.list.find(x => x.id === id)
    return m ? `${m.name}${id === row.primaryEngineerId ? '（主要）' : ''}` : id
  }).join('、')
}

const stationDialogVisible = ref(false)
const stationFormRef = ref()
const stationForm = reactive({ id: null, name: '', location: '', projectId: null, engineerIds: [], primaryEngineerId: null })
const selectedStationEngineers = computed(() => executionMembers.value
  .filter(m => stationForm.engineerIds.includes(m.id)))
const stationRules = { name: [{ required: true, message: '请输入站点名称', trigger: 'blur' }] }

const showStationDialog = async (row) => {
  try {
    const res = await getProjectList({ page: 1, size: 100 })
    projectList.value = res.data?.records || []
  } catch (e) { projectList.value = projects.value }
  if (row) {
    try {
      const res = await getStationById(row.id)
      const s = res.data
      Object.assign(stationForm, { id: s.id, name: s.name, location: s.location || '', projectId: s.projectId || null, engineerIds: s.engineerIds || [], primaryEngineerId: s.primaryEngineerId || null })
    } catch (e) { Object.assign(stationForm, { id: row.id, name: row.name, location: row.location || '', projectId: row.projectId || null, engineerIds: [], primaryEngineerId: null }) }
  } else {
    Object.assign(stationForm, { id: null, name: '', location: '', projectId: null, engineerIds: [], primaryEngineerId: null })
  }
  stationDialogVisible.value = true
}

const saveStation = async () => {
  try { await stationFormRef.value.validate() } catch { return }
  try {
    if (stationForm.primaryEngineerId && !stationForm.engineerIds.includes(stationForm.primaryEngineerId)) {
      ElMessage.warning('主要负责人必须包含在运维工程师中')
      return
    }
    if (stationForm.id) { await updateStation(stationForm.id, stationForm) }
    else { await createStation(stationForm) }
    ElMessage.success('保存成功')
    stationDialogVisible.value = false
    loadStations()
    stationStore.invalidate()
  } catch (e) { console.error(e) }
}

const deleteStationItem = (row) => {
  ElMessageBox.confirm('确定删除该站点？', '提示', { type: 'warning' }).then(async () => {
    await deleteStation(row.id)
    ElMessage.success('删除成功')
    loadStations()
    stationStore.invalidate()
  }).catch(() => {})
}

onMounted(() => {
  loadProjects()
  loadMembers()
  loadStations()
  stationStore.fetchAll()
  memberStore.fetchAll()
})
</script>

<style scoped>
.project-page { background: #fff; border-radius: 8px; padding: 20px; }
.filter-bar { display: flex; align-items: center; flex-wrap: wrap; }
</style>
