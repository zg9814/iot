package com.zhongli.yunwei.service;

import com.zhongli.yunwei.dto.AirQualityIndexAssessment;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class AirQualityIndexServiceTest {

    @Mock
    private DeviceMapper deviceMapper;
    @Mock
    private DeviceDataRtdMapper rtdMapper;
    @Mock
    private FactorMapper factorMapper;
    @InjectMocks
    private AirQualityIndexService service;

    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        now = LocalDateTime.of(2026, 7, 16, 12, 0);
        Device device = new Device();
        device.setId(1L);
        device.setName("环境空气站");
        device.setMonitoringMode("ambient_air");
        when(deviceMapper.selectById(1L)).thenReturn(device);
        when(factorMapper.selectList(any())).thenReturn(factors());
    }

    @Test
    void realtimeReportUsesRevisedParticleBreakpointsAndCeiling() {
        when(rtdMapper.selectList(any())).thenReturn(realtimeRows(
                0.02, 0.02, 0.5, 0.08, 0.04, 0.061));

        AirQualityIndexAssessment result = service.assessAt(1L, "realtime", now);

        assertTrue(result.getPublishable());
        assertEquals(101, result.getAqi());
        assertEquals("轻度污染", result.getCategory());
        assertEquals(List.of("细颗粒物"), result.getPrimaryPollutants());
        assertEquals(61.0, factor(result, "PM2.5").getConcentration());
        assertEquals("complete", result.getCompletenessStatus());
    }

    @Test
    void legacyAirTypeWithoutMonitoringModeIsSupported() {
        Device legacyDevice = new Device();
        legacyDevice.setId(2L);
        legacyDevice.setName("旧版环境空气站");
        legacyDevice.setType("air");
        when(deviceMapper.selectById(2L)).thenReturn(legacyDevice);
        when(rtdMapper.selectList(any())).thenReturn(realtimeRows(
                0.02, 0.02, 0.5, 0.08, 0.04, 0.03));

        AirQualityIndexAssessment result = service.assessAt(2L, "realtime", now);

        assertTrue(result.getPublishable());
        assertEquals(2L, result.getDeviceId());
    }

    @Test
    void incompleteReportAtOrBelowOneHundredIsMarkedNa() {
        List<DeviceDataRtd> rows = realtimeRows(0.02, 0.02, 0.5, 0.08, 0.04, 0.03);
        rows.removeIf(row -> "a21004".equals(row.getFactorCode()));
        when(rtdMapper.selectList(any())).thenReturn(rows);

        AirQualityIndexAssessment result = service.assessAt(1L, "realtime", now);

        assertFalse(result.getPublishable());
        assertNull(result.getAqi());
        assertEquals("insufficient", result.getCompletenessStatus());
        assertTrue(result.getMissingFactors().contains("二氧化氮"));
    }

    @Test
    void incompleteReportAboveOneHundredCanStillBePublished() {
        List<DeviceDataRtd> rows = realtimeRows(0.02, 0.02, 0.5, 0.08, 0.251, 0.03);
        rows.removeIf(row -> "a21004".equals(row.getFactorCode()));
        when(rtdMapper.selectList(any())).thenReturn(rows);

        AirQualityIndexAssessment result = service.assessAt(1L, "realtime", now);

        assertTrue(result.getPublishable());
        assertEquals(151, result.getAqi());
        assertEquals("partial_publish", result.getCompletenessStatus());
        assertEquals(List.of("可吸入颗粒物"), result.getPrimaryPollutants());
    }

    @Test
    void dailyReportUsesDailyGasAndOzoneEightHourBreakpoints() {
        when(rtdMapper.selectList(any())).thenReturn(List.of(
                dailyRow("a21026", 0.151, "Avg"),
                dailyRow("a21004", 0.04, "Avg"),
                dailyRow("a21005", 2.0, "Avg"),
                dailyRow("a21007", 0.161, "Max8h"),
                dailyRow("a34002", 0.05, "Avg"),
                dailyRow("a34004", 0.035, "Avg")));

        AirQualityIndexAssessment result = service.assessAt(1L, "daily", now);

        assertTrue(result.getPublishable());
        assertEquals(101, result.getAqi());
        assertEquals(101, factor(result, "SO2").getIaqi());
        assertEquals(101, factor(result, "O3").getIaqi());
        assertTrue(result.getPrimaryPollutants().containsAll(List.of("二氧化硫", "臭氧")));
    }

    @Test
    void invalidAndStaleRowsDoNotParticipate() {
        List<DeviceDataRtd> rows = realtimeRows(0.02, 0.02, 0.5, 0.08, 0.04, 0.03);
        rows.stream().filter(row -> "a21026".equals(row.getFactorCode()))
                .forEach(row -> row.setFactorFlag("D"));
        rows.stream().filter(row -> "a21004".equals(row.getFactorCode()))
                .forEach(row -> row.setDataTime(now.minusMinutes(91)));
        when(rtdMapper.selectList(any())).thenReturn(rows);

        AirQualityIndexAssessment result = service.assessAt(1L, "realtime", now);

        assertEquals("invalid", factor(result, "SO2").getDataStatus());
        assertEquals("stale", factor(result, "NO2").getDataStatus());
        assertFalse(result.getPublishable());
    }

    @Test
    void manualInvalidationOverridesNormalDeviceFlag() {
        List<DeviceDataRtd> rows = realtimeRows(0.02, 0.02, 0.5, 0.08, 0.04, 0.03);
        rows.stream().filter(row -> "a21026".equals(row.getFactorCode()))
                .forEach(row -> row.setReviewStatus("invalid"));
        when(rtdMapper.selectList(any())).thenReturn(rows);

        AirQualityIndexAssessment result = service.assessAt(1L, "realtime", now);

        assertEquals("invalid", factor(result, "SO2").getDataStatus());
        assertFalse(result.getPublishable());
    }

    @Test
    void controlledZeroCorrectionUsesReviewedValue() {
        List<DeviceDataRtd> rows = realtimeRows(-0.001, 0.02, 0.5, 0.08, 0.04, 0.03);
        rows.stream().filter(row -> "a21026".equals(row.getFactorCode())).forEach(row -> {
            row.setReviewStatus("corrected");
            row.setReviewedValue(0.003);
        });
        when(rtdMapper.selectList(any())).thenReturn(rows);

        AirQualityIndexAssessment result = service.assessAt(1L, "realtime", now);

        assertEquals("valid", factor(result, "SO2").getDataStatus());
        assertEquals(3.0, factor(result, "SO2").getConcentration());
    }

    @Test
    void microgramSourceValuesAreNotConvertedAgain() {
        List<Factor> metadata = factors();
        metadata.stream().filter(factor -> "a34004".equals(factor.getCode()))
                .forEach(factor -> factor.setUnit("ug/m3"));
        when(factorMapper.selectList(any())).thenReturn(metadata);
        List<DeviceDataRtd> rows = realtimeRows(0.02, 0.02, 0.5, 0.08, 0.04, 61);
        when(rtdMapper.selectList(any())).thenReturn(rows);

        AirQualityIndexAssessment result = service.assessAt(1L, "realtime", now);

        assertEquals(61.0, factor(result, "PM2.5").getConcentration());
        assertEquals(101, factor(result, "PM2.5").getIaqi());
    }

    private AirQualityIndexAssessment.FactorIndex factor(AirQualityIndexAssessment result, String name) {
        return result.getFactors().stream()
                .filter(item -> name.equals(item.getFactorName()) || name.equals(factorKey(item.getFactorCode())))
                .findFirst().orElseThrow();
    }

    private String factorKey(String code) {
        return switch (code) {
            case "a21026" -> "SO2";
            case "a21004" -> "NO2";
            case "a21005" -> "CO";
            case "a21007", "a05024" -> "O3";
            case "a34002" -> "PM10";
            case "a34004" -> "PM2.5";
            default -> code;
        };
    }

    private List<DeviceDataRtd> realtimeRows(double so2, double no2, double co,
                                             double ozone, double pm10, double pm25) {
        return new ArrayList<>(List.of(
                realtimeRow("a21026", so2), realtimeRow("a21004", no2),
                realtimeRow("a21005", co), realtimeRow("a21007", ozone),
                realtimeRow("a34002", pm10), realtimeRow("a34004", pm25)));
    }

    private DeviceDataRtd realtimeRow(String code, double value) {
        DeviceDataRtd row = baseRow(code, value);
        row.setDataType("hourly");
        row.setStatType("Avg");
        row.setDataTime(now.minusMinutes(30));
        return row;
    }

    private DeviceDataRtd dailyRow(String code, double value, String statType) {
        DeviceDataRtd row = baseRow(code, value);
        row.setDataType(AirQualityDailyEvaluationService.DAILY_EVALUATION);
        row.setStatType(statType);
        row.setDataTime(now.toLocalDate().atTime(23, 59, 59));
        return row;
    }

    private DeviceDataRtd baseRow(String code, double value) {
        DeviceDataRtd row = new DeviceDataRtd();
        row.setDeviceId(1L);
        row.setFactorCode(code);
        row.setFactorValue(value);
        row.setFactorFlag("N");
        return row;
    }

    private List<Factor> factors() {
        return List.of(
                factor("a21026", "二氧化硫", "mg/m3"),
                factor("a21004", "二氧化氮", "mg/m3"),
                factor("a21005", "一氧化碳", "mg/m3"),
                factor("a21007", "臭氧", "mg/m3"),
                factor("a34002", "可吸入颗粒物", "mg/m3"),
                factor("a34004", "细颗粒物", "mg/m3"));
    }

    private Factor factor(String code, String name, String unit) {
        Factor factor = new Factor();
        factor.setCode(code);
        factor.setName(name);
        factor.setUnit(unit);
        return factor;
    }
}
