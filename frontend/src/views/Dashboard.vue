<template>
  <div class="dashboard">
    <template v-if="loading && !loaded">
      <div class="metrics-panel skeleton-panel"><el-skeleton :rows="2" animated /></div>
      <div class="dashboard-grid">
        <section class="work-panel panel-wide"><el-skeleton :rows="7" animated /></section>
        <section class="work-panel"><el-skeleton :rows="7" animated /></section>
      </div>
    </template>

    <template v-else>
      <section class="metrics-panel" aria-label="运行指标">
        <button class="metric" type="button" @click="router.push('/device')">
          <span class="metric-icon"><el-icon><Monitor /></el-icon></span>
          <span class="metric-content">
            <span class="metric-label">设备总数</span>
            <strong>{{ stats.deviceStats?.total || 0 }}</strong>
          </span>
        </button>
        <button class="metric" type="button" @click="router.push('/device')">
          <span class="metric-icon metric-icon-success"><el-icon><CircleCheck /></el-icon></span>
          <span class="metric-content">
            <span class="metric-label">在线设备</span>
            <strong>{{ stats.deviceStats?.online || 0 }}</strong>
            <span class="metric-note">在线率 {{ onlineRate }}%</span>
          </span>
        </button>
        <button class="metric" type="button" @click="router.push('/alarm')">
          <span class="metric-icon" :class="{ 'metric-icon-danger': (stats.alarmStats?.active || 0) > 0 }"><el-icon><Warning /></el-icon></span>
          <span class="metric-content">
            <span class="metric-label">活跃报警</span>
            <strong>{{ stats.alarmStats?.active || 0 }}</strong>
          </span>
        </button>
        <button class="metric" type="button" @click="router.push('/task')">
          <span class="metric-icon" :class="{ 'metric-icon-warning': (stats.taskStats?.overdue || 0) > 0 }"><el-icon><Document /></el-icon></span>
          <span class="metric-content">
            <span class="metric-label">待处理任务</span>
            <strong>{{ stats.taskStats?.pending || 0 }}</strong>
            <span v-if="stats.taskStats?.overdue" class="metric-note danger-text">其中逾期 {{ stats.taskStats.overdue }}</span>
          </span>
        </button>
      </section>

      <div class="dashboard-grid dashboard-primary">
        <section class="work-panel panel-wide">
          <div class="panel-header">
            <div>
              <h2>最新报警</h2>
              <span>{{ stats.alarmStats?.active || 0 }} 条待处理</span>
            </div>
            <el-button link type="primary" @click="router.push('/alarm')">查看全部</el-button>
          </div>
          <el-table :data="stats.alarms || []" size="small" class="dashboard-table" empty-text="暂无报警记录">
            <el-table-column prop="deviceName" label="设备" min-width="120" />
            <el-table-column prop="factorName" label="因子" min-width="100" />
            <el-table-column prop="alarmType" label="类型" width="90">
              <template #default="{ row }">
                <span class="status-text" :class="row.alarmType === 'offline' ? 'status-muted' : 'status-danger'">
                  <i></i>{{ alarmTypeMap[row.alarmType] || row.alarmType }}
                </span>
              </template>
            </el-table-column>
            <el-table-column prop="alarmValue" label="触发值" width="90" />
            <el-table-column prop="status" label="状态" width="90">
              <template #default="{ row }">{{ statusMap[row.status] || row.status }}</template>
            </el-table-column>
            <el-table-column label="时间" width="160">
              <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
            </el-table-column>
          </el-table>
        </section>

        <section class="work-panel attention-panel">
          <div class="panel-header">
            <div><h2>需要关注</h2><span>{{ attentionCount }} 项异常或待办</span></div>
          </div>
          <div v-if="attentionItems.length" class="attention-list">
            <button v-for="item in attentionItems" :key="item.label" type="button" class="attention-item" @click="router.push(item.path)">
              <span class="attention-marker" :class="item.level"></span>
              <span class="attention-copy"><strong>{{ item.label }}</strong><small>{{ item.detail }}</small></span>
              <span class="attention-value">{{ item.value }}</span>
              <el-icon><ArrowRight /></el-icon>
            </button>
          </div>
          <div v-else class="all-clear">
            <el-icon><CircleCheck /></el-icon>
            <strong>当前无异常待办</strong>
            <span>设备、任务与台账状态正常</span>
          </div>
        </section>
      </div>

      <div class="dashboard-grid">
        <section class="work-panel panel-wide">
          <div class="panel-header">
            <div>
              <h2>近期计划</h2>
              <span>逾期 {{ stats.taskStats?.overdue || 0 }} · 7天内到期 {{ stats.taskStats?.dueSoon || 0 }}</span>
            </div>
            <el-button link type="primary" @click="router.push('/task')">进入任务</el-button>
          </div>
          <el-table :data="stats.dueTasks || []" size="small" class="dashboard-table" empty-text="近期没有到期计划" @row-click="router.push('/task')">
            <el-table-column prop="title" label="任务" min-width="180" />
            <el-table-column prop="stationName" label="站点" width="130" />
            <el-table-column prop="deviceName" label="设备" width="130" />
            <el-table-column label="作业类别" width="110">
              <template #default="{ row }">{{ operationTypeMap[row.operationType] || '-' }}</template>
            </el-table-column>
            <el-table-column label="计划截止" width="160">
              <template #default="{ row }"><span :class="{ 'danger-text': row.dueStatus === 'overdue' }">{{ formatDateTime(row.dueAt) }}</span></template>
            </el-table-column>
          </el-table>
        </section>

        <section class="work-panel availability-panel">
          <div class="panel-header"><div><h2>设备可用性</h2><span>当前连接状态</span></div></div>
          <div class="availability-value">{{ onlineRate }}<small>%</small></div>
          <div class="availability-track" aria-label="设备在线率">
            <span :style="{ width: `${onlineRate}%` }"></span>
          </div>
          <div class="availability-legend">
            <span><i class="online-dot"></i>在线 <strong>{{ stats.deviceStats?.online || 0 }}</strong></span>
            <span><i class="offline-dot"></i>离线 <strong>{{ stats.deviceStats?.offline || 0 }}</strong></span>
          </div>
          <el-button class="availability-action" @click="router.push('/device')">查看设备</el-button>
        </section>
      </div>

      <section class="work-panel stations-panel">
        <div class="panel-header">
          <div><h2>站点概览</h2><span>共 {{ (stats.stations || []).length }} 个站点</span></div>
          <el-button link type="primary" @click="router.push('/map')">查看地图</el-button>
        </div>
        <el-table :data="stats.stations || []" size="small" class="dashboard-table" empty-text="暂无站点">
          <el-table-column prop="name" label="站点名称" min-width="180" />
          <el-table-column prop="location" label="位置" min-width="240" />
          <el-table-column label="操作" width="90" align="right">
            <template #default><el-button link type="primary" @click="router.push('/map')">定位</el-button></template>
          </el-table-column>
        </el-table>
      </section>
    </template>
  </div>
