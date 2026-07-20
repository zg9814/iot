package com.zhongli.yunwei.service;

import com.zhongli.yunwei.dto.DataQualitySummary;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.AlarmRecord;
import com.zhongli.yunwei.entity.QcRecord;
import com.zhongli.yunwei.entity.Task;
import com.zhongli.yunwei.entity.TaskExecution;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.AlarmRecordMapper;
import com.zhongli.yunwei.mapper.QcRecordMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import com.zhongli.yunwei.mapper.TaskApprovalMapper;
import com.zhongli.yunwei.mapper.TaskAttachmentMapper;
import com.zhongli.yunwei.mapper.TaskExecutionMapper;
import com.zhongli.yunwei.mapper.TaskMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

class TaskServiceTest {
    @Mock private TaskMapper taskMapper;
    @Mock private TaskApprovalMapper approvalMapper;
    @Mock private TaskExecutionMapper executionMapper;
    @Mock private TaskAttachmentMapper attachmentMapper;
    @Mock private SysUserMapper userMapper;
    @Mock private StationMapper stationMapper;
    @Mock private DeviceMapper deviceMapper;
    @Mock private QcRecordMapper qcRecordMapper;
    @Mock private AlarmRecordMapper alarmRecordMapper;
    @Mock private InspectionChecklistService inspectionChecklistService;
    @Mock private ResponsibilityService responsibilityService;
    @Mock private AccessScopeService accessScopeService;

