package com.zhongli.yunwei.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhongli.yunwei.dto.QcMeasurementPoint;
import com.zhongli.yunwei.dto.QcPlan;
import com.zhongli.yunwei.dto.QcRecordRequest;
import com.zhongli.yunwei.dto.Hj212QcMeasurement;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceFactor;
import com.zhongli.yunwei.entity.QcRecord;
import com.zhongli.yunwei.mapper.DeviceFactorMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import com.zhongli.yunwei.mapper.QcRecordMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.Spy;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QcServiceTest {
    @Mock private QcRecordMapper recordMapper;
    @Mock private DeviceMapper deviceMapper;
    @Mock private DeviceFactorMapper deviceFactorMapper;
    @Mock private FactorMapper factorMapper;
    @Mock private StationMapper stationMapper;
    @Mock private SysUserMapper userMapper;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private QcService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(deviceMapper.selectBatchIds(any())).thenReturn(List.of());
        when(userMapper.selectBatchIds(any())).thenReturn(List.of());
        when(factorMapper.selectList(any())).thenReturn(List.of());
        when(deviceFactorMapper.selectCount(any())).thenReturn(1L);
    }

    @Test
    void waterLowStandardUsesFactorSpecificAbsoluteLimit() {
        Device device = waterDevice();
        when(deviceMapper.selectById(1L)).thenReturn(device);
        QcRecordRequest request = request("water_low_standard", "w21003", 0.5, 0.65);

        QcRecord record = service.create(request, 8L);

        assertEquals(0.15, record.getCalculatedValue(), 0.000001);
        assertEquals(0.2, record.getAcceptanceUpper());
        assertEquals("pass", record.getResult());
        assertEquals("HJ 915.3-2024", record.getStandardCode());
        verify(recordMapper).insert(record);
    }

    @Test
    void failedStandardCheckRemainsExplicitFailure() {
        Device device = waterDevice();
        when(deviceMapper.selectById(1L)).thenReturn(device);
        QcRecordRequest request = request("water_high_standard", "w21011", 1.0, 1.08);

        QcRecord record = service.create(request, 8L);

        assertEquals(8.0, record.getCalculatedValue(), 0.000001);
        assertEquals(5.0, record.getAcceptanceUpper());
        assertEquals("fail", record.getResult());
    }

    @Test
    void multipointLinearityCalculatesCorrelationFromFourPoints() {
        Device device = waterDevice();
        when(deviceMapper.selectById(1L)).thenReturn(device);
        QcRecordRequest request = request("water_multipoint_linearity", "w01019", null, null);
        request.setPoints(List.of(point("零点", 0, 0.01), point("低点", 1, 1.01),
                point("中点", 2, 2.02), point("高点", 4, 3.99)));

        QcRecord record = service.create(request, 8L);

        assertNotNull(record.getMeasurementData());
        assertEquals("r", record.getMetricUnit());
        assertEquals("pass", record.getResult());
        assertEquals(0.98, record.getAcceptanceLower());
    }

    @Test
    void multipointFailsWhenPointErrorsExceedLimitEvenWithPerfectCorrelation() {
        Device device = waterDevice();
        when(deviceMapper.selectById(1L)).thenReturn(device);
        QcRecordRequest request = request("water_multipoint_linearity", "w01019", null, null);
        request.setPoints(List.of(point("零点", 0, 0), point("低点", 1, 1.5),
                point("中点", 2, 3), point("高点", 4, 6)));

        QcRecord record = service.create(request, 8L);

        assertEquals(1.0, record.getCalculatedValue(), 0.000001);
        assertEquals("fail", record.getResult());
    }

    @Test
    void dailyStandardCheckCalculatesDriftAgainstPreviousDay() {
        Device device = waterDevice();
        when(deviceMapper.selectById(1L)).thenReturn(device);
        QcRecord previous = new QcRecord();
        previous.setMeasuredValue(0.5);
        when(recordMapper.selectOne(any())).thenReturn(previous);
        QcRecordRequest request = request("water_high_standard", "w21003", 0.6, 0.66);
        request.setCheckUpperLimit(2.0);
        request.setAcceptanceUpper(15.0);

        QcRecord record = service.create(request, 8L);

        assertEquals(8.0, record.getDriftValue(), 0.000001);
        assertEquals("fail", record.getDriftResult());
        assertEquals("fail", record.getResult());
    }

    @Test
    void airZeroSpanFrequencyReflectsAutomaticQcCapability() {
        Device device = new Device();
        device.setId(2L);
        device.setType("air");
        device.setMonitoringMode("ambient_air");
        device.setAutoQcEnabled(false);
        when(deviceMapper.selectById(2L)).thenReturn(device);
        DeviceFactor configured = new DeviceFactor();
        configured.setDeviceId(2L);
        configured.setFactorCode("a21026");
        configured.setEnabled(1);
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of(configured));

        QcPlan manual = service.plans(2L, null).stream()
                .filter(plan -> "air_gas_zero".equals(plan.getCode())).findFirst().orElseThrow();
        assertEquals(168, manual.getFrequencyHours());

        device.setAutoQcEnabled(true);
        QcPlan automatic = service.plans(2L, null).stream()
                .filter(plan -> "air_gas_zero".equals(plan.getCode())).findFirst().orElseThrow();
        assertEquals(24, automatic.getFrequencyHours());
    }

    @Test
    void latestFailedRecordIsKeptInDueAlerts() {
        Device device = waterDevice();
        DeviceFactor factor = new DeviceFactor();
        factor.setDeviceId(1L);
        factor.setFactorCode("w21003");
        factor.setEnabled(1);
        QcRecord failed = new QcRecord();
        failed.setDeviceId(1L);
        failed.setPlanCode("water_high_standard");
        failed.setFactorCode("w21003");
        failed.setResult("fail");
        failed.setPerformedAt(java.time.LocalDateTime.now());
        when(deviceMapper.selectList(null)).thenReturn(List.of(device));
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of(factor));
        when(recordMapper.selectLatestForDue(any())).thenReturn(List.of(failed));
        when(factorMapper.selectList(null)).thenReturn(List.of());

        Map<String, Object> due = service.due(7, false);

        assertEquals(1L, due.get("failed"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) due.get("items");
        assertEquals("failed", items.get(0).get("status"));
    }

    @Test
    void hj212CalibrationCreatesTraceableWaterQcRecord() {
        Device device = waterDevice();
        device.setStationId(9L);

        int inserted = service.ingestHj212(device, 100L, "20260716120000123",
                java.time.LocalDateTime.of(2026, 7, 16, 12, 0), 1,
                List.of(new Hj212QcMeasurement("w21003", 1.0, 1.1, 0)));

        assertEquals(1, inserted);
        ArgumentCaptor<QcRecord> captor = ArgumentCaptor.forClass(QcRecord.class);
        verify(recordMapper).insert(captor.capture());
        QcRecord record = captor.getValue();
        assertEquals("water_high_standard", record.getPlanCode());
        assertEquals("HJ 915.3-2024", record.getStandardCode());
        assertEquals(10.0, record.getCalculatedValue(), 0.000001);
        assertEquals("%", record.getMetricUnit());
        assertEquals("fail", record.getResult());
        assertEquals("hj212", record.getRecordSource());
        assertEquals(100L, record.getSourceDataId());
        assertEquals("20260716120000123", record.getSourceQn());
        assertEquals(1, record.getCalibrationType());
    }

    @Test
    void hj212RetransmissionDoesNotCreateDuplicateQcRecord() {
        when(recordMapper.selectCount(any())).thenReturn(1L);

        int inserted = service.ingestHj212(waterDevice(), 101L, "20260716120000123",
                java.time.LocalDateTime.of(2026, 7, 16, 12, 0), 1,
                List.of(new Hj212QcMeasurement("w21003", 1.0, 1.1, 1)));

        assertEquals(0, inserted);
        verify(recordMapper, never()).insert(any());
    }

    private Device waterDevice() {
        Device device = new Device();
        device.setId(1L);
        device.setType("water");
        device.setMonitoringMode("surface_water");
        device.setStandardProfile("surface_water_river_iii");
        return device;
    }

    private QcRecordRequest request(String plan, String factor, Double expected, Double measured) {
        QcRecordRequest request = new QcRecordRequest();
        request.setDeviceId(1L);
        request.setPlanCode(plan);
        request.setFactorCode(factor);
        request.setExpectedValue(expected);
        request.setMeasuredValue(measured);
        if (plan.equals("water_low_standard") || plan.equals("water_high_standard")) {
            request.setCheckUpperLimit(2.0);
        }
        return request;
    }

    private QcMeasurementPoint point(String label, double expected, double measured) {
        QcMeasurementPoint point = new QcMeasurementPoint();
        point.setLabel(label);
        point.setExpectedValue(expected);
        point.setMeasuredValue(measured);
        return point;
    }
}