</template>

<script setup>
import { computed, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight, CircleCheck, Document, Monitor, Warning } from '@element-plus/icons-vue'
import { getDashboard } from '../api'
import { formatDateTime } from '../utils/format'

const router = useRouter()
const stats = ref({})
const loading = ref(false)
const loaded = ref(false)

const alarmTypeMap = { upper: '超标', lower: '低于下限', offline: '掉线', rate: '突变' }
const statusMap = { active: '待处理', handled: '已处理', resolved: '已解决' }
const operationTypeMap = { repair: '故障维修', maintenance: '例行维护', calibration: '校准质控', inspection: '巡检核查', data_quality: '数据异常' }

const onlineRate = computed(() => {
  const total = Number(stats.value.deviceStats?.total || 0)
  return total ? Math.round(Number(stats.value.deviceStats?.online || 0) / total * 100) : 0
})

const attentionItems = computed(() => {
  const items = []
  const task = stats.value.taskStats || {}
  const material = stats.value.materialStats || {}
  const qc = stats.value.qcStats || {}
  const ledger = stats.value.ledgerStats || {}
  if (task.overdue) items.push({ label: '逾期任务', detail: '已超过计划截止时间', value: task.overdue, path: '/task', level: 'danger' })
  if (material.outOfStock) items.push({ label: '物资缺货', detail: '库存已耗尽', value: material.outOfStock, path: '/material', level: 'danger' })
  if (material.lowStock) items.push({ label: '库存不足', detail: '低于库存预警线', value: material.lowStock, path: '/material', level: 'warning' })
  if (material.expired || material.expiring) items.push({ label: '物资效期', detail: `过期 ${material.expired || 0} · 临期 ${material.expiring || 0}`, value: (material.expired || 0) + (material.expiring || 0), path: '/material', level: material.expired ? 'danger' : 'warning' })
  if (qc.failed || qc.overdue) items.push({ label: '质控计划', detail: `未通过 ${qc.failed || 0} · 逾期 ${qc.overdue || 0}`, value: (qc.failed || 0) + (qc.overdue || 0), path: '/qc', level: 'danger' })
  if (qc.dueSoon) items.push({ label: '质控将到期', detail: '未来 7 天内到期', value: qc.dueSoon, path: '/qc', level: 'warning' })
  if (ledger.overdueAccess) items.push({ label: '人员未签退', detail: '进出站记录已超时', value: ledger.overdueAccess, path: '/ledger', level: 'danger' })
  if (ledger.pendingParameters || ledger.failedParameters) items.push({ label: '参数验证', detail: `待验证 ${ledger.pendingParameters || 0} · 未通过 ${ledger.failedParameters || 0}`, value: (ledger.pendingParameters || 0) + (ledger.failedParameters || 0), path: '/ledger', level: ledger.failedParameters ? 'danger' : 'warning' })
  if (ledger.nearCapacity) items.push({ label: '废液容量', detail: '暂存容量接近上限', value: ledger.nearCapacity, path: '/ledger', level: 'danger' })
  return items
})
const attentionCount = computed(() => attentionItems.value.reduce((sum, item) => sum + Number(item.value || 0), 0))