    @InjectMocks
    private TaskService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(responsibilityService.resolveAssignee(any(), any(), any())).thenReturn(8L);
    }

    @Test
    void approvedRepairMovesToExecutableState() {
        Task task = task("repair", "pending");
        when(taskMapper.selectById(1L)).thenReturn(task);

        service.approve(1L, 9L, "approved", "同意处理");

        assertEquals("approved", task.getStatus());
        verify(approvalMapper).insert(any());
        verify(taskMapper).updateById(task);
    }

    @Test
    void repairExecutionPersistsStructuredTraceAndMovesToExecuting() {
        Task task = task("repair", "approved");
        when(taskMapper.selectById(1L)).thenReturn(task);
        TaskExecution input = new TaskExecution();
        input.setContent("检查分析仪");
        input.setActionTaken("更换滤芯并校准");
        input.setBeforeValue(1.2);
        input.setReferenceValue(1.0);
        input.setAfterValue(1.01);
        input.setRestored(1);

        service.execute(1L, 8L, input);

        ArgumentCaptor<TaskExecution> captor = ArgumentCaptor.forClass(TaskExecution.class);
        verify(executionMapper).insert(captor.capture());
        assertEquals(1L, captor.getValue().getTaskId());
        assertEquals(8L, captor.getValue().getExecutorId());
        assertEquals("更换滤芯并校准", captor.getValue().getActionTaken());
        assertEquals(1.01, captor.getValue().getAfterValue());
        assertEquals("executing", task.getStatus());
    }

    @Test
    void taskCannotBeExecutedByAnotherUser() {
        Task task = task("repair", "approved");
        task.setAssigneeId(8L);
        when(taskMapper.selectById(1L)).thenReturn(task);

        assertThrows(com.zhongli.yunwei.common.ForbiddenException.class,
                () -> service.execute(1L, 9L, new TaskExecution()));
        verify(executionMapper, never()).insert(any());
    }

    @Test
    void rejectedRepairResubmissionReturnsToApprovalQueue() {
        Task task = task("repair", "rejected");
        when(taskMapper.selectById(1L)).thenReturn(task);

        service.resubmit(1L, 8L, "补充故障说明");

        assertEquals("pending", task.getStatus());
        verify(executionMapper).insert(any());
        verify(taskMapper).updateById(task);
    }

    @Test
    void structuredRepairCannotCompleteUntilRecoveryIsConfirmed() {
        Task task = task("repair", "executing");
        task.setOperationType("data_quality");
        when(taskMapper.selectById(1L)).thenReturn(task);
        TaskExecution execution = new TaskExecution();
        execution.setActionTaken("检查通信链路");
        execution.setResult("数据恢复上传");
        execution.setRestored(0);
        when(executionMapper.selectOne(any())).thenReturn(execution);

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.completeRepair(1L, null));

        assertEquals("设备尚未确认恢复，不能完结任务", error.getMessage());
    }

    @Test
    void qualityIssueCreatesDeviceLinkedTaskAndAvoidsDuplicateOpenTask() {
        Device device = new Device();
        device.setId(3L);
        device.setName("air-station-1");
        device.setStationId(4L);
        when(deviceMapper.selectById(3L)).thenReturn(device);
        when(taskMapper.selectOne(any())).thenReturn(null);
        DataQualitySummary quality = new DataQualitySummary();
        quality.setOverallStatus("critical");
        quality.setDataType("hourly");
        quality.setCompletenessRate(50.0);
        quality.setFactorCoverageRate(75.0);
        quality.setValidityRate(90.0);
        quality.setDelayMinutes(120L);

        Task created = service.createQualityTask(3L, 7L, null, quality);

        assertEquals(3L, created.getDeviceId());
        assertEquals("data_quality", created.getOperationType());
        assertEquals("data_quality", created.getSourceType());
        assertEquals("pending", created.getStatus());
        verify(taskMapper).insert(created);

        Task existing = task("repair", "pending");
        when(taskMapper.selectOne(any())).thenReturn(existing);
        Task reused = service.createQualityTask(3L, 7L, null, quality);
        assertEquals(existing, reused);
        verify(taskMapper, times(1)).insert(any());
    }

    @Test
    void failedQcRecordCreatesLinkedCalibrationTask() {
        QcRecord record = new QcRecord();
        record.setId(12L);
        record.setDeviceId(3L);
        record.setPlanName("高浓度标样核查");
        record.setStandardCode("HJ 915.3-2024");
        record.setFactorCode("w21003");
        record.setExpectedValue(1.0);
        record.setMeasuredValue(1.1);
        record.setCalculatedValue(10.0);
        record.setMetricUnit("%");
        record.setResult("fail");
        record.setRecordSource("hj212");
        record.setPerformedAt(LocalDateTime.of(2026, 7, 16, 12, 0));
        Device device = new Device();
        device.setId(3L);
        device.setStationId(4L);
        device.setName("water-station-1");
        when(qcRecordMapper.selectById(12L)).thenReturn(record);
        when(deviceMapper.selectById(3L)).thenReturn(device);
        when(taskMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            Task task = invocation.getArgument(0);
            task.setId(55L);
            return 1;
        }).when(taskMapper).insert(any(Task.class));

        Task created = service.createQcTask(12L, 7L, 8L);

        assertEquals("calibration", created.getOperationType());
        assertEquals("quality_control", created.getSourceType());
        assertEquals(12L, created.getSourceId());
        assertEquals(3L, created.getDeviceId());
        assertEquals(8L, created.getAssigneeId());
        assertEquals("pending", created.getStatus());
        assertEquals(55L, record.getTaskId());
        verify(qcRecordMapper).updateById(record);
    }

    @Test
    void passingQcRecordCannotCreateCorrectiveTask() {
        QcRecord record = new QcRecord();
        record.setResult("pass");
        when(qcRecordMapper.selectById(12L)).thenReturn(record);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.createQcTask(12L, 7L, null));

        assertEquals("仅未通过的质控记录需要生成任务", error.getMessage());
    }

    @Test
    void qcTaskCreationReusesAlreadyLinkedTask() {
        QcRecord record = new QcRecord();
        record.setResult("fail");
        record.setTaskId(55L);
        Task existing = task("repair", "pending");
        existing.setId(55L);
        when(qcRecordMapper.selectById(12L)).thenReturn(record);
        when(taskMapper.selectById(55L)).thenReturn(existing);

        Task result = service.createQcTask(12L, 7L, null);

        assertEquals(existing, result);
        verify(taskMapper, never()).insert(any());
    }

    @Test
    void activeAlarmCreatesDeviceLinkedRepairTask() {
        AlarmRecord alarm = new AlarmRecord();
        alarm.setId(21L);
        alarm.setDeviceId(3L);
        alarm.setFactorCode("w21003");
        alarm.setAlarmType("upper");
        alarm.setAlarmValue(1.4);
        alarm.setThresholdValue(1.0);
        alarm.setAlarmSource("standard");
        alarm.setStandardCode("GB 3838-2002");
        alarm.setStandardLevel("III类");
        alarm.setDataType("hourly");
        alarm.setStatType("Avg");
        alarm.setDataTime(LocalDateTime.of(2026, 7, 16, 11, 0));
        alarm.setStatus("active");
        Device device = new Device();
        device.setId(3L);
        device.setStationId(4L);
        device.setName("water-station-1");
        when(alarmRecordMapper.selectById(21L)).thenReturn(alarm);
        when(deviceMapper.selectById(3L)).thenReturn(device);
        when(taskMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            Task task = invocation.getArgument(0);
            task.setId(66L);
            return 1;
        }).when(taskMapper).insert(any(Task.class));

        Task created = service.createAlarmTask(21L, 7L, 8L);

        assertEquals("alarm", created.getSourceType());
        assertEquals(21L, created.getSourceId());
        assertEquals("repair", created.getOperationType());
        assertEquals(66L, alarm.getTaskId());
        assertEquals("handled", alarm.getStatus());
        assertEquals(7L, alarm.getHandlerId());
        verify(alarmRecordMapper).updateById(alarm);
    }

    @Test
    void completedAlarmTaskAutomaticallyResolvesLinkedAlarm() {
        Task task = task("repair", "executing");
        task.setOperationType("repair");
        task.setSourceType("alarm");
        task.setSourceId(21L);
        TaskExecution execution = new TaskExecution();
        execution.setExecutorId(8L);
        execution.setActionTaken("检查采样和分析单元");
        execution.setResult("复测恢复正常");
        execution.setRestored(1);
        AlarmRecord alarm = new AlarmRecord();
        alarm.setId(21L);
        alarm.setStatus("handled");
        when(taskMapper.selectById(1L)).thenReturn(task);
        when(executionMapper.selectOne(any())).thenReturn(execution);
        when(alarmRecordMapper.selectById(21L)).thenReturn(alarm);

        service.completeRepair(1L, null);

        assertEquals("completed", task.getStatus());
        assertEquals("resolved", alarm.getStatus());
        assertEquals(8L, alarm.getHandlerId());
        assertEquals(true, alarm.getHandleRemark().contains("复测恢复正常"));
        verify(alarmRecordMapper).updateById(alarm);
    }

    @Test
    void futureMaintenancePlanWaitsUntilItsFirstScheduledTime() {
        Task task = new Task();
        task.setType("maintenance");
        task.setOperationType("calibration");
        task.setFrequency("每月");
        LocalDateTime firstRun = LocalDateTime.now().plusDays(5);
        task.setNextExecuteAt(firstRun);

        service.create(task);

        assertEquals("active", task.getStatus());
        assertEquals(firstRun, task.getNextExecuteAt());
        verify(taskMapper, times(1)).insert(task);
    }

    private Task task(String type, String status) {
        Task task = new Task();
        task.setId(1L);
        task.setType(type);
        task.setStatus(status);
        task.setAssigneeId(8L);
        return task;
    }
}
