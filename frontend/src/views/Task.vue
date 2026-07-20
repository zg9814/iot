<template>
  <div class="task-page">
    <el-card>
      <div class="filter-bar">
        <el-input v-model="keyword" placeholder="搜索任务" clearable style="width: 200px" @clear="loadTasks" @keyup.enter="loadTasks" />
        <el-select v-model="filterType" placeholder="任务类型" clearable style="width: 140px; margin-left: 12px" @change="loadTasks">
          <el-option label="报修任务" value="repair" />
          <el-option label="维保任务" value="maintenance" />
          <el-option label="维保执行" value="maintenance_execution" />
        </el-select>
        <el-select v-model="filterStatus" placeholder="状态" clearable style="width: 140px; margin-left: 12px" @change="loadTasks">
          <el-option label="待执行" value="pending" />
          <el-option label="执行中" value="executing" />
          <el-option label="待审批" value="executed" />
          <el-option label="已通过" value="approved" />
          <el-option label="已驳回" value="rejected" />
          <el-option label="进行中" value="active" />
          <el-option label="已完成" value="completed" />
        </el-select>
        <el-select v-model="filterDue" placeholder="计划状态" clearable style="width: 130px; margin-left: 12px" @change="loadTasks">
          <el-option label="已逾期" value="overdue" />
          <el-option label="7天内到期" value="due_soon" />
        </el-select>
        <el-button v-if="canCreateTask" type="primary" style="margin-left: auto" @click="showCreateDialog">创建任务</el-button>
        <el-button type="success" style="margin-left: 8px" :disabled="selectedTasks.length === 0" @click="doBatchExport">批量导出 ({{ selectedTasks.length }})</el-button>
      </div>

      <div class="due-strip">
        <button type="button" class="due-stat due-overdue" @click="setDueFilter('overdue')">
          <span>已逾期</span><strong>{{ dueOverview.overdue || 0 }}</strong>
        </button>
        <button type="button" class="due-stat due-soon" @click="setDueFilter('due_soon')">
          <span>7天内到期</span><strong>{{ dueOverview.dueSoon || 0 }}</strong>
        </button>
      </div>

      <template v-if="loading && tasks.length === 0">
        <el-skeleton :rows="8" animated style="margin-top: 16px" />
      </template>
      <template v-else>
        <el-table :data="tasks" stripe style="margin-top: 16px" v-loading="loading" @selection-change="onSelectionChange">
          <el-table-column type="selection" width="50" :selectable="(row) => row.type === 'maintenance' || row.type === 'repair' || row.type === 'maintenance_execution'" />
          <el-table-column prop="title" label="任务标题" min-width="200" />
          <el-table-column prop="type" label="类型" width="100">
            <template #default="{ row }">
              <el-tag :type="typeTag(row.type)" size="small">{{ typeLabel(row.type) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="stationName" label="站点" width="140" />
          <el-table-column prop="deviceName" label="设备" width="140" />
          <el-table-column prop="operationType" label="作业类别" width="100">
            <template #default="{ row }">{{ operationTypeMap[row.operationType] || '-' }}</template>
          </el-table-column>
          <el-table-column prop="creatorName" label="创建人" width="100" />
          <el-table-column prop="assigneeName" label="执行人" width="100" />
          <el-table-column prop="status" label="状态" width="100">
            <template #default="{ row }">
              <el-tag :type="taskStatusType(row.status)" size="small">{{ taskStatusMap[row.status] }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="计划截止" width="170">
            <template #default="{ row }">
              <span v-if="row.dueAt" :class="{ 'due-text-overdue': row.dueStatus === 'overdue' }">{{ formatDateTime(row.dueAt) }}</span>
              <span v-else>-</span>
              <el-tag v-if="row.dueStatus === 'overdue'" type="danger" size="small" class="due-tag">逾期</el-tag>
              <el-tag v-else-if="row.dueStatus === 'due_soon'" type="warning" size="small" class="due-tag">临期</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="创建时间" width="170">
            <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="420" fixed="right">
            <template #default="{ row }">
              <div class="task-actions">
              <el-button type="primary" link size="small" @click="showDetail(row)">详情</el-button>
              <el-button v-if="userRole === 'admin'" type="danger" link size="small" @click="deleteTaskItem(row)">删除</el-button>

              <!-- Export buttons for maintenance tasks -->
              <el-button v-if="row.type === 'maintenance'" type="info" link size="small" @click="doExportTask(row)">导出报告</el-button>
              <el-button v-if="row.type === 'maintenance_execution'" type="info" link size="small" @click="doExportSubTask(row)">导出</el-button>
              <el-button v-if="row.type === 'repair'" type="info" link size="small" @click="doExportTask(row)">导出报告</el-button>

              <!-- Parent maintenance: active → admin can complete -->
              <el-button v-if="row.type === 'maintenance' && row.status === 'active' && userRole === 'admin'" type="success" link size="small" @click="completeParentTask(row)">完结</el-button>

              <!-- Subtask: pending or executed → engineer can execute multiple times -->
              <el-button v-if="canExecuteTask && row.type === 'maintenance_execution' && (row.status === 'pending' || row.status === 'executed')" type="warning" link size="small" @click="showExecuteDialog(row)">执行</el-button>

              <!-- Subtask: executed → admin approves/rejects -->
              <el-button v-if="row.type === 'maintenance_execution' && row.status === 'executed' && userRole === 'admin'" type="success" link size="small" @click="showApproveDialog(row, 'approved')">通过</el-button>
              <el-button v-if="row.type === 'maintenance_execution' && row.status === 'executed' && userRole === 'admin'" type="danger" link size="small" @click="showApproveDialog(row, 'rejected')">驳回</el-button>

              <!-- Subtask: rejected → engineer resubmits -->
              <el-button v-if="canExecuteTask && row.type === 'maintenance_execution' && row.status === 'rejected'" type="warning" link size="small" @click="showResubmitDialog(row)">重新提交</el-button>

              <!-- Legacy repair flow -->
              <el-button v-if="row.type === 'repair' && row.status === 'pending' && userRole === 'admin'" type="success" link size="small" @click="showApproveDialog(row, 'approved')">通过</el-button>
              <el-button v-if="row.type === 'repair' && row.status === 'pending' && userRole === 'admin'" type="danger" link size="small" @click="showApproveDialog(row, 'rejected')">驳回</el-button>
              <el-button v-if="canExecuteTask && row.type === 'repair' && (row.status === 'approved' || row.status === 'executing')" type="warning" link size="small" @click="showExecuteDialog(row)">{{ row.status === 'executing' ? '补充记录' : '执行' }}</el-button>
              <el-button v-if="row.type === 'repair' && row.status === 'executing' && userRole === 'admin'" type="success" link size="small" @click="completeTaskItem(row)">完成</el-button>
              <el-button v-if="canExecuteTask && row.type === 'repair' && row.status === 'rejected'" type="warning" link size="small" @click="showResubmitDialog(row)">重新提交</el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <el-pagination
          v-if="total > 0"
          style="margin-top: 16px; justify-content: flex-end"
          :current-page="page"
          :page-size="pageSize"
          :total="total"
          layout="total, prev, pager, next"
          @current-change="handlePageChange"
        />
      </template>
    </el-card>

    <!-- Create Task Dialog -->
    <el-dialog v-model="createDialogVisible" title="创建任务" width="600px">
      <el-form ref="createFormRef" :model="taskForm" :rules="taskRules" label-width="90px">
        <el-form-item label="任务类型">
          <el-radio-group v-model="taskForm.type" @change="onTaskTypeChange">
            <el-radio value="repair">报修任务</el-radio>
            <el-radio value="maintenance" :disabled="userRole === 'user'">维保任务</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="任务标题"><el-input v-model="taskForm.title" /></el-form-item>
        <el-form-item label="作业类别">
          <el-select v-model="taskForm.operationType" placeholder="选择作业类别">
            <el-option v-for="(label, value) in operationTypeMap" :key="value" :label="label" :value="value" />
          </el-select>
        </el-form-item>
        <el-form-item label="关联站点">
          <el-select v-model="taskForm.stationId" clearable filterable>
            <el-option v-for="s in stationStore.list" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="关联设备">
          <el-select v-model="taskForm.deviceId" clearable filterable @change="onTaskDeviceChange">
            <el-option v-for="d in availableTaskDevices" :key="d.id" :label="d.name" :value="d.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="taskForm.type === 'maintenance'" label="执行频次">
          <el-select v-model="taskForm.frequency" placeholder="选择频次">
            <el-option label="每日" value="每日" />
            <el-option label="每周" value="每周" />
            <el-option label="每月" value="每月" />
            <el-option label="每季度" value="每季度" />
            <el-option label="每年" value="每年" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="taskForm.type === 'maintenance'" label="首次执行">
          <el-date-picker v-model="taskForm.nextExecuteAt" type="datetime" placeholder="留空则立即生成" value-format="YYYY-MM-DDTHH:mm:ss" />
        </el-form-item>
        <el-form-item v-if="taskForm.type === 'repair'" label="要求完成">
          <el-date-picker v-model="taskForm.dueAt" type="datetime" clearable placeholder="可选截止时间" value-format="YYYY-MM-DDTHH:mm:ss" />
        </el-form-item>
        <el-form-item v-if="taskForm.type === 'repair'" label="预估价格(元)">
          <el-input-number v-model="taskForm.price" :precision="2" :min="0" placeholder="预估维修费用" style="width: 200px" />
        </el-form-item>
        <el-form-item label="设备信息"><el-input v-model="taskForm.equipment" /></el-form-item>
        <el-form-item label="任务内容"><el-input v-model="taskForm.content" type="textarea" :rows="3" /></el-form-item>
        <el-form-item label="执行人">
          <el-select v-model="taskForm.assigneeId" :clearable="userRole !== 'user'" filterable :disabled="userRole === 'user'">
            <el-option v-for="m in executionMembers" :key="m.id" :label="m.name" :value="m.userId" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="userRole !== 'analyst'" label="附件">
          <el-upload ref="createUploadRef" :auto-upload="false" :file-list="createFiles" :limit="10" multiple @change="(file, fileList) => createFiles = fileList">
            <el-button type="primary" size="small">选择文件</el-button>
          </el-upload>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="createTaskItem">创建</el-button>
      </template>
    </el-dialog>

    <!-- Approve Dialog -->
    <el-dialog v-model="approveDialogVisible" :title="approveAction === 'approved' ? '审批通过' : '驳回'" width="400px">
      <el-form :model="approveForm" label-width="80px">
        <el-form-item label="备注">
          <el-input v-model="approveForm.reason" type="textarea" :rows="3" placeholder="请输入审批备注" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="approveDialogVisible = false">取消</el-button>
        <el-button :type="approveAction === 'approved' ? 'success' : 'danger'" @click="approveTaskItem">确认</el-button>
      </template>
    </el-dialog>

    <!-- Execute Dialog -->
    <el-dialog v-model="executeDialogVisible" title="执行记录" width="1040px">
      <el-form :model="executeForm" label-width="100px">
        <div v-if="checklistTemplate" class="inspection-checklist" v-loading="checklistLoading">
          <div class="checklist-head">
            <div>
              <strong>{{ checklistTemplate.name }}</strong>
              <span>{{ checklistTemplate.standardCode }} · {{ checklistTemplate.frequency }}</span>
            </div>
            <el-tag type="info" size="small">{{ executeChecklistItems.length }} 项</el-tag>
          </div>
          <el-table :data="executeChecklistItems" size="small" border max-height="390">
            <el-table-column prop="category" label="类别" width="100" />
            <el-table-column label="检查要求" min-width="260">
              <template #default="{ row }">
                <div>{{ row.requirement }}</div>
                <div class="checklist-expected">要求：{{ row.expected }}</div>
              </template>
            </el-table-column>
            <el-table-column label="实测/记录" width="140">
              <template #default="{ row }">
                <el-input v-model="row.value" :placeholder="row.responseType === 'number' ? `填写数值 ${row.unit || ''}` : '选填'" />
              </template>
            </el-table-column>
            <el-table-column label="状态" width="135">
              <template #default="{ row }">
                <el-select v-model="row.status" placeholder="请选择" style="width:100%">
                  <el-option v-for="option in checklistStatusOptions" :key="option.value" :label="option.label" :value="option.value" />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column label="说明" min-width="190">
              <template #default="{ row }">
                <el-input v-model="row.remark" :placeholder="row.status === 'normal' ? '选填' : '异常/不适用原因'" />
              </template>
            </el-table-column>
            <el-table-column label="现场处理" width="90" align="center">
              <template #default="{ row }">
                <el-checkbox v-if="row.status === 'abnormal'" v-model="row.handled" />
                <span v-else>-</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
        <el-form-item label="问题与检查">
          <el-input v-model="executeForm.content" type="textarea" :rows="3" placeholder="记录故障现象、检查项目或质控发现" />
        </el-form-item>
        <el-form-item label="采取措施">
          <el-input v-model="executeForm.actionTaken" type="textarea" :rows="3" placeholder="记录校准、维护、更换、清洗或调整过程" />
        </el-form-item>
        <el-form-item label="处理结果">
          <el-input v-model="executeForm.result" placeholder="处理结果或校准结论" />
        </el-form-item>
        <el-form-item label="量值记录">
          <div class="value-records">
            <el-input-number v-model="executeForm.beforeValue" :precision="4" placeholder="处理前" />
            <el-input-number v-model="executeForm.referenceValue" :precision="4" placeholder="参考值" />
            <el-input-number v-model="executeForm.afterValue" :precision="4" placeholder="处理后" />
          </div>
        </el-form-item>
        <el-form-item label="设备恢复">
          <el-switch v-model="executeForm.restored" :active-value="1" :inactive-value="0" active-text="已恢复" inactive-text="未恢复" />
        </el-form-item>
        <el-form-item label="后续建议">
          <el-input v-model="executeForm.nextAction" placeholder="复查、备件更换或持续观察要求" />
        </el-form-item>
        <el-form-item label="现场照片">
          <el-upload ref="executeUploadRef" :auto-upload="false" :file-list="executeFiles" :limit="10" multiple list-type="picture-card" accept="image/*" @change="(file, fileList) => executeFiles = fileList">
            <el-icon><Plus /></el-icon>
          </el-upload>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="executeDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="executeTaskItem">提交</el-button>
      </template>
    </el-dialog>

    <!-- Resubmit Dialog -->
    <el-dialog v-model="resubmitDialogVisible" title="重新提交（整改后）" width="600px">
      <el-alert v-if="resubmitRejectReason" :title="'驳回原因：' + resubmitRejectReason" type="warning" show-icon :closable="false" style="margin-bottom: 16px" />
      <el-form :model="resubmitForm" label-width="80px">
        <el-form-item label="整改内容">
          <el-input v-model="resubmitForm.content" type="textarea" :rows="4" placeholder="请输入整改后的执行内容" />
        </el-form-item>
        <el-form-item label="附件">
          <el-upload ref="resubmitUploadRef" :auto-upload="false" :file-list="resubmitFiles" :limit="10" multiple list-type="picture-card" accept="image/*" @change="(file, fileList) => resubmitFiles = fileList">
            <el-icon><Plus /></el-icon>
          </el-upload>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="resubmitDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="resubmitTaskItem">提交</el-button>
      </template>
    </el-dialog>

    <!-- Complete Repair Dialog -->
    <el-dialog v-model="completeDialogVisible" title="完成报修任务" width="500px">
      <el-form :model="completeForm" label-width="100px">
        <el-form-item label="预估价格(元)">
          <span>{{ completeForm.price != null ? completeForm.price : '-' }}</span>
        </el-form-item>
        <el-form-item label="实际价格(元)">
          <el-input-number v-model="completeForm.actualPrice" :precision="2" :min="0" placeholder="实际维修费用" style="width: 200px" />
        </el-form-item>
        <el-form-item label="完工附件">
          <el-upload ref="completeUploadRef" :auto-upload="false" :file-list="completeFiles" :limit="10" multiple @change="(file, fileList) => completeFiles = fileList">
            <el-button type="primary" size="small">选择文件</el-button>
          </el-upload>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="completeDialogVisible = false">取消</el-button>
        <el-button type="success" @click="confirmCompleteRepair">确认完成</el-button>
      </template>
    </el-dialog>

    <!-- Detail Drawer -->
    <el-drawer v-model="detailVisible" title="任务详情" size="650px">
      <template v-if="currentTask">
        <div style="margin-bottom: 16px; display: flex; gap: 8px">
          <el-button v-if="parentTask" @click="goBackToParent">← 返回父任务</el-button>
          <template v-if="currentTask.type === 'maintenance' || currentTask.type === 'maintenance_execution' || currentTask.type === 'repair'">
            <el-button type="primary" size="small" @click="doExportTask(currentTask)" v-if="currentTask.type === 'maintenance'">导出报告</el-button>
            <el-button type="primary" size="small" @click="doExportSubTask(currentTask)" v-else-if="currentTask.type === 'maintenance_execution'">导出报告</el-button>
            <el-button type="primary" size="small" @click="doExportTask(currentTask)" v-else>导出报告</el-button>
          </template>
        </div>
        <el-descriptions :column="2" border>
          <el-descriptions-item label="任务标题" :span="2">{{ currentTask.title }}</el-descriptions-item>
          <el-descriptions-item label="类型">{{ typeLabel(currentTask.type) }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="taskStatusType(currentTask.status)">{{ taskStatusMap[currentTask.status] }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="站点">{{ currentTask.stationName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="设备">{{ currentTask.deviceName || currentTask.equipment || '-' }}</el-descriptions-item>
          <el-descriptions-item label="作业类别">{{ operationTypeMap[currentTask.operationType] || '-' }}</el-descriptions-item>
          <el-descriptions-item label="任务来源">{{ sourceTypeMap[currentTask.sourceType] || '人工创建' }}</el-descriptions-item>
          <el-descriptions-item label="创建人">{{ currentTask.creatorName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="执行人">{{ currentTask.assigneeName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="创建时间" :span="2">{{ formatDateTime(currentTask.createdAt) }}</el-descriptions-item>
          <el-descriptions-item v-if="currentTask.frequency" label="频次">{{ currentTask.frequency }}</el-descriptions-item>
          <el-descriptions-item v-if="currentTask.nextExecuteAt" label="下次执行">{{ currentTask.nextExecuteAt }}</el-descriptions-item>
          <el-descriptions-item v-if="currentTask.dueAt" label="计划截止">{{ formatDateTime(currentTask.dueAt) }}</el-descriptions-item>
          <el-descriptions-item v-if="currentTask.completedAt" label="完成时间">{{ formatDateTime(currentTask.completedAt) }}</el-descriptions-item>
          <el-descriptions-item label="任务内容" :span="2">{{ currentTask.content || '-' }}</el-descriptions-item>
          <el-descriptions-item v-if="currentTask.rejectReason" label="驳回原因" :span="2">
            <span style="color: #f56c6c">{{ currentTask.rejectReason }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <!-- Subtask Summary (for parent maintenance tasks) -->
        <template v-if="currentTask.type === 'maintenance'">
          <el-divider>子任务概况</el-divider>
          <div class="subtask-summary">
            <el-progress :percentage="subtaskProgress" :color="subtaskProgress === 100 ? '#67c23a' : '#409eff'" :stroke-width="16" style="margin-bottom: 12px" />
            <div class="subtask-counts">
              <el-tag type="warning" size="small">待执行: {{ subtaskCounts.pending || 0 }}</el-tag>
              <el-tag size="small">待审批: {{ subtaskCounts.executed || 0 }}</el-tag>
              <el-tag type="success" size="small">已通过: {{ subtaskCounts.approved || 0 }}</el-tag>
              <el-tag type="danger" size="small">已驳回: {{ subtaskCounts.rejected || 0 }}</el-tag>
            </div>
            <el-table v-if="subtaskList.length" :data="subtaskList" size="small" style="margin-top: 12px">
              <el-table-column prop="title" label="子任务" min-width="180" />
              <el-table-column prop="status" label="状态" width="90">
                <template #default="{ row: s }">
                  <el-tag :type="taskStatusType(s.status)" size="small">{{ taskStatusMap[s.status] }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="assigneeName" label="执行人" width="100" />
              <el-table-column label="创建时间" width="150">
                <template #default="{ row: s }">{{ formatDateTime(s.createdAt) }}</template>
              </el-table-column>
              <el-table-column label="操作" width="80">
                <template #default="{ row: s }">
                  <el-button type="primary" link size="small" @click="parentTask = currentTask; showDetail(s)">详情</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
        </template>

        <template v-if="currentTask.type !== 'maintenance'">
          <el-divider>审批记录</el-divider>
          <el-timeline>
            <el-timeline-item v-for="a in approvals" :key="a.id" :timestamp="formatDateTime(a.createdAt)" :type="a.action === 'approved' ? 'success' : 'danger'">
              <p>{{ a.approverName }} {{ a.action === 'approved' ? '通过' : '驳回' }}</p>
              <p v-if="a.reason" style="color: #909399; font-size: 13px">{{ a.reason }}</p>
            </el-timeline-item>
            <el-empty v-if="approvals.length === 0" description="暂无审批记录" :image-size="40" />
          </el-timeline>

          <el-divider>执行记录</el-divider>
          <el-timeline>
            <el-timeline-item v-for="e in executions" :key="e.id" :timestamp="formatDateTime(e.createdAt)">
              <p>{{ e.executorName }} 执行了任务</p>
              <p style="color: #606266; font-size: 13px">{{ e.content }}</p>
              <p v-if="e.actionTaken" class="execution-detail"><b>采取措施：</b>{{ e.actionTaken }}</p>
              <p v-if="e.result" class="execution-detail"><b>处理结果：</b>{{ e.result }}</p>
              <p v-if="e.beforeValue != null || e.referenceValue != null || e.afterValue != null" class="execution-detail">
                <b>量值：</b>处理前 {{ e.beforeValue ?? '-' }}，参考值 {{ e.referenceValue ?? '-' }}，处理后 {{ e.afterValue ?? '-' }}
              </p>
              <p v-if="e.restored != null" class="execution-detail"><b>恢复状态：</b>{{ e.restored ? '已恢复' : '未恢复' }}</p>
              <p v-if="e.nextAction" class="execution-detail"><b>后续建议：</b>{{ e.nextAction }}</p>
              <div v-if="e.checklistItems?.length" class="execution-checklist-result">
                <div class="execution-checklist-head">
                  <strong>{{ e.checklistName }}</strong>
                  <span>{{ e.checklistTotalCount }} 项，异常 {{ e.checklistAbnormalCount || 0 }} 项，未闭环 {{ e.checklistUnresolvedCount || 0 }} 项</span>
                </div>
                <el-table :data="e.checklistItems" size="small" border max-height="320">
                  <el-table-column prop="category" label="类别" width="90" />
                  <el-table-column prop="requirement" label="检查要求" min-width="220" />
                  <el-table-column label="记录值" width="105">
                    <template #default="{ row }">{{ row.value == null || row.value === '' ? '-' : `${row.value}${row.unit ? ' ' + row.unit : ''}` }}</template>
                  </el-table-column>
                  <el-table-column label="状态" width="90">
                    <template #default="{ row }"><el-tag :type="checklistStatusType(row.status)" size="small">{{ checklistStatusName(row.status) }}</el-tag></template>
                  </el-table-column>
                  <el-table-column prop="remark" label="说明" min-width="150" />
                  <el-table-column label="现场处理" width="90">
                    <template #default="{ row }">{{ row.status === 'abnormal' ? (row.handled ? '已处理' : '未处理') : '-' }}</template>
                  </el-table-column>
                </el-table>
              </div>
            </el-timeline-item>
            <el-empty v-if="executions.length === 0" description="暂无执行记录" :image-size="40" />
          </el-timeline>

          <el-divider>附件</el-divider>
          <div v-if="attachments.length" class="attachment-list">
            <div v-for="att in attachments" :key="att.id" class="attachment-item">
              <template v-if="isImage(att.fileName)">
                <el-image
                  :src="`/api/file/download/${att.filePath}`"
                  :preview-src-list="[`/api/file/download/${att.filePath}`]"
                  fit="cover"
                  style="width: 80px; height: 80px; border-radius: 6px; cursor: pointer"
                />
                <span style="margin-left: 10px; font-size: 13px; color: #606266">{{ att.fileName }}</span>
              </template>
              <template v-else>
                <el-link :href="`/api/file/download/${att.filePath}`" type="primary" target="_blank">{{ att.fileName }}</el-link>
              </template>
              <span style="color: #909399; margin-left: 12px; font-size: 12px">{{ formatSize(att.fileSize) }}</span>
            </div>
          </div>
          <el-empty v-else description="暂无附件" />
        </template>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus/es/components/message/index.mjs'
import { ElMessageBox } from 'element-plus/es/components/message-box/index.mjs'
import { Plus } from '@element-plus/icons-vue'
import { getTaskList, getTaskDue, getTaskById, getTaskInspectionTemplate, createTask, approveTask, executeTask, resubmitTask, completeTask, getTaskApprovals, getTaskExecutions, getTaskAttachments, getTaskSummary, uploadTaskFile, exportTask, exportSubTask, exportBatch, deleteTask } from '../api'
import request from '../utils/request'
import { useStationStore } from '../stores/station'
import { useMemberStore } from '../stores/member'
import { useDeviceStore } from '../stores/device'
import { formatDateTime } from '../utils/format'
import { useAuth } from '../utils/auth'

const stationStore = useStationStore()
const memberStore = useMemberStore()
const deviceStore = useDeviceStore()
const { state: authState, userRole, canCreateTask, canExecuteTask } = useAuth()

const taskStatusMap = { active: '进行中', completed: '已完成', pending: '待执行', executed: '待审批', approved: '已通过', rejected: '已驳回', executing: '执行中' }
const taskStatusType = (s) => ({ active: 'primary', completed: 'success', pending: 'warning', executed: '', approved: 'success', rejected: 'danger', executing: 'primary' }[s] || 'info')

const typeLabel = (t) => ({ repair: '报修', maintenance: '维保', maintenance_execution: '维保执行' }[t] || t)
const typeTag = (t) => ({ repair: 'danger', maintenance: '', maintenance_execution: 'primary' }[t] || 'info')
const operationTypeMap = { repair: '故障维修', maintenance: '例行维护', calibration: '校准质控', inspection: '巡检核查', data_quality: '数据异常' }
const sourceTypeMap = { manual: '人工创建', data_quality: '数据质量诊断', quality_control: '质控异常', alarm: '报警转任务' }

const tasks = ref([])
const loading = ref(false)
const keyword = ref('')
const filterType = ref('')
const filterStatus = ref('')
const filterDue = ref('')
const dueOverview = reactive({ overdue: 0, dueSoon: 0 })
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const selectedTasks = ref([])

const onSelectionChange = (selection) => { selectedTasks.value = selection }

const loadTasks = async () => {
  loading.value = true
  try {
    const [listRes, dueRes] = await Promise.all([
      getTaskList({ keyword: keyword.value, type: filterType.value, status: filterStatus.value, dueStatus: filterDue.value, page: page.value, size: pageSize.value }),
      getTaskDue({ days: 7 })
    ])
    tasks.value = listRes.data?.records || []
    total.value = listRes.data?.total || 0
    dueOverview.overdue = dueRes.data?.overdue || 0
    dueOverview.dueSoon = dueRes.data?.dueSoon || 0
  } catch (e) { console.error(e) } finally { loading.value = false }
}

const handlePageChange = (p) => { page.value = p; loadTasks() }
const setDueFilter = (value) => { filterDue.value = filterDue.value === value ? '' : value; page.value = 1; loadTasks() }

// Create
const createDialogVisible = ref(false)
const createFormRef = ref()
const createUploadRef = ref()
const createFiles = ref([])
const taskForm = reactive({ type: 'repair', title: '', stationId: null, deviceId: null, equipment: '', operationType: 'repair', sourceType: 'manual', content: '', assigneeId: null, frequency: '', price: null, nextExecuteAt: null, dueAt: null })
const availableTaskDevices = computed(() => taskForm.stationId
  ? deviceStore.list.filter(d => d.stationId === taskForm.stationId)
  : deviceStore.list)
const executionMembers = computed(() => memberStore.list.filter(m => m.position === '运维工程师' && m.userId))
const currentMember = computed(() => executionMembers.value.find(
  m => Number(m.userId) === Number(authState.user?.userId)))
const taskRules = {
  title: [{ required: true, message: '请输入任务标题', trigger: 'blur' }],
  content: [{ required: true, message: '请输入任务内容', trigger: 'blur' }],
  stationId: [{ required: true, message: '请选择关联站点', trigger: 'change' }]
}

const showCreateDialog = () => {
  Object.assign(taskForm, { type: 'repair', title: '', stationId: null, deviceId: null, equipment: '', operationType: 'repair', sourceType: 'manual', content: '', assigneeId: null, frequency: '', price: null, nextExecuteAt: null, dueAt: null })
  createFiles.value = []
  createUploadRef.value?.clearFiles()
  if (userRole.value === 'user') taskForm.assigneeId = authState.user?.userId || currentMember.value?.userId || null
  createDialogVisible.value = true
}

const onTaskDeviceChange = (deviceId) => {
  const device = deviceStore.findById(deviceId)
  if (!device) return
  taskForm.stationId = device.stationId || taskForm.stationId
  taskForm.equipment = device.name
  if (userRole.value !== 'user') {
    const primaryMemberId = device.primaryEngineerId
      || stationStore.list.find(s => s.id === device.stationId)?.primaryEngineerId
    const owner = executionMembers.value.find(m => m.id === primaryMemberId)
    if (owner?.userId) taskForm.assigneeId = owner.userId
  }
}

const onTaskTypeChange = (type) => {
  if (type === 'maintenance' && taskForm.operationType === 'repair') taskForm.operationType = 'maintenance'
  if (type === 'repair' && taskForm.operationType === 'maintenance') taskForm.operationType = 'repair'
}

const createTaskItem = async () => {
  if (createFormRef.value) {
    try { await createFormRef.value.validate() } catch { return }
  }
  if (taskForm.type === 'maintenance' && !taskForm.frequency) {
    ElMessage.warning('请选择执行频次')
    return
  }
  if (!taskForm.assigneeId) {
    ElMessage.warning('请选择具体执行人')
    return
  }
  try {
    const res = await createTask({ ...taskForm })
    const taskId = res.data?.id
    if (taskId && createFiles.value.length) {
      for (const f of createFiles.value) {
        await uploadTaskFile(taskId, f.raw)
      }
    }
    ElMessage.success('创建成功')
    createDialogVisible.value = false
    loadTasks()
  } catch (e) { console.error(e) }
}

// Approve
const approveDialogVisible = ref(false)
const approveAction = ref('approved')
const approveForm = reactive({ taskId: null, reason: '' })

const showApproveDialog = (row, action) => {
  approveForm.taskId = row.id
  approveForm.reason = ''
  approveAction.value = action
  approveDialogVisible.value = true
}

const approveTaskItem = async () => {
  try {
    await approveTask(approveForm.taskId, { action: approveAction.value, reason: approveForm.reason })
    ElMessage.success(approveAction.value === 'approved' ? '已通过' : '已驳回')
    approveDialogVisible.value = false
    loadTasks()
  } catch (e) { console.error(e) }
}

// Execute
const executeDialogVisible = ref(false)
const executeForm = reactive({ taskId: null, content: '', actionTaken: '', result: '', beforeValue: null, afterValue: null, referenceValue: null, restored: 0, nextAction: '' })
const executeUploadRef = ref()
const executeFiles = ref([])
const checklistTemplate = ref(null)
const checklistLoading = ref(false)
const executeChecklistItems = ref([])
const checklistStatusOptions = [
  { label: '正常', value: 'normal' },
  { label: '异常', value: 'abnormal' },
  { label: '不适用', value: 'not_applicable' }
]
const checklistStatusName = value => ({ normal: '正常', abnormal: '异常', not_applicable: '不适用' }[value] || value || '-')
const checklistStatusType = value => value === 'normal' ? 'success' : value === 'abnormal' ? 'danger' : 'info'

const showExecuteDialog = async (row) => {
  Object.assign(executeForm, { taskId: row.id, content: '', actionTaken: '', result: '', beforeValue: null, afterValue: null, referenceValue: null, restored: 0, nextAction: '' })
  executeFiles.value = []
  checklistTemplate.value = null
  executeChecklistItems.value = []
  executeUploadRef.value?.clearFiles()
  executeDialogVisible.value = true
  checklistLoading.value = true
  try {
    const res = await getTaskInspectionTemplate(row.id)
    checklistTemplate.value = res.data || null
    executeChecklistItems.value = (checklistTemplate.value?.items || []).map(item => ({
      ...item,
      itemId: item.id,
      status: '',
      value: '',
      remark: '',
      handled: false
    }))
  } catch (e) {
    console.error(e)
  } finally {
    checklistLoading.value = false
  }
}

const executeTaskItem = async () => {
  if (!executeForm.content) { ElMessage.warning('请输入执行内容'); return }
  if (!executeForm.actionTaken) { ElMessage.warning('请输入采取措施'); return }
  if (!executeForm.result) { ElMessage.warning('请输入处理结果'); return }
  if (checklistTemplate.value) {
    if (executeChecklistItems.value.some(item => !item.status)) {
      ElMessage.warning('请完成全部标准巡检项目')
      return
    }
    if (executeChecklistItems.value.some(item => ['abnormal', 'not_applicable'].includes(item.status) && !item.remark?.trim())) {
      ElMessage.warning('异常或不适用项目必须填写说明')
      return
    }
    if (executeChecklistItems.value.some(item => item.status === 'abnormal' && !item.handled) && !executeForm.nextAction?.trim()) {
      ElMessage.warning('存在未现场处理的异常，请填写后续建议')
      return
    }
  }
  try {
    const checklistData = checklistTemplate.value ? JSON.stringify({
      templateCode: checklistTemplate.value.code,
      items: executeChecklistItems.value.map(item => ({
        itemId: item.itemId,
        status: item.status,
        value: item.value,
        remark: item.remark,
        handled: item.handled
      }))
    }) : undefined
    await executeTask(executeForm.taskId, {
      ...executeForm,
      taskId: undefined,
      checklistCode: checklistTemplate.value?.code,
      checklistData
    }, executeFiles.value.map(f => f.raw))
    ElMessage.success('执行记录已提交，等待审批')
    executeDialogVisible.value = false
    loadTasks()
  } catch (e) { console.error(e) }
}

// Resubmit
const resubmitDialogVisible = ref(false)
const resubmitRejectReason = ref('')
const resubmitForm = reactive({ taskId: null, content: '' })
const resubmitUploadRef = ref()
const resubmitFiles = ref([])

const showResubmitDialog = (row) => {
  resubmitForm.taskId = row.id
  resubmitForm.content = ''
  resubmitRejectReason.value = row.rejectReason || ''
  resubmitFiles.value = []
  resubmitUploadRef.value?.clearFiles()
  resubmitDialogVisible.value = true
}

const resubmitTaskItem = async () => {
  if (!resubmitForm.content) { ElMessage.warning('请输入整改内容'); return }
  try {
    await resubmitTask(resubmitForm.taskId, resubmitForm.content, resubmitFiles.value.map(f => f.raw))
    ElMessage.success('已重新提交，等待审批')
    resubmitDialogVisible.value = false
    loadTasks()
  } catch (e) { console.error(e) }
}

// Export
const downloadBlob = (res, fileName) => {
  const blob = new Blob([res.data], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = fileName
  a.click()
  URL.revokeObjectURL(url)
}

const doExportTask = async (row) => {
  try {
    const res = await exportTask(row.id)
    downloadBlob(res, row.title + '_执行报告.xlsx')
    ElMessage.success('导出成功')
  } catch { ElMessage.error('导出失败') }
}

const doExportSubTask = async (row) => {
  try {
    const res = await exportSubTask(row.id)
    downloadBlob(res, row.title + '_执行报告.xlsx')
    ElMessage.success('导出成功')
  } catch { ElMessage.error('导出失败') }
}

const doBatchExport = async () => {
  if (selectedTasks.value.length === 0) return
  try {
    const ids = selectedTasks.value.map(t => t.id)
    const res = await exportBatch(ids)
    downloadBlob(res, '批量导出_执行报告.xlsx')
    ElMessage.success('导出成功')
  } catch { ElMessage.error('导出失败') }
}

// Complete
const completeDialogVisible = ref(false)
const completeUploadRef = ref()
const completeFiles = ref([])
const completeForm = reactive({ taskId: null, price: null, actualPrice: null })

const completeTaskItem = (row) => {
  if (row.type === 'repair') {
    completeForm.taskId = row.id
    completeForm.price = row.price
    completeForm.actualPrice = row.price || null
    completeFiles.value = []
    completeUploadRef.value?.clearFiles()
    completeDialogVisible.value = true
  } else {
    ElMessageBox.confirm('确定标记该任务为已完成？', '提示', { type: 'warning' }).then(async () => {
      await completeTask(row.id)
      ElMessage.success('任务已完成')
      loadTasks()
    }).catch(() => {})
  }
}

const deleteTaskItem = (row) => {
  ElMessageBox.confirm('确定删除该任务？此操作不可恢复', '警告', { type: 'danger' }).then(async () => {
    await deleteTask(row.id)
    ElMessage.success('删除成功')
    loadTasks()
  }).catch(() => {})
}

const confirmCompleteRepair = async () => {
  try {
    const uploadFiles = completeUploadRef.value?.uploadFiles || []
    const fd = new FormData()
    fd.append('actualPrice', completeForm.actualPrice || '')
    uploadFiles.forEach(f => fd.append('files', f.raw))
    await request.post(`/task/${completeForm.taskId}/complete-repair`, fd)
    ElMessage.success('报修任务已完成')
    completeDialogVisible.value = false
    loadTasks()
  } catch (e) { console.error(e) }
}

const completeParentTask = (row) => {
  ElMessageBox.confirm(
    '确定关闭该维保父任务？关闭后不再自动生成新的子任务。请确保所有子任务都已审批通过。',
    '关闭维保任务',
    { type: 'warning', confirmButtonText: '确认关闭' }
  ).then(async () => {
    await completeTask(row.id)
    ElMessage.success('维保任务已关闭')
    loadTasks()
  }).catch(() => {})
}

// Detail
const detailVisible = ref(false)
const currentTask = ref(null)
const approvals = ref([])
const executions = ref([])
const attachments = ref([])
const subtaskList = ref([])
const subtaskCounts = ref({})
const subtaskProgress = ref(0)
const parentTask = ref(null)

const showDetail = async (row) => {
  // 如果从主列表打开（非子任务），清空 parentTask
  if (!row.parentId) parentTask.value = null

  try {
    if (row.type === 'maintenance') {
      const res = await getTaskSummary(row.id)
      currentTask.value = res.data.task
      subtaskList.value = res.data.subtasks || []
      subtaskCounts.value = res.data.statusCounts || {}
      const total = res.data.totalSubtaskCount || 0
      const approved = subtaskCounts.value.approved || 0
      subtaskProgress.value = total > 0 ? Math.round((approved / total) * 100) : 0
    } else {
      const res = await getTaskById(row.id)
      currentTask.value = res.data
      subtaskList.value = []
      subtaskCounts.value = {}
      subtaskProgress.value = 0
    }
    const [aRes, eRes, attRes] = await Promise.all([
      getTaskApprovals(row.id),
      getTaskExecutions(row.id),
      getTaskAttachments(row.id)
    ])
    approvals.value = aRes.data || []
    executions.value = eRes.data || []
    attachments.value = attRes.data || []
    detailVisible.value = true
  } catch (e) { console.error(e) }
}

const goBackToParent = () => {
  const p = parentTask.value
  parentTask.value = null
  showDetail(p)
}

const formatSize = (bytes) => {
  if (!bytes) return ''
  if (bytes < 1024) return bytes + ' B'
  if (bytes < 1048576) return (bytes / 1024).toFixed(1) + ' KB'
  return (bytes / 1048576).toFixed(1) + ' MB'
}

const isImage = (name) => /\.(png|jpe?g|gif|bmp|webp|svg)$/i.test(name || '')

onMounted(() => {
  loadTasks()
  stationStore.fetchAll()
  memberStore.fetchAll()
  deviceStore.fetchAll()
})
</script>

<style scoped>
.task-page { background: #fff; border-radius: 8px; padding: 20px; }
.filter-bar { display: flex; align-items: center; flex-wrap: wrap; }
.attachment-list { display: flex; flex-direction: column; gap: 8px; }
.attachment-item { display: flex; align-items: center; }
.subtask-summary { padding: 0; }
.subtask-counts { display: flex; gap: 8px; flex-wrap: wrap; }
.task-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
}
.task-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}
.value-records { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; width: 100%; }
.value-records :deep(.el-input-number) { width: 100%; }
.execution-detail { margin-top: 4px; color: #606266; font-size: 13px; line-height: 1.5; }
.inspection-checklist { margin-bottom: 18px; }
.checklist-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 10px; }
.checklist-head > div { display: flex; flex-direction: column; gap: 3px; }
.checklist-head span, .checklist-expected { color: #909399; font-size: 12px; }
.execution-checklist-result { margin-top: 10px; }
.execution-checklist-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; color: #606266; font-size: 13px; }
.execution-checklist-head span { color: #909399; }
.due-strip { display: flex; gap: 20px; min-height: 54px; margin-top: 14px; padding: 10px 0; border-top: 1px solid #ebeef5; border-bottom: 1px solid #ebeef5; }
.due-stat { display: flex; align-items: baseline; gap: 10px; border: 0; background: transparent; cursor: pointer; color: #606266; padding: 4px 0; }
.due-stat strong { font-size: 22px; }
.due-overdue strong, .due-text-overdue { color: #f56c6c; }
.due-soon strong { color: #e6a23c; }
.due-tag { margin-left: 6px; }
</style>