const loadDashboard = async () => {
  loading.value = true
  try {
    const res = await getDashboard()
    stats.value = res.data || {}
    loaded.value = true
  } catch (e) {
    console.error(e)
  } finally {
    loading.value = false
  }
}

onMounted(loadDashboard)
</script>

<style scoped>
.dashboard { max-width: 1600px; margin: 0 auto; }
.metrics-panel {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  min-height: 112px;
  background: #fff;
  border: 1px solid #dfe4e6;
  border-radius: 6px;
}
.metric {
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 20px 22px;
  border: 0;
  border-right: 1px solid #e7ebed;
  background: transparent;
  color: inherit;
  text-align: left;
  cursor: pointer;
}
.metric:last-child { border-right: 0; }
.metric:hover { background: #f8faf9; }
.metric-icon { width: 40px; height: 40px; display: grid; place-items: center; flex: 0 0 auto; border-radius: 5px; background: #e9eff2; color: #426778; font-size: 20px; }
.metric-icon-success { background: #e4f0e9; color: #2f7650; }
.metric-icon-danger { background: #f7e8e6; color: #b6413b; }
.metric-icon-warning { background: #f6eddc; color: #a7640a; }
.metric-content { min-width: 0; display: grid; grid-template-columns: auto 1fr; align-items: baseline; column-gap: 10px; }
.metric-label { grid-column: 1 / -1; color: #6e7b80; font-size: 12px; }
.metric strong { color: #233137; font-size: 28px; line-height: 1.3; font-weight: 650; }
.metric-note { color: #849096; font-size: 11px; white-space: nowrap; }
.danger-text { color: #b6413b !important; font-weight: 600; }
.dashboard-grid { display: grid; grid-template-columns: minmax(0, 2fr) minmax(290px, 1fr); gap: 16px; margin-top: 16px; }
.dashboard-primary { align-items: stretch; }
.work-panel { min-width: 0; background: #fff; border: 1px solid #dfe4e6; border-radius: 6px; overflow: hidden; }
.panel-header { min-height: 61px; display: flex; align-items: center; justify-content: space-between; gap: 16px; padding: 12px 18px; border-bottom: 1px solid #e7ebed; }
.panel-header h2 { color: #28363c; font-size: 14px; line-height: 1.45; font-weight: 650; }
.panel-header span { color: #839095; font-size: 11px; }
.dashboard-table { width: 100%; }
.dashboard-table :deep(th.el-table__cell) { height: 42px; background: #f7f9f9; color: #657278; font-weight: 600; }
.dashboard-table :deep(td.el-table__cell) { height: 43px; color: #37464c; }
.dashboard-table :deep(.el-table__inner-wrapper::before) { display: none; }
.status-text { display: inline-flex; align-items: center; gap: 6px; }
.status-text i { width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
.status-danger { color: #b6413b; }
.status-muted { color: #7a878c; }
.attention-list { max-height: 310px; overflow-y: auto; }
.attention-item { width: 100%; min-height: 58px; display: grid; grid-template-columns: 4px minmax(0, 1fr) auto 16px; align-items: center; gap: 12px; padding: 9px 16px; border: 0; border-bottom: 1px solid #edf0f1; background: #fff; text-align: left; cursor: pointer; }
.attention-item:last-child { border-bottom: 0; }
.attention-item:hover { background: #f7f9f9; }
.attention-marker { width: 3px; height: 24px; border-radius: 2px; background: #b5bfc3; }
.attention-marker.danger { background: #c3544e; }
.attention-marker.warning { background: #c58831; }
.attention-copy { min-width: 0; display: flex; flex-direction: column; gap: 2px; }
.attention-copy strong { color: #344249; font-size: 13px; font-weight: 600; }
.attention-copy small { color: #899499; font-size: 11px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.attention-value { color: #3e4c52; font-size: 15px; font-weight: 650; }
.attention-item > .el-icon { color: #9aa4a8; }
.all-clear { min-height: 220px; display: flex; flex-direction: column; align-items: center; justify-content: center; color: #718078; }
.all-clear .el-icon { margin-bottom: 10px; color: #3c835d; font-size: 30px; }
.all-clear strong { color: #344249; font-size: 14px; }
.all-clear span { margin-top: 4px; color: #8a969b; font-size: 11px; }
.availability-panel { padding-bottom: 16px; }
.availability-value { padding: 22px 20px 2px; color: #26353b; font-size: 40px; line-height: 1; font-weight: 650; }
.availability-value small { margin-left: 3px; color: #6d7a80; font-size: 16px; font-weight: 500; }
.availability-track { height: 8px; margin: 18px 20px 13px; overflow: hidden; border-radius: 4px; background: #e7ebed; }
.availability-track span { display: block; height: 100%; border-radius: inherit; background: #3a7b58; }
.availability-legend { display: flex; gap: 24px; padding: 0 20px; color: #657278; font-size: 12px; }
.availability-legend span { display: flex; align-items: center; gap: 6px; }
.availability-legend i { width: 7px; height: 7px; border-radius: 50%; }
.online-dot { background: #3a7b58; }
.offline-dot { background: #b8c0c3; }
.availability-legend strong { color: #344249; }
.availability-action { margin: 22px 20px 0; width: calc(100% - 40px); }
.stations-panel { margin-top: 16px; }
.skeleton-panel { padding: 24px; }

@media (max-width: 1100px) {
  .metric { padding-inline: 16px; }
  .metric-icon { display: none; }
}
@media (max-width: 800px) {
  .metrics-panel { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .metric:nth-child(2) { border-right: 0; }
  .metric:nth-child(-n + 2) { border-bottom: 1px solid #e7ebed; }
  .dashboard-grid { grid-template-columns: 1fr; }
  .metric-icon { display: grid; }
}
@media (max-width: 520px) {
  .metric { min-height: 94px; padding: 14px; gap: 10px; }
  .metric-icon { width: 34px; height: 34px; font-size: 17px; }
  .metric strong { font-size: 23px; }
  .metric-note { grid-column: 1 / -1; }
  .panel-header { padding-inline: 14px; }
}
</style>
