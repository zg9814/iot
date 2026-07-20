package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.dto.DataQualitySummary;
import com.zhongli.yunwei.dto.TaskCreateRequest;
import com.zhongli.yunwei.common.ForbiddenException;
import com.zhongli.yunwei.entity.*;
import com.zhongli.yunwei.mapper.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class TaskService {

    @Autowired
    private TaskMapper taskMapper;
    @Autowired
    private TaskApprovalMapper approvalMapper;
    @Autowired
    private TaskExecutionMapper executionMapper;
    @Autowired
    private TaskAttachmentMapper attachmentMapper;
    @Autowired
    private SysUserMapper userMapper;
    @Autowired
    private StationMapper stationMapper;
    @Autowired
    private DeviceMapper deviceMapper;
    @Autowired
    private QcRecordMapper qcRecordMapper;
    @Autowired
    private AlarmRecordMapper alarmRecordMapper;
    @Autowired
    private InspectionChecklistService inspectionChecklistService;
    @Autowired
    private ResponsibilityService responsibilityService;
    @Autowired
    private AccessScopeService accessScopeService;

    public PageResult<Task> list(String keyword, String type, String status, String dueStatus,
                                 Long userId, String role, int page, int size) {
        LambdaQueryWrapper<Task> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isEmpty()) {
            wrapper.like(Task::getTitle, keyword);
        }
        if (type != null && !type.isEmpty()) {
            wrapper.eq(Task::getType, type);
        }
        if (status != null && !status.isEmpty()) {
            wrapper.eq(Task::getStatus, status);
        }
        if ("user".equals(role) && userId != null) {
            wrapper.eq(Task::getAssigneeId, userId);
        }
        LocalDateTime now = LocalDateTime.now();
        if ("overdue".equals(dueStatus)) {
            wrapper.isNotNull(Task::getDueAt).lt(Task::getDueAt, now)
                    .notIn(Task::getStatus, "completed", "approved");
        } else if ("due_soon".equals(dueStatus)) {
            wrapper.between(Task::getDueAt, now, now.plusDays(7))
                    .notIn(Task::getStatus, "completed", "approved");
        }
        wrapper.orderByDesc(Task::getCreatedAt);
        Page<Task> result = taskMapper.selectPage(new Page<>(page, size), wrapper);

        fillTaskNames(result.getRecords());
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    public Task getById(Long id) {
        Task task = taskMapper.selectById(id);
        if (task != null) {
            fillTaskNames(Collections.singletonList(task));
        }
        return task;
    }

    public Task getById(Long id, Long userId, String role) {
        assertReadable(id, userId, role);
        return getById(id);
    }

    public void assertReadable(Long taskId, Long userId, String role) {
        Task task = taskMapper.selectById(taskId);
        if (task == null) throw new IllegalArgumentException("任务不存在");
        if (!accessScopeService.isGlobal(role) && !Objects.equals(task.getAssigneeId(), userId)) {
            throw new ForbiddenException("只能查看分配给自己的任务");
        }
    }

    public void assertAssignee(Long taskId, Long userId) {
        Task task = taskMapper.selectById(taskId);
        if (task == null) throw new IllegalArgumentException("任务不存在");
        if (!Objects.equals(task.getAssigneeId(), userId)) {
            throw new ForbiddenException("只能操作分配给自己的任务");
        }
    }

    private void fillTaskNames(List<Task> tasks) {
        if (tasks == null || tasks.isEmpty()) return;

        Set<Long> userIds = new HashSet<>();
        Set<Long> stationIds = new HashSet<>();
        Set<Long> deviceIds = new HashSet<>();
        for (Task task : tasks) {
            if (task.getCreatorId() != null) userIds.add(task.getCreatorId());
            if (task.getAssigneeId() != null) userIds.add(task.getAssigneeId());
            if (task.getStationId() != null) stationIds.add(task.getStationId());
            if (task.getDeviceId() != null) deviceIds.add(task.getDeviceId());
        }

        Map<Long, String> userNameMap = new HashMap<>();
        if (!userIds.isEmpty()) {
            userMapper.selectBatchIds(userIds)
                    .forEach(u -> userNameMap.put(u.getId(), u.getRealName()));
        }

        Map<Long, String> stationNameMap = new HashMap<>();
        if (!stationIds.isEmpty()) {
            stationMapper.selectBatchIds(stationIds)
                    .forEach(s -> stationNameMap.put(s.getId(), s.getName()));
        }

        Map<Long, String> deviceNameMap = new HashMap<>();
        if (!deviceIds.isEmpty()) {
            deviceMapper.selectBatchIds(deviceIds)
                    .forEach(d -> deviceNameMap.put(d.getId(), d.getName()));
        }

        for (Task task : tasks) {
            if (task.getCreatorId() != null) {
                task.setCreatorName(userNameMap.get(task.getCreatorId()));
            }
            if (task.getAssigneeId() != null) {
                task.setAssigneeName(userNameMap.get(task.getAssigneeId()));
            }
            if (task.getStationId() != null) {
                task.setStationName(stationNameMap.get(task.getStationId()));
            }
            if (task.getDeviceId() != null) {
                task.setDeviceName(deviceNameMap.get(task.getDeviceId()));
            }
            task.setDueStatus(calculateDueStatus(task, LocalDateTime.now()));
        }
    }

    @Transactional
    public void create(Task task) {
        LocalDateTime now = LocalDateTime.now();
        if ("maintenance".equals(task.getType())) {
            task.setStatus("active");
            if (task.getNextExecuteAt() == null) task.setNextExecuteAt(now);
        }
        taskMapper.insert(task);

        if ("maintenance".equals(task.getType()) && !task.getNextExecuteAt().isAfter(now)) {
            LocalDateTime scheduledAt = task.getNextExecuteAt();
            Task sub = new Task();
            sub.setParentId(task.getId());
            sub.setType("maintenance_execution");
            sub.setTitle(task.getTitle() + " - " + scheduledAt.format(
                    java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
            sub.setStationId(task.getStationId());
            sub.setDeviceId(task.getDeviceId());
            sub.setEquipment(task.getEquipment());
            sub.setOperationType(task.getOperationType());
            sub.setSourceType(task.getSourceType());
            sub.setSourceId(task.getSourceId());
            sub.setAssigneeId(task.getAssigneeId());
            sub.setCreatorId(task.getCreatorId());
            sub.setContent(task.getContent());
            sub.setStatus("pending");
            sub.setDueAt(calculateDueAt(task.getOperationType(), scheduledAt));
            taskMapper.insert(sub);

            // The first subtask is created immediately, so advance the next schedule now.
            task.setNextExecuteAt(calculateNextExecution(task.getFrequency(), scheduledAt));
            taskMapper.updateById(task);
        }
    }

    @Transactional
    public Task create(TaskCreateRequest request, Long creatorId, String role) {
        if (request == null) throw new IllegalArgumentException("任务内容不能为空");
        String type = request.getType();
        if (!Set.of("repair", "maintenance").contains(type)) {
            throw new IllegalArgumentException("只能创建报修或维保任务");
        }
        if ("user".equals(role) && !"repair".equals(type)) {
            throw new ForbiddenException("运维执行人只能创建报修任务");
        }
        if (!Set.of("admin", "analyst", "user").contains(role)) {
            throw new ForbiddenException("无权创建任务");
        }
        if (request.getTitle() == null || request.getTitle().isBlank()) {
            throw new IllegalArgumentException("任务标题不能为空");
        }

        Device device = request.getDeviceId() == null ? null : deviceMapper.selectById(request.getDeviceId());
        if (request.getDeviceId() != null && device == null) {
            throw new IllegalArgumentException("设备不存在");
        }
        Long stationId = request.getStationId();
        if (device != null) {
            if (stationId != null && !Objects.equals(stationId, device.getStationId())) {
                throw new IllegalArgumentException("设备不属于所选站点");
            }
            stationId = device.getStationId();
        }
        if (stationId == null) throw new IllegalArgumentException("任务必须关联站点");

        Long assigneeId;
        if ("user".equals(role)) {
            if (request.getAssigneeId() != null && !Objects.equals(request.getAssigneeId(), creatorId)) {
                throw new ForbiddenException("运维执行人只能将报修任务指派给自己");
            }
            if (device != null) accessScopeService.requireDevice(device.getId(), creatorId, role);
            else accessScopeService.requireStation(stationId, creatorId, role);
            assigneeId = responsibilityService.validateAssignee(creatorId).getId();
        } else {
            assigneeId = responsibilityService.resolveAssignee(
                    request.getDeviceId(), stationId, request.getAssigneeId());
        }

        Task task = new Task();
        task.setType(type);
        task.setTitle(request.getTitle().trim());
        task.setStationId(stationId);
        task.setDeviceId(request.getDeviceId());
        task.setEquipment(request.getEquipment());
        task.setOperationType(request.getOperationType());
        task.setContent(request.getContent());
        task.setPrice(request.getPrice());
        task.setFrequency(request.getFrequency());
        task.setAssigneeId(assigneeId);
        task.setCreatorId(creatorId);
        task.setSourceType("manual");
        task.setNextExecuteAt(request.getNextExecuteAt());
        task.setDueAt(request.getDueAt() != null ? request.getDueAt()
                : calculateDueAt(request.getOperationType(), LocalDateTime.now()));
        if ("repair".equals(type)) task.setStatus("pending");
        create(task);
        return task;
    }

    @Transactional
    public void update(Long id, TaskCreateRequest request) {
        Task task = taskMapper.selectById(id);
        if (task == null) throw new IllegalArgumentException("任务不存在");
        Device device = request.getDeviceId() == null ? null : deviceMapper.selectById(request.getDeviceId());
        if (request.getDeviceId() != null && device == null) throw new IllegalArgumentException("设备不存在");
        Long stationId = device == null ? request.getStationId() : device.getStationId();
        if (device != null && request.getStationId() != null
                && !Objects.equals(request.getStationId(), device.getStationId())) {
            throw new IllegalArgumentException("设备不属于所选站点");
        }
        Long assigneeId = responsibilityService.resolveAssignee(
                request.getDeviceId(), stationId, request.getAssigneeId());
        task.setTitle(request.getTitle());
        task.setStationId(stationId);
        task.setDeviceId(request.getDeviceId());
        task.setEquipment(request.getEquipment());
        task.setOperationType(request.getOperationType());
        task.setContent(request.getContent());
        task.setPrice(request.getPrice());
        task.setFrequency(request.getFrequency());
        task.setAssigneeId(assigneeId);
        task.setNextExecuteAt(request.getNextExecuteAt());
        task.setDueAt(request.getDueAt());
        taskMapper.updateById(task);
    }

    @Transactional
    public void delete(Long id) {
        qcRecordMapper.update(null, new LambdaUpdateWrapper<QcRecord>()
                .eq(QcRecord::getTaskId, id)
                .set(QcRecord::getTaskId, null));
        alarmRecordMapper.update(null, new LambdaUpdateWrapper<AlarmRecord>()
                .eq(AlarmRecord::getTaskId, id)
                .set(AlarmRecord::getTaskId, null));
        attachmentMapper.delete(new LambdaQueryWrapper<TaskAttachment>().eq(TaskAttachment::getTaskId, id));
        executionMapper.delete(new LambdaQueryWrapper<TaskExecution>().eq(TaskExecution::getTaskId, id));
        approvalMapper.delete(new LambdaQueryWrapper<TaskApproval>().eq(TaskApproval::getTaskId, id));
        List<Task> subs = getSubTasks(id);
        for (Task s : subs) {
            attachmentMapper.delete(new LambdaQueryWrapper<TaskAttachment>().eq(TaskAttachment::getTaskId, s.getId()));
            executionMapper.delete(new LambdaQueryWrapper<TaskExecution>().eq(TaskExecution::getTaskId, s.getId()));
            approvalMapper.delete(new LambdaQueryWrapper<TaskApproval>().eq(TaskApproval::getTaskId, s.getId()));
        }
        taskMapper.delete(new LambdaQueryWrapper<Task>().eq(Task::getParentId, id));
        taskMapper.deleteById(id);
    }

    @Transactional
    public void approve(Long taskId, Long approverId, String action, String reason) {
        if (!Set.of("approved", "rejected").contains(action)) {
            throw new IllegalArgumentException("审批动作只能是通过或驳回");
        }
        Task task = taskMapper.selectById(taskId);
        if (task == null) throw new RuntimeException("任务不存在");

        boolean canApproveMaintenance = "maintenance_execution".equals(task.getType())
                && "executed".equals(task.getStatus());
        boolean canApproveRepair = "repair".equals(task.getType())
                && "pending".equals(task.getStatus());
        if (!canApproveMaintenance && !canApproveRepair) {
            throw new RuntimeException("该任务当前不可审批");
        }

        TaskApproval approval = new TaskApproval();
        approval.setTaskId(taskId);
        approval.setApproverId(approverId);
        approval.setAction(action);
        approval.setReason(reason);
        approvalMapper.insert(approval);

        if ("approved".equals(action)) {
            if ("repair".equals(task.getType())) {
                task.setStatus("approved");
            } else if ("maintenance_execution".equals(task.getType())) {
                task.setStatus("approved");
                task.setCompletedAt(LocalDateTime.now());
            } else {
                task.setStatus("approved");
            }
        } else {
            task.setStatus("rejected");
            task.setRejectReason(reason);
        }
        taskMapper.updateById(task);
    }

    @Transactional
    public TaskExecution execute(Long taskId, Long executorId, String content) {
        TaskExecution execution = new TaskExecution();
        execution.setContent(content);
        return execute(taskId, executorId, execution);
    }

    @Transactional
    public TaskExecution execute(Long taskId, Long executorId, TaskExecution execution) {
        Task task = taskMapper.selectById(taskId);
        if (task == null) throw new RuntimeException("任务不存在");
        if (!Objects.equals(task.getAssigneeId(), executorId)) {
            throw new ForbiddenException("只能执行分配给自己的任务");
        }
        boolean canExecuteMaintenance = "maintenance_execution".equals(task.getType())
                && ("pending".equals(task.getStatus()) || "executed".equals(task.getStatus()));
        boolean canExecuteRepair = "repair".equals(task.getType())
                && ("approved".equals(task.getStatus()) || "executing".equals(task.getStatus()));
        if (!canExecuteMaintenance && !canExecuteRepair) {
            throw new RuntimeException("该任务当前不可执行");
        }

        execution.setTaskId(taskId);
        execution.setExecutorId(executorId);
        execution.setExecuteTime(LocalDateTime.now());
        inspectionChecklistService.validateAndApply(task, execution);
        executionMapper.insert(execution);

        task.setStatus("maintenance_execution".equals(task.getType()) ? "executed" : "executing");
        taskMapper.updateById(task);
        return execution;
    }

    @Transactional
    public void complete(Long taskId) {
        Task task = taskMapper.selectById(taskId);
        if (task == null) throw new RuntimeException("任务不存在");

        if (!"maintenance".equals(task.getType()) || !"active".equals(task.getStatus())) {
            throw new RuntimeException("只有进行中的维保任务可以完结");
        }
        if ("maintenance".equals(task.getType())) {
            List<Task> subtasks = getSubTasks(taskId);
            boolean allDone = subtasks.stream().allMatch(s -> "approved".equals(s.getStatus()));
            if (!allDone) {
                throw new RuntimeException("还有子任务未完成审批，无法完结");
            }
        }

        task.setStatus("completed");
        task.setCompletedAt(LocalDateTime.now());
        taskMapper.updateById(task);
    }

    @Transactional
    public void completeRepair(Long taskId, Double actualPrice) {
        Task task = taskMapper.selectById(taskId);
        if (task == null) throw new RuntimeException("任务不存在");
        if (!"repair".equals(task.getType()) || !"executing".equals(task.getStatus())) {
            throw new RuntimeException("该报修任务当前不可完结");
        }
        TaskExecution latest = null;
        if (task.getOperationType() != null && !task.getOperationType().isBlank()) {
            latest = getLatestExecution(taskId);
            if (latest == null || latest.getActionTaken() == null || latest.getActionTaken().isBlank()
                    || latest.getResult() == null || latest.getResult().isBlank()) {
                throw new RuntimeException("请先补充采取措施和处理结果");
            }
            if (!Integer.valueOf(1).equals(latest.getRestored())) {
                throw new RuntimeException("设备尚未确认恢复，不能完结任务");
            }
        }
        if (actualPrice != null) {
            task.setActualPrice(actualPrice);
        }
        task.setStatus("completed");
        task.setCompletedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        resolveLinkedAlarm(task, latest);
    }

    private TaskExecution getLatestExecution(Long taskId) {
        return executionMapper.selectOne(new LambdaQueryWrapper<TaskExecution>()
                .eq(TaskExecution::getTaskId, taskId)
                .orderByDesc(TaskExecution::getCreatedAt)
                .last("LIMIT 1"));
    }

    @Transactional
    public TaskExecution resubmit(Long taskId, Long executorId, String content) {
        Task task = taskMapper.selectById(taskId);
        if (task == null) throw new RuntimeException("任务不存在");
        if (!Objects.equals(task.getAssigneeId(), executorId)) {
            throw new ForbiddenException("只能重新提交分配给自己的任务");
        }
        if (!"rejected".equals(task.getStatus())) {
            throw new RuntimeException("只有已驳回的子任务可以重新提交");
        }

        TaskExecution execution = new TaskExecution();
        execution.setTaskId(taskId);
        execution.setExecutorId(executorId);
        execution.setContent(content);
        execution.setExecuteTime(LocalDateTime.now());
        executionMapper.insert(execution);

        task.setStatus("repair".equals(task.getType()) ? "pending" : "executed");
        task.setRejectReason(null);
        taskMapper.updateById(task);
        return execution;
    }

    public Map<String, Object> getParentSummary(Long parentId) {
        Task parent = taskMapper.selectById(parentId);
        if (parent != null) fillTaskNames(Collections.singletonList(parent));

        List<Task> subtasks = getSubTasks(parentId);

        Map<String, Long> statusCounts = new LinkedHashMap<>();
        for (Task s : subtasks) {
            statusCounts.merge(s.getStatus(), 1L, Long::sum);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("task", parent);
        result.put("subtasks", subtasks);
        result.put("statusCounts", statusCounts);
        result.put("totalSubtaskCount", subtasks.size());
        return result;
    }

    public List<TaskApproval> getApprovals(Long taskId) {
        List<TaskApproval> list = approvalMapper.selectList(
                new LambdaQueryWrapper<TaskApproval>()
                        .eq(TaskApproval::getTaskId, taskId)
                        .orderByDesc(TaskApproval::getCreatedAt));

        Set<Long> approverIds = list.stream()
                .map(TaskApproval::getApproverId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (!approverIds.isEmpty()) {
            Map<Long, String> nameMap = new HashMap<>();
            userMapper.selectBatchIds(approverIds)
                    .forEach(u -> nameMap.put(u.getId(), u.getRealName()));
            for (TaskApproval a : list) {
                if (a.getApproverId() != null) {
                    a.setApproverName(nameMap.get(a.getApproverId()));
                }
            }
        }
        return list;
    }

    public List<TaskExecution> getExecutions(Long taskId) {
        List<TaskExecution> list = executionMapper.selectList(
                new LambdaQueryWrapper<TaskExecution>()
                        .eq(TaskExecution::getTaskId, taskId)
                        .orderByDesc(TaskExecution::getCreatedAt));

        Set<Long> executorIds = list.stream()
                .map(TaskExecution::getExecutorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (!executorIds.isEmpty()) {
            Map<Long, String> nameMap = new HashMap<>();
            userMapper.selectBatchIds(executorIds)
                    .forEach(u -> nameMap.put(u.getId(), u.getRealName()));
            for (TaskExecution e : list) {
                if (e.getExecutorId() != null) {
                    e.setExecutorName(nameMap.get(e.getExecutorId()));
                }
            }
        }
        list.forEach(inspectionChecklistService::enrich);
        return list;
    }

    public com.zhongli.yunwei.dto.InspectionChecklistTemplate getInspectionTemplate(Long taskId) {
        return inspectionChecklistService.templateForTask(taskId);
    }

    public List<TaskAttachment> getAttachments(Long taskId) {
        return attachmentMapper.selectList(
                new LambdaQueryWrapper<TaskAttachment>()
                        .eq(TaskAttachment::getTaskId, taskId)
                        .orderByDesc(TaskAttachment::getCreatedAt));
    }

    public void addAttachment(TaskAttachment attachment) {
        attachmentMapper.insert(attachment);
    }

    @Transactional
    public Task createQualityTask(Long deviceId, Long creatorId, Long assigneeId,
                                  DataQualitySummary quality) {
        if (quality == null || "good".equals(quality.getOverallStatus())) {
            throw new IllegalArgumentException("当前数据质量正常，无需生成任务");
        }
        Device device = deviceMapper.selectById(deviceId);
        if (device == null) throw new IllegalArgumentException("设备不存在");
        assigneeId = responsibilityService.resolveAssignee(deviceId, device.getStationId(), assigneeId);

        Task existing = taskMapper.selectOne(new LambdaQueryWrapper<Task>()
                .eq(Task::getDeviceId, deviceId)
                .eq(Task::getSourceType, "data_quality")
                .ne(Task::getStatus, "completed")
                .orderByDesc(Task::getCreatedAt)
                .last("LIMIT 1"));
        if (existing != null) return existing;

        Task task = new Task();
        task.setType("repair");
        task.setTitle("数据质量异常 - " + device.getName());
        task.setStationId(device.getStationId());
        task.setDeviceId(deviceId);
        task.setEquipment(device.getName());
        task.setOperationType("data_quality");
        task.setSourceType("data_quality");
        task.setCreatorId(creatorId);
        task.setAssigneeId(assigneeId);
        task.setStatus("pending");
        task.setDueAt(calculateDueAt("data_quality", LocalDateTime.now()));
        task.setContent(buildQualityTaskContent(quality));
        taskMapper.insert(task);
        return task;
    }

    private String buildQualityTaskContent(DataQualitySummary quality) {
        String completeness = quality.getCompletenessRate() == null ? "不适用"
                : quality.getCompletenessRate() + "%";
        String coverage = quality.getFactorCoverageRate() == null ? "不适用"
                : quality.getFactorCoverageRate() + "%";
        String validity = quality.getValidityRate() == null ? "无数据"
                : quality.getValidityRate() + "%";
        return "数据类型：" + quality.getDataType()
                + "；时间完整率：" + completeness
                + "；因子覆盖率：" + coverage
                + "；有效率：" + validity
                + "；数据延迟：" + (quality.getDelayMinutes() == null ? "无数据" : quality.getDelayMinutes() + "分钟")
                + "；异常标志：" + quality.getFlagCounts();
    }

    @Transactional
    public Task createQcTask(Long qcRecordId, Long creatorId, Long assigneeId) {
        QcRecord record = qcRecordMapper.selectById(qcRecordId);
        if (record == null) throw new IllegalArgumentException("质控记录不存在");
        if (!"fail".equals(record.getResult())) {
            throw new IllegalArgumentException("仅未通过的质控记录需要生成任务");
        }
        if (record.getTaskId() != null) {
            Task linked = taskMapper.selectById(record.getTaskId());
            if (linked != null) return linked;
        }
        Task existing = taskMapper.selectOne(new LambdaQueryWrapper<Task>()
                .eq(Task::getSourceType, "quality_control")
                .eq(Task::getSourceId, qcRecordId)
                .orderByDesc(Task::getCreatedAt)
                .last("LIMIT 1"));
        if (existing != null) {
            record.setTaskId(existing.getId());
            qcRecordMapper.updateById(record);
            return existing;
        }

        Device device = deviceMapper.selectById(record.getDeviceId());
        if (device == null) throw new IllegalArgumentException("质控记录关联设备不存在");
        assigneeId = responsibilityService.resolveAssignee(device.getId(), device.getStationId(), assigneeId);
        Task task = new Task();
        task.setType("repair");
        task.setTitle("质控未通过 - " + device.getName() + " - " + record.getFactorCode());
        task.setStationId(device.getStationId());
        task.setDeviceId(device.getId());
        task.setEquipment(device.getName());
        task.setOperationType("calibration");
        task.setSourceType("quality_control");
        task.setSourceId(qcRecordId);
        task.setCreatorId(creatorId);
        task.setAssigneeId(assigneeId);
        task.setStatus("pending");
        task.setDueAt(calculateDueAt("calibration", LocalDateTime.now()));
        task.setContent(buildQcTaskContent(record));
        taskMapper.insert(task);

        record.setTaskId(task.getId());
        qcRecordMapper.updateById(record);
        return task;
    }

    private String buildQcTaskContent(QcRecord record) {
        return "质控项目：" + record.getPlanName()
                + "；标准依据：" + record.getStandardCode()
                + "；监测因子：" + record.getFactorCode()
                + "；标准值：" + displayValue(record.getExpectedValue())
                + "；实测值：" + displayValue(record.getMeasuredValue())
                + "；计算结果：" + displayValue(record.getCalculatedValue())
                + (record.getMetricUnit() == null ? "" : record.getMetricUnit())
                + "；执行时间：" + record.getPerformedAt()
                + "；记录来源：" + ("hj212".equals(record.getRecordSource()) ? "HJ212自动上报" : "人工登记");
    }

    private String displayValue(Double value) {
        return value == null ? "未提供" : String.valueOf(value);
    }

    @Transactional
    public Task createAlarmTask(Long alarmId, Long creatorId, Long assigneeId) {
        AlarmRecord alarm = alarmRecordMapper.selectById(alarmId);
        if (alarm == null) throw new IllegalArgumentException("报警记录不存在");
        if ("resolved".equals(alarm.getStatus())) {
            throw new IllegalArgumentException("已解决报警无需生成任务");
        }
        if (alarm.getTaskId() != null) {
            Task linked = taskMapper.selectById(alarm.getTaskId());
            if (linked != null) return linked;
        }
        Task existing = taskMapper.selectOne(new LambdaQueryWrapper<Task>()
                .eq(Task::getSourceType, "alarm")
                .eq(Task::getSourceId, alarmId)
                .orderByDesc(Task::getCreatedAt)
                .last("LIMIT 1"));
        if (existing != null) {
            linkAlarmTask(alarm, existing, creatorId);
            return existing;
        }

        Device device = deviceMapper.selectById(alarm.getDeviceId());
        if (device == null) throw new IllegalArgumentException("报警关联设备不存在");
        assigneeId = responsibilityService.resolveAssignee(device.getId(), device.getStationId(), assigneeId);
        Task task = new Task();
        task.setType("repair");
        task.setTitle(("offline".equals(alarm.getAlarmType()) ? "设备掉线处置 - " : "报警处置 - ")
                + device.getName() + " - " + alarm.getFactorCode());
        task.setStationId(device.getStationId());
        task.setDeviceId(device.getId());
        task.setEquipment(device.getName());
        task.setOperationType("repair");
        task.setSourceType("alarm");
        task.setSourceId(alarmId);
        task.setCreatorId(creatorId);
        task.setAssigneeId(assigneeId);
        task.setStatus("pending");
        task.setDueAt(calculateDueAt("repair", LocalDateTime.now()));
        task.setContent(buildAlarmTaskContent(alarm));
        taskMapper.insert(task);

        linkAlarmTask(alarm, task, creatorId);
        return task;
    }

    private void linkAlarmTask(AlarmRecord alarm, Task task, Long handlerId) {
        alarm.setTaskId(task.getId());
        if ("active".equals(alarm.getStatus())) {
            alarm.setStatus("handled");
            alarm.setHandlerId(handlerId);
            alarm.setHandleTime(LocalDateTime.now());
            alarm.setHandleRemark("已生成关联运维任务 #" + task.getId());
        }
        alarmRecordMapper.updateById(alarm);
    }

    private String buildAlarmTaskContent(AlarmRecord alarm) {
        return "报警类型：" + alarm.getAlarmType()
                + "；监测因子：" + alarm.getFactorCode()
                + "；触发值：" + displayValue(alarm.getAlarmValue())
                + "；阈值：" + displayValue(alarm.getThresholdValue())
                + "；数据类型：" + (alarm.getDataType() == null ? "设备状态" : alarm.getDataType())
                + (alarm.getStatType() == null ? "" : "/" + alarm.getStatType())
                + "；判断依据：" + (alarm.getStandardCode() == null
                ? alarm.getAlarmSource() : alarm.getStandardCode() + " " + alarm.getStandardLevel())
                + "；发生时间：" + alarm.getDataTime();
    }

    private void resolveLinkedAlarm(Task task, TaskExecution execution) {
        if (!"alarm".equals(task.getSourceType()) || task.getSourceId() == null) return;
        AlarmRecord alarm = alarmRecordMapper.selectById(task.getSourceId());
        if (alarm == null) return;
        alarm.setStatus("resolved");
        alarm.setHandleTime(LocalDateTime.now());
        if (execution != null) {
            alarm.setHandlerId(execution.getExecutorId());
            String taskRemark = "关联任务 #" + task.getId() + " 已完成"
                    + (execution.getResult() == null ? "" : "：" + execution.getResult());
            alarm.setHandleRemark(alarm.getHandleRemark() == null || alarm.getHandleRemark().isBlank()
                    ? taskRemark : alarm.getHandleRemark() + "；" + taskRemark);
        }
        alarmRecordMapper.updateById(alarm);
    }

    public List<Task> getSubTasks(Long parentId) {
        List<Task> list = taskMapper.selectList(
                new LambdaQueryWrapper<Task>()
                        .eq(Task::getParentId, parentId)
                        .orderByDesc(Task::getCreatedAt));
        fillTaskNames(list);
        return list;
    }

    @Transactional
    public Task createSubTask(Long parentId) {
        Task parent = taskMapper.selectById(parentId);
        if (parent == null) throw new RuntimeException("父任务不存在");
        if (!"maintenance".equals(parent.getType()) || !"active".equals(parent.getStatus())) {
            throw new RuntimeException("只有进行中的维保任务可以新增子任务");
        }

        Task sub = new Task();
        sub.setParentId(parentId);
        sub.setType("maintenance_execution");
        sub.setTitle(parent.getTitle() + " - " + java.time.LocalDateTime.now().format(
                java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
        sub.setStationId(parent.getStationId());
        sub.setDeviceId(parent.getDeviceId());
        sub.setEquipment(parent.getEquipment());
        sub.setOperationType(parent.getOperationType());
        sub.setSourceType(parent.getSourceType());
        sub.setSourceId(parent.getSourceId());
        sub.setAssigneeId(parent.getAssigneeId());
        sub.setCreatorId(parent.getCreatorId());
        sub.setStatus("pending");
        sub.setDueAt(calculateDueAt(parent.getOperationType(), LocalDateTime.now()));
        taskMapper.insert(sub);

        return sub;
    }

    public static LocalDateTime calculateNextExecution(String frequency, LocalDateTime from) {
        String freq = frequency == null ? "每月" : frequency;
        return switch (freq) {
            case "每日" -> from.plusDays(1);
            case "每周" -> from.plusWeeks(1);
            case "每季度" -> from.plusMonths(3);
            case "每年" -> from.plusYears(1);
            case "每月" -> from.plusMonths(1);
            default -> from.plusMonths(1);
        };
    }

    public static LocalDateTime calculateDueAt(String operationType, LocalDateTime scheduledAt) {
        if (scheduledAt == null) return null;
        return switch (operationType == null ? "maintenance" : operationType) {
            case "data_quality" -> scheduledAt.plusHours(4);
            case "calibration", "inspection", "repair" -> scheduledAt.plusDays(1);
            default -> scheduledAt.plusDays(3);
        };
    }

    public Map<String, Object> getDueOverview(int days, Long userId, String role) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime soon = now.plusDays(Math.max(1, Math.min(days, 30)));
        LambdaQueryWrapper<Task> scope = openDueTaskScope(userId, role);
        long overdue = taskMapper.selectCount(scope.clone().lt(Task::getDueAt, now));
        long dueSoon = taskMapper.selectCount(scope.clone().between(Task::getDueAt, now, soon));
        List<Task> tasks = taskMapper.selectList(scope.clone()
                .le(Task::getDueAt, soon)
                .orderByAsc(Task::getDueAt)
                .last("LIMIT 10"));
        fillTaskNames(tasks);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("overdue", overdue);
        result.put("dueSoon", dueSoon);
        result.put("tasks", tasks);
        return result;
    }

    private LambdaQueryWrapper<Task> openDueTaskScope(Long userId, String role) {
        LambdaQueryWrapper<Task> wrapper = new LambdaQueryWrapper<Task>()
                .isNotNull(Task::getDueAt)
                .notIn(Task::getStatus, "completed", "approved");
        if ("user".equals(role) && userId != null) wrapper.eq(Task::getAssigneeId, userId);
        return wrapper;
    }

    private String calculateDueStatus(Task task, LocalDateTime now) {
        if (task.getDueAt() == null || "completed".equals(task.getStatus())
                || "approved".equals(task.getStatus())) return "none";
        if (task.getDueAt().isBefore(now)) return "overdue";
        if (!task.getDueAt().isAfter(now.plusDays(7))) return "due_soon";
        return "scheduled";
    }

    public TaskAttachment getAttachment(Long attachmentId) {
        return attachmentMapper.selectById(attachmentId);
    }

    public long countByStatus(String status) {
        return countByStatus(status, null, "admin");
    }

    public long countByStatus(String status, Long userId, String role) {
        LambdaQueryWrapper<Task> wrapper = new LambdaQueryWrapper<Task>()
                .eq(Task::getStatus, status);
        if ("user".equals(role)) wrapper.eq(Task::getAssigneeId, userId);
        return taskMapper.selectCount(wrapper);
    }
}
