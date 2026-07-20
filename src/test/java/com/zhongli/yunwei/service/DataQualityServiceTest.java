package com.zhongli.yunwei.service;

import com.zhongli.yunwei.dto.DataQualitySummary;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.entity.DeviceFactor;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.DeviceFactorMapper;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class DataQualityServiceTest {
    @Mock
    private DeviceMapper deviceMapper;
    @Mock
    private DeviceDataRtdMapper rtdMapper;
    @Mock
    private DeviceFactorMapper deviceFactorMapper;
    @Mock
    private FactorMapper factorMapper;

    @InjectMocks
    private DataQualityService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        Device device = new Device();
        device.setId(1L);
        device.setName("quality-device");
        when(deviceMapper.selectById(1L)).thenReturn(device);
        when(factorMapper.selectList(any())).thenReturn(List.of(
                factor("a21026", "SO2"), factor("a21004", "NO2"),
                factor("w01001", "pH"), factor("w21003", "氨氮")));
    }

    @Test
    void hourlySummaryCalculatesTimeCompletenessCoverageAndValiditySeparately() {
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of(
                deviceFactor("a21026"), deviceFactor("a21004")));
        LocalDateTime now = LocalDateTime.now();
        when(rtdMapper.selectList(any())).thenReturn(List.of(
                row("a21026", "N", "hourly", "Avg", now.minusMinutes(90)),
                row("a21004", "D", "hourly", "Avg", now.minusMinutes(90)),
                row("a21026", "N", "hourly", "Avg", now.minusMinutes(30))));

        DataQualitySummary result = service.summarize(1L, "hourly", 2);

        assertEquals(2, result.getExpectedBuckets());
        assertEquals(2, result.getReceivedBuckets());
        assertEquals(100.0, result.getCompletenessRate());
        assertEquals(75.0, result.getFactorCoverageRate());
        assertEquals(3L, result.getTotalValues());
        assertEquals(2L, result.getValidValues());
        assertEquals(66.67, result.getValidityRate());
        assertEquals(1L, result.getFlagCounts().get("D"));
        assertEquals("critical", result.getOverallStatus());
    }

    @Test
    void realtimeSummaryHasNoArtificialCompletenessAndIgnoresMinMaxStatistics() {
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of(deviceFactor("a21026")));
        LocalDateTime now = LocalDateTime.now();
        when(rtdMapper.selectList(any())).thenReturn(List.of(
                row("a21026", "N", "realtime", "Rtd", now.minusMinutes(1)),
                row("a21026", "N", "realtime", "Min", now.minusMinutes(1)),
                row("a21026", "N", "realtime", "Max", now.minusMinutes(1))));

        DataQualitySummary result = service.summarize(1L, "realtime", 24);

        assertNull(result.getExpectedBuckets());
        assertNull(result.getCompletenessRate());
        assertNull(result.getFactorCoverageRate());
        assertEquals(1L, result.getTotalValues());
        assertEquals(100.0, result.getValidityRate());
        assertEquals("good", result.getOverallStatus());
    }

    @Test
    void latestSummaryFallsBackToObservedFiveMinuteCadence() {
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of(deviceFactor("a21026")));
        LocalDateTime now = LocalDateTime.now().minusMinutes(1);
        List<DeviceDataRtd> rows = new ArrayList<>();
        for (int index = 0; index < 12; index++) {
            rows.add(row("a21026", "N", "minutely", "Avg", now.minusMinutes(index * 5L)));
        }
        when(rtdMapper.selectList(any())).thenReturn(List.of(), rows);

        DataQualitySummary result = service.summarize(1L, "realtime", 1);

        assertEquals("minutely", result.getDataType());
        assertEquals(12, result.getExpectedBuckets());
        assertEquals(12, result.getReceivedBuckets());
        assertEquals(100.0, result.getCompletenessRate());
        assertEquals(5, factorQuality(result, "a21026").getExpectedIntervalMinutes());
        assertEquals("good", result.getOverallStatus());
    }

    @Test
    void manualInvalidReviewIsReflectedInValidityAndReviewCounts() {
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of(deviceFactor("a21026")));
        DeviceDataRtd row = row("a21026", "N", "hourly", "Avg", LocalDateTime.now().minusMinutes(10));
        row.setReviewStatus("invalid");
        when(rtdMapper.selectList(any())).thenReturn(List.of(row));

        DataQualitySummary result = service.summarize(1L, "hourly", 1);

        assertEquals(0L, result.getValidValues());
        assertEquals(0.0, result.getValidityRate());
        assertEquals(1L, result.getReviewStatusCounts().get("invalid"));
    }

    @Test
    void surfaceWaterSummaryUsesMixedHourlyAndFourHourlyCadences() {
        Device device = surfaceWaterDevice();
        when(deviceMapper.selectById(1L)).thenReturn(device);
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of(
                deviceFactor("w01001"), deviceFactor("w21003")));

        LocalDateTime now = LocalDateTime.now().minusMinutes(1);
        List<DeviceDataRtd> rows = new ArrayList<>();
        for (int hour = 0; hour < 24; hour++) {
            rows.add(row("w01001", "N", "hourly", "Avg", now.minusHours(hour)));
        }
        for (int hour = 0; hour < 24; hour += 4) {
            rows.add(row("w21003", "N", "hourly", "Avg", now.minusHours(hour)));
        }
        when(rtdMapper.selectList(any())).thenReturn(rows);

        DataQualitySummary result = service.summarize(1L, "hourly", 24);

        assertEquals(24, result.getExpectedBuckets());
        assertEquals(24, result.getReceivedBuckets());
        assertEquals(100.0, result.getCompletenessRate());
        assertEquals(100.0, result.getFactorCoverageRate());
        assertEquals("HJ 915.3-2024 3.2.1.1：常规五参数1小时，其他监测项目4小时",
                result.getQualityBasis());

        DataQualitySummary.FactorQuality ph = factorQuality(result, "w01001");
        assertEquals(24, ph.getExpectedBuckets());
        assertEquals(60, ph.getExpectedIntervalMinutes());
        assertEquals(100.0, ph.getCompletenessRate());

        DataQualitySummary.FactorQuality ammonia = factorQuality(result, "w21003");
        assertEquals(6, ammonia.getExpectedBuckets());
        assertEquals(240, ammonia.getExpectedIntervalMinutes());
        assertEquals(100.0, ammonia.getCompletenessRate());
        assertEquals("good", result.getOverallStatus());
    }

    @Test
    void surfaceWaterAnalyzerOnlyUsesFourHourlySummaryCadence() {
        Device device = surfaceWaterDevice();
        when(deviceMapper.selectById(1L)).thenReturn(device);
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of(deviceFactor("w21003")));

        LocalDateTime now = LocalDateTime.now().minusMinutes(1);
        List<DeviceDataRtd> rows = new ArrayList<>();
        for (int hour = 0; hour < 24; hour += 4) {
            rows.add(row("w21003", "N", "hourly", "Avg", now.minusHours(hour)));
        }
        when(rtdMapper.selectList(any())).thenReturn(rows);

        DataQualitySummary result = service.summarize(1L, "hourly", 24);

        assertEquals(6, result.getExpectedBuckets());
        assertEquals(6, result.getReceivedBuckets());
        assertEquals(100.0, result.getCompletenessRate());
        assertEquals(100.0, result.getFactorCoverageRate());
        DataQualitySummary.FactorQuality ammonia = factorQuality(result, "w21003");
        assertEquals(240, ammonia.getExpectedIntervalMinutes());
        assertEquals("normal", ammonia.getFreshnessStatus());
        assertEquals("good", result.getOverallStatus());
    }

    private DeviceDataRtd row(String code, String flag, String dataType,
                              String statType, LocalDateTime time) {
        DeviceDataRtd row = new DeviceDataRtd();
        row.setDeviceId(1L);
        row.setFactorCode(code);
        row.setFactorValue(1.0);
        row.setFactorFlag(flag);
        row.setDataType(dataType);
        row.setStatType(statType);
        row.setDataTime(time);
        return row;
    }

    private DeviceFactor deviceFactor(String code) {
        DeviceFactor factor = new DeviceFactor();
        factor.setDeviceId(1L);
        factor.setFactorCode(code);
        factor.setEnabled(1);
        return factor;
    }

    private Factor factor(String code, String name) {
        Factor factor = new Factor();
        factor.setCode(code);
        factor.setName(name);
        return factor;
    }

    private Device surfaceWaterDevice() {
        Device device = new Device();
        device.setId(1L);
        device.setName("surface-water-device");
        device.setType("water");
        device.setMonitoringMode("surface_water");
        return device;
    }

    private DataQualitySummary.FactorQuality factorQuality(DataQualitySummary summary, String code) {
        return summary.getFactors().stream()
                .filter(item -> code.equals(item.getFactorCode()))
                .findFirst()
                .orElseThrow();
    }
}
