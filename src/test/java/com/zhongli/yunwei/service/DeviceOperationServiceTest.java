package com.zhongli.yunwei.service;

import com.zhongli.yunwei.dto.DeviceOperationEventRequest;
import com.zhongli.yunwei.dto.DeviceOperationFilingRequest;
import com.zhongli.yunwei.dto.DeviceOperationRecoveryRequest;
import com.zhongli.yunwei.dto.DeviceOperationReviewRequest;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceOperationEvent;
import com.zhongli.yunwei.entity.QcRecord;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.DeviceOperationEventMapper;
import com.zhongli.yunwei.mapper.QcRecordMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeviceOperationServiceTest {
    @Mock private DeviceOperationEventMapper eventMapper;
    @Mock private DeviceMapper deviceMapper;
    @Mock private StationMapper stationMapper;
    @Mock private SysUserMapper userMapper;
    @Mock private QcRecordMapper qcRecordMapper;

    @InjectMocks private DeviceOperationService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(stationMapper.selectBatchIds(any())).thenReturn(List.of());
        when(deviceMapper.selectBatchIds(any())).thenReturn(List.of());
        when(userMapper.selectBatchIds(any())).thenReturn(List.of());
    }

    @Test
    void plannedShutdownStartsPendingApproval() {
        when(deviceMapper.selectById(2L)).thenReturn(device("ambient_air"));
        DeviceOperationEventRequest request = plannedRequest(48);

        DeviceOperationEvent event = service.create(request, 8L);

        assertEquals("pending_approval", event.getStatus());
        assertEquals("pending", event.getApprovalStatus());
        assertEquals(0, event.getFilingRequired());
        assertEquals(0, event.getStationWide());
        assertEquals("not_required", event.getSupplementalMonitoringStatus());
        verify(eventMapper).insert(event);
    }

    @Test
    void stationWideSurfaceWaterShutdownRequiresSupplementaryMonitoring() {
        when(deviceMapper.selectById(2L)).thenReturn(device("surface_water"));
        DeviceOperationEventRequest request = emergencyRequest("fault_shutdown");
        request.setStationWide(1);
        request.setInterruptionCause("infrastructure_failure");

        DeviceOperationEvent event = service.create(request, 8L);

        assertEquals(1, event.getStationWide());
        assertEquals("infrastructure_failure", event.getInterruptionCause());
        assertEquals("pending", event.getSupplementalMonitoringStatus());
    }

    @Test
    void forceMajeureExemptionRequiresReason() {
        when(deviceMapper.selectById(2L)).thenReturn(device("surface_water"));
        DeviceOperationEventRequest request = emergencyRequest("fault_shutdown");
        request.setStationWide(1);
        request.setInterruptionCause("force_majeure");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.create(request, 8L));
        assertEquals("不可抗力无法人工采样时必须填写豁免原因", error.getMessage());

        request.setSupplementalExemptionReason("洪水期间无法安全到达采样断面");
        DeviceOperationEvent event = service.create(request, 8L);
        assertEquals("exempt", event.getSupplementalMonitoringStatus());
        assertEquals("洪水期间无法安全到达采样断面", event.getSupplementalExemptionReason());
    }

    @Test
    void individualWaterDeviceShutdownDoesNotRequireSupplementaryMonitoring() {
        when(deviceMapper.selectById(2L)).thenReturn(device("surface_water"));
        DeviceOperationEvent event = service.create(emergencyRequest("maintenance_shutdown"), 8L);

        assertEquals(0, event.getStationWide());
        assertEquals("not_required", event.getSupplementalMonitoringStatus());
    }

    @Test
    void plannedShutdownCannotBeRegisteredRetrospectively() {
        when(deviceMapper.selectById(2L)).thenReturn(device("ambient_air"));
        DeviceOperationEventRequest request = plannedRequest(24);
        request.setPlannedStart(LocalDateTime.now().minusHours(2));
        request.setPlannedEnd(LocalDateTime.now().plusHours(22));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.create(request, 8L));

        assertEquals("计划开始时间必须晚于当前时间", error.getMessage());
        verify(eventMapper, never()).insert(any());
    }

    @Test
    void plannedShutdownOverThreeDaysRequiresFilingBeforeStart() {
        when(deviceMapper.selectById(2L)).thenReturn(device("ambient_air"));
        DeviceOperationEvent event = service.create(plannedRequest(97), 8L);
        event.setStatus("approved");
        event.setApprovalStatus("approved");
        when(eventMapper.selectById(5L)).thenReturn(event);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.start(5L, LocalDateTime.now(), 8L, "user"));

        assertEquals("预计停运超过3天，完成备案后才能开始停运", error.getMessage());
        assertEquals(1, event.getFilingRequired());
        assertEquals("pending", event.getFilingStatus());
        verify(eventMapper, never()).updateById(any());
    }

    @Test
    void supervisorCanApproveThenOwnerStartsShortPlannedShutdown() {
        DeviceOperationEvent event = event("planned_shutdown", LocalDateTime.now().minusHours(1));
        event.setStatus("pending_approval");
        event.setApprovalStatus("pending");
        event.setPlannedStart(LocalDateTime.now().plusHours(1));
        event.setPlannedEnd(LocalDateTime.now().plusHours(5));
        when(eventMapper.selectById(5L)).thenReturn(event);

        DeviceOperationReviewRequest review = new DeviceOperationReviewRequest();
        review.setAction("approved");
        service.review(5L, review, 9L);
        DeviceOperationEvent started = service.start(5L, LocalDateTime.now(), 8L, "user");

        assertEquals("active", started.getStatus());
        assertEquals(9L, started.getReviewerId());
        assertNotNull(started.getActualStart());
    }

    @Test
    void substituteActivationRequiresInstrumentIdentityAndSevenDayFiling() {
        when(deviceMapper.selectById(2L)).thenReturn(device("ambient_air"));
        DeviceOperationEventRequest request = emergencyRequest("backup_activation");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.create(request, 8L));
        assertEquals("启用备用或更换仪器时必须填写仪器名称", error.getMessage());

        request.setSubstituteName("备用二氧化硫分析仪");
        request.setSubstituteSerial("SO2-B-01");
        DeviceOperationEvent event = service.create(request, 8L);
        assertEquals(1, event.getFilingRequired());
        assertEquals("pending", event.getFilingStatus());
        assertEquals(event.getActualStart().plusDays(7), event.getFilingDeadline());
    }

    @Test
    void waterRecoveryMustUseWaterRestartVerification() {
        DeviceOperationEvent event = event("fault_shutdown", LocalDateTime.now().minusHours(3));
        when(eventMapper.selectById(5L)).thenReturn(event);
        when(deviceMapper.selectById(2L)).thenReturn(device("surface_water"));
        QcRecord qc = qc("air_maintenance_verification", "pass");
        when(qcRecordMapper.selectById(7L)).thenReturn(qc);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.recover(5L, recoveryRequest(), 8L, "user"));

        assertEquals("恢复运行必须使用“停运恢复质控核查”质控记录", error.getMessage());
        verify(eventMapper, never()).updateById(any());
    }

    @Test
    void pendingSupplementaryMonitoringBlocksRecoveryBeforeQcValidation() {
        DeviceOperationEvent event = event("fault_shutdown", LocalDateTime.now().minusHours(3));
        event.setStationWide(1);
        event.setSupplementalMonitoringStatus("pending");
        when(eventMapper.selectById(5L)).thenReturn(event);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.recover(5L, recoveryRequest(), 8L, "user"));

        assertEquals("整站停运人工补充监测尚未审核通过，不能恢复运行", error.getMessage());
        verify(qcRecordMapper, never()).selectById(any());
    }

    @Test
    void failedRecoveryQcKeepsEventActive() {
        DeviceOperationEvent event = event("fault_shutdown", LocalDateTime.now().minusHours(3));
        when(eventMapper.selectById(5L)).thenReturn(event);
        when(deviceMapper.selectById(2L)).thenReturn(device("ambient_air"));
        when(qcRecordMapper.selectById(7L)).thenReturn(qc("air_maintenance_verification", "fail"));

        DeviceOperationEvent recovered = service.recover(5L, recoveryRequest(), 8L, "user");

        assertEquals("active", recovered.getStatus());
        assertEquals("fail", recovered.getRecoveryResult());
        assertNull(recovered.getActualEnd());
        verify(eventMapper).updateById(event);
    }

    @Test
    void passingRecoveryQcClosesEventAndTriggersLongShutdownFiling() {
        DeviceOperationEvent event = event("fault_shutdown", LocalDateTime.now().minusDays(4));
        when(eventMapper.selectById(5L)).thenReturn(event);
        when(deviceMapper.selectById(2L)).thenReturn(device("ambient_air"));
        when(qcRecordMapper.selectById(7L)).thenReturn(qc("air_maintenance_verification", "pass"));

        DeviceOperationEvent recovered = service.recover(5L, recoveryRequest(), 8L, "user");

        assertEquals("closed", recovered.getStatus());
        assertEquals("pass", recovered.getRecoveryResult());
        assertNotNull(recovered.getActualEnd());
        assertEquals(1, recovered.getFilingRequired());
        assertEquals("overdue", recovered.getFilingStatus());
    }

    @Test
    void filingRequiresReferenceAndRecordsEvidence() {
        DeviceOperationEvent event = event("instrument_replacement", LocalDateTime.now().minusDays(2));
        event.setFilingRequired(1);
        event.setFilingDeadline(LocalDateTime.now().plusDays(5));
        event.setFilingStatus("pending");
        when(eventMapper.selectById(5L)).thenReturn(event);

        DeviceOperationFilingRequest request = new DeviceOperationFilingRequest();
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.file(5L, request, 9L));
        assertEquals("备案编号或凭证不能为空", error.getMessage());

        request.setReference("环备字〔2026〕017号");
        DeviceOperationEvent filed = service.file(5L, request, 9L);
        assertEquals("filed", filed.getFilingStatus());
        assertEquals("环备字〔2026〕017号", filed.getFilingReference());
        assertNotNull(filed.getFiledAt());
    }

    @Test
    void plannedShutdownCannotBeFiledBeforeApproval() {
        DeviceOperationEvent event = event("planned_shutdown", null);
        event.setStatus("pending_approval");
        event.setApprovalStatus("pending");
        event.setPlannedStart(LocalDateTime.now().plusDays(1));
        event.setPlannedEnd(LocalDateTime.now().plusDays(5));
        event.setFilingRequired(1);
        event.setFilingDeadline(event.getPlannedStart());
        event.setFilingStatus("pending");
        when(eventMapper.selectById(5L)).thenReturn(event);
        DeviceOperationFilingRequest request = new DeviceOperationFilingRequest();
        request.setReference("备案申请-001");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.file(5L, request, 9L));

        assertEquals("计划停运审批通过后才能登记备案", error.getMessage());
        verify(eventMapper, never()).updateById(any());
    }

    private DeviceOperationEventRequest plannedRequest(long hours) {
        DeviceOperationEventRequest request = new DeviceOperationEventRequest();
        request.setDeviceId(2L);
        request.setEventType("planned_shutdown");
        request.setReason("年度预防性检修");
        request.setPlannedStart(LocalDateTime.now().plusDays(1));
        request.setPlannedEnd(request.getPlannedStart().plusHours(hours));
        return request;
    }

    private DeviceOperationEventRequest emergencyRequest(String type) {
        DeviceOperationEventRequest request = new DeviceOperationEventRequest();
        request.setDeviceId(2L);
        request.setEventType(type);
        request.setReason("分析仪故障");
        request.setActualStart(LocalDateTime.now().minusHours(1));
        return request;
    }

    private DeviceOperationRecoveryRequest recoveryRequest() {
        DeviceOperationRecoveryRequest request = new DeviceOperationRecoveryRequest();
        request.setQcRecordId(7L);
        return request;
    }

    private DeviceOperationEvent event(String type, LocalDateTime start) {
        DeviceOperationEvent event = new DeviceOperationEvent();
        event.setId(5L);
        event.setStationId(1L);
        event.setDeviceId(2L);
        event.setOperatorId(8L);
        event.setEventType(type);
        event.setStatus("active");
        event.setApprovalStatus("not_required");
        event.setActualStart(start);
        event.setRecoveryResult("pending");
        event.setStationWide(0);
        event.setSupplementalMonitoringStatus("not_required");
        event.setFilingRequired(0);
        event.setFilingStatus("not_required");
        return event;
    }

    private Device device(String mode) {
        Device device = new Device();
        device.setId(2L);
        device.setStationId(1L);
        device.setMonitoringMode(mode);
        return device;
    }

    private QcRecord qc(String plan, String result) {
        QcRecord qc = new QcRecord();
        qc.setId(7L);
        qc.setDeviceId(2L);
        qc.setPlanCode(plan);
        qc.setResult(result);
        qc.setPerformedAt(LocalDateTime.now().minusMinutes(10));
        return qc;
    }
}
