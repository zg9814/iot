package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.zhongli.yunwei.dto.BackupVerificationRequest;
import com.zhongli.yunwei.dto.DataBackupRequest;
import com.zhongli.yunwei.entity.DataBackupRecord;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.mapper.DataBackupRecordMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DataBackupServiceTest {
    @Mock private DataBackupRecordMapper backupMapper;
    @Mock private StationMapper stationMapper;
    @Mock private DeviceMapper deviceMapper;
    @Mock private SysUserMapper userMapper;
    @InjectMocks private DataBackupService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        Station station = new Station();
        station.setId(1L);
        station.setName("空气站一");
        when(stationMapper.selectById(1L)).thenReturn(station);
        when(stationMapper.selectBatchIds(any())).thenReturn(List.of(station));
        when(userMapper.selectBatchIds(any())).thenReturn(List.of());
    }

    @Test
    void successfulBackupStoresTraceableEvidenceAndStartsPendingVerification() {
        DataBackupRecord saved = service.create(successfulRequest(), 8L);

        assertEquals("SHA-256", saved.getChecksumAlgorithm());
        assertEquals(64, saved.getChecksumValue().length());
        assertEquals("pending", saved.getVerificationStatus());
        assertEquals(8L, saved.getOperatorId());
        verify(backupMapper).insert(saved);
    }

    @Test
    void successfulBackupRejectsMalformedChecksum() {
        DataBackupRequest request = successfulRequest();
        request.setChecksumValue("1234");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.create(request, 8L));

        assertEquals("SHA-256 校验值格式不正确", error.getMessage());
        verify(backupMapper, never()).insert(any());
    }

    @Test
    void failedBackupRequiresFailureReasonAndDoesNotRequireRestoreVerification() {
        DataBackupRequest request = successfulRequest();
        request.setStatus("failed");
        request.setBackupSetName(null);
        request.setStorageLocation(null);
        request.setFileSizeBytes(null);
        request.setChecksumAlgorithm(null);
        request.setChecksumValue(null);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.create(request, 8L));
        assertEquals("备份失败时必须填写失败原因", error.getMessage());

        request.setFailureReason("对象存储不可用");
        DataBackupRecord saved = service.create(request, 8L);
        assertEquals("not_applicable", saved.getVerificationStatus());
    }

    @Test
    void restoreFailureRequiresReasonAndSuccessfulVerificationIsFinal() {
        DataBackupRecord record = record(5L, "success", "pending");
        when(backupMapper.selectById(5L)).thenReturn(record);
        BackupVerificationRequest request = new BackupVerificationRequest();
        request.setMethod("sample_restore");
        request.setResult("fail");
        request.setRestoredItemCount(10L);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.verify(5L, request, 9L));
        assertEquals("恢复验证未通过时必须填写原因", error.getMessage());

        request.setResult("pass");
        DataBackupRecord verified = service.verify(5L, request, 9L);
        assertEquals("pass", verified.getVerificationStatus());
        assertEquals(9L, verified.getVerifierId());
        assertNotNull(verified.getVerifiedAt());
        verify(backupMapper).updateById(record);

        IllegalArgumentException repeated = assertThrows(IllegalArgumentException.class,
                () -> service.verify(5L, request, 9L));
        assertEquals("该备份已通过恢复验证", repeated.getMessage());
    }

    @Test
    void previousQuarterHandlesYearBoundary() {
        DataBackupService.Quarter quarter = service.previousQuarter(LocalDate.of(2026, 1, 12));

        assertEquals(LocalDate.of(2025, 10, 1), quarter.start());
        assertEquals(LocalDate.of(2025, 12, 31), quarter.end());
        assertEquals("2025Q4", quarter.label());
    }

    @Test
    void quarterlyAlertCountsUniqueAmbientAirStationsOnly() {
        Device airOne = device(1L, 1L, "ambient_air");
        Device duplicateAtSameStation = device(2L, 1L, "ambient_air");
        Device airTwo = device(3L, 2L, "ambient_air");
        when(deviceMapper.selectList(any())).thenReturn(List.of(airOne, duplicateAtSameStation, airTwo));
        DataBackupRecord covered = record(6L, "success", "pass");
        covered.setStationId(1L);
        when(backupMapper.selectList(any())).thenReturn(List.of(covered));
        when(backupMapper.selectCount(any())).thenReturn(0L);

        Map<String, Long> summary = service.summary();

        assertEquals(1L, summary.get("overdueAirStationBackups"));
        assertEquals(1L, summary.get("backupAlerts"));
    }

    private DataBackupRequest successfulRequest() {
        LocalDateTime now = LocalDateTime.now().minusMinutes(1);
        DataBackupRequest request = new DataBackupRequest();
        request.setStationId(1L);
        request.setBackupType("full");
        request.setPeriodStart(LocalDate.now().minusMonths(3));
        request.setPeriodEnd(LocalDate.now().minusDays(1));
        request.setBackupSetName("air-station-2026Q2");
        request.setStorageLocation("NAS-01/air/2026Q2");
        request.setFileSizeBytes(1024L);
        request.setChecksumAlgorithm("sha-256");
        request.setChecksumValue("A".repeat(64));
        request.setStartedAt(now.minusMinutes(5));
        request.setCompletedAt(now);
        request.setStatus("success");
        return request;
    }

    private DataBackupRecord record(Long id, String status, String verificationStatus) {
        DataBackupRecord record = new DataBackupRecord();
        record.setId(id);
        record.setStationId(1L);
        record.setStatus(status);
        record.setVerificationStatus(verificationStatus);
        record.setPeriodStart(LocalDate.now().minusMonths(3));
        return record;
    }

    private Device device(Long id, Long stationId, String monitoringMode) {
        Device device = new Device();
        device.setId(id);
        device.setStationId(stationId);
        device.setMonitoringMode(monitoringMode);
        device.setAssetStatus("in_service");
        return device;
    }
}
