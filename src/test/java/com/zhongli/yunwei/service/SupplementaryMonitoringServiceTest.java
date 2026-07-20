package com.zhongli.yunwei.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhongli.yunwei.dto.SupplementaryMonitoringRequest;
import com.zhongli.yunwei.dto.SupplementaryMonitoringReviewRequest;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceFactor;
import com.zhongli.yunwei.entity.DeviceOperationEvent;
import com.zhongli.yunwei.entity.SupplementaryMonitoringRecord;
import com.zhongli.yunwei.mapper.DeviceFactorMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.DeviceOperationEventMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SupplementaryMonitoringRecordMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.Spy;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SupplementaryMonitoringServiceTest {
    @Mock private SupplementaryMonitoringRecordMapper recordMapper;
    @Mock private DeviceOperationEventMapper eventMapper;
    @Mock private DeviceMapper deviceMapper;
    @Mock private DeviceFactorMapper deviceFactorMapper;
    @Mock private FactorMapper factorMapper;
    @Mock private StationMapper stationMapper;
    @Mock private SysUserMapper userMapper;
    @Mock private FileService fileService;
    @Mock private MultipartFile file;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks private SupplementaryMonitoringService service;

    private DeviceOperationEvent event;

    @BeforeEach
    void setUp() throws IOException {
        MockitoAnnotations.openMocks(this);
        event = new DeviceOperationEvent();
        event.setId(5L);
        event.setStationId(1L);
        event.setTaskId(3L);
        event.setStatus("active");
        event.setActualStart(LocalDateTime.now().minusHours(4));
        event.setSupplementalMonitoringStatus("pending");
        when(eventMapper.selectById(5L)).thenReturn(event);
        when(deviceMapper.selectList(any())).thenReturn(List.of(device(2L), device(3L)));
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of(
                factor(2L, "w01001"), factor(3L, "w01009")));
        when(stationMapper.selectBatchIds(any())).thenReturn(List.of());
        when(userMapper.selectBatchIds(any())).thenReturn(List.of());
        when(file.isEmpty()).thenReturn(false);
        when(file.getOriginalFilename()).thenReturn("manual-report.pdf");
        when(file.getSize()).thenReturn(4096L);
        when(fileService.upload(file)).thenReturn("stored-manual-report.pdf");
    }

    @Test
    void completeCoverageCreatesPendingReviewRecord() throws IOException {
        SupplementaryMonitoringRecord saved = service.create(
                5L, request(List.of(item("w01001"), item("w01009"))), file, 8L);

        assertEquals(2, saved.getExpectedFactorCount());
        assertEquals(2, saved.getCoveredFactorCount());
        assertEquals("complete", saved.getCoverageStatus());
        assertEquals("pending", saved.getReviewStatus());
        assertEquals("stored-manual-report.pdf", saved.getFilePath());
        verify(recordMapper).insert(saved);
    }

    @Test
    void incompleteCoverageIsRetainedButCannotEnterApproval() throws IOException {
        SupplementaryMonitoringRecord saved = service.create(
                5L, request(List.of(item("w01001"))), file, 8L);

        assertEquals("incomplete", saved.getCoverageStatus());
        assertEquals("incomplete", saved.getReviewStatus());
        assertEquals("w01009", saved.getMissingFactorCodes());
    }

    @Test
    void missingStationFactorConfigurationIsRejectedBeforeUpload() throws IOException {
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of());

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.create(5L, request(List.of(item("w01001"))), file, 8L));

        assertEquals("站点未配置启用的地表水监测因子，请先完善设备因子配置", error.getMessage());
        verify(fileService, never()).upload(any());
    }

    @Test
    void sampleBeforeOutageIsRejected() {
        SupplementaryMonitoringRequest request = request(List.of(item("w01001"), item("w01009")));
        request.setSampledAt(event.getActualStart().minusMinutes(1));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.create(5L, request, file, 8L));

        assertEquals("人工采样时间不能早于整站停运开始时间", error.getMessage());
    }

    @Test
    void invalidReportExtensionIsRejected() {
        when(file.getOriginalFilename()).thenReturn("manual-report.exe");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.create(5L, request(List.of(item("w01001"), item("w01009"))), file, 8L));

        assertEquals("人工监测报告仅支持 PDF、JPG、JPEG 或 PNG", error.getMessage());
    }

    @Test
    void supervisorApprovalCompletesEventRequirement() {
        SupplementaryMonitoringRecord record = new SupplementaryMonitoringRecord();
        record.setId(11L);
        record.setOperationEventId(5L);
        record.setStationId(1L);
        record.setReviewStatus("pending");
        record.setCoverageStatus("complete");
        when(recordMapper.selectById(11L)).thenReturn(record);
        SupplementaryMonitoringReviewRequest review = new SupplementaryMonitoringReviewRequest();
        review.setAction("approved");

        SupplementaryMonitoringRecord reviewed = service.review(11L, review, 9L);

        assertEquals("approved", reviewed.getReviewStatus());
        assertEquals(9L, reviewed.getReviewerId());
        assertEquals("completed", event.getSupplementalMonitoringStatus());
        verify(eventMapper).updateById(event);
    }

    private SupplementaryMonitoringRequest request(List<SupplementaryMonitoringRequest.Item> items) {
        SupplementaryMonitoringRequest request = new SupplementaryMonitoringRequest();
        request.setSampledAt(LocalDateTime.now().minusHours(1));
        request.setSamplingLocation("国控断面采样点");
        request.setLaboratory("具备资质的环境监测实验室");
        request.setReportNo("MANUAL-2026-001");
        request.setItems(items);
        return request;
    }

    private SupplementaryMonitoringRequest.Item item(String code) {
        SupplementaryMonitoringRequest.Item item = new SupplementaryMonitoringRequest.Item();
        item.setFactorCode(code);
        item.setResultValue("1.25");
        item.setUnit("mg/L");
        item.setAnalysisMethod("国家标准方法");
        return item;
    }

    private Device device(Long id) {
        Device device = new Device();
        device.setId(id);
        device.setStationId(1L);
        device.setMonitoringMode("surface_water");
        device.setAssetStatus("in_service");
        return device;
    }

    private DeviceFactor factor(Long deviceId, String code) {
        DeviceFactor factor = new DeviceFactor();
        factor.setDeviceId(deviceId);
        factor.setFactorCode(code);
        factor.setEnabled(1);
        return factor;
    }
}
