package com.zhongli.yunwei.service;

import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.entity.MonitoringStandardRule;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.MonitoringStandardRuleMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AirQualityDailyEvaluationServiceTest {

    @Mock
    private DeviceDataRtdMapper rtdMapper;
    @Mock
    private MonitoringStandardRuleMapper standardRuleMapper;
    @Mock
    private AlarmService alarmService;
    @InjectMocks
    private AirQualityDailyEvaluationService service;

    private Device device;
    private LocalDate day;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        device = new Device();
        device.setId(1L);
        device.setMonitoringMode("ambient_air");
        device.setStandardProfile("ambient_air_gb3095_2026_ii_transition");
        day = LocalDate.of(2026, 7, 15);
        when(rtdMapper.selectOne(any())).thenReturn(null);
        when(standardRuleMapper.selectList(any())).thenReturn(List.of(ozoneRule()));
    }

    @Test
    void twentyValidHoursCreateAValidDailyAverage() {
        stubSourceRows(hourlyRows("a21026", 20, 0.0514), List.of());

        service.evaluateCompletedDay(device, day);

        DeviceDataRtd aggregate = captureInsertedAggregate();
        assertEquals("daily_eval", aggregate.getDataType());
        assertEquals("Avg", aggregate.getStatType());
        assertEquals("N", aggregate.getFactorFlag());
        assertEquals(20, aggregate.getSampleCount());
        assertEquals(0.051, aggregate.getFactorValue());
        assertEquals(day.atStartOfDay(), aggregate.getWindowStart());
        assertEquals(day.plusDays(1).atStartOfDay(), aggregate.getWindowEnd());
        verify(alarmService).checkStandardData(any(), any(), any());
    }

    @Test
    void nineteenHoursAreStoredAsAnInvalidStatisticWithoutAlarm() {
        stubSourceRows(hourlyRows("a21026", 19, 0.08), List.of());

        service.evaluateCompletedDay(device, day);

        DeviceDataRtd aggregate = captureInsertedAggregate();
        assertEquals("I", aggregate.getFactorFlag());
        assertEquals(19, aggregate.getSampleCount());
        assertTrue(aggregate.getCalculationBasis().contains("统计无效"));
        verifyNoInteractions(alarmService);
    }

    @Test
    void duplicateHourDoesNotIncreaseDailySampleCount() {
        List<DeviceDataRtd> rows = hourlyRows("a21004", 20, 0.04);
        DeviceDataRtd duplicate = hourlyRow("a21004", day.plusDays(1).atStartOfDay(), 0.99);
        duplicate.setId(1L);
        rows.add(duplicate);
        stubSourceRows(rows, List.of());

        service.evaluateCompletedDay(device, day);

        DeviceDataRtd aggregate = captureInsertedAggregate();
        assertEquals(20, aggregate.getSampleCount());
        assertEquals(0.04, aggregate.getFactorValue());
    }

    @Test
    void fourteenOzoneWindowsCreateAValidDailyMaximum() {
        stubSourceRows(List.of(), rollingOzoneRows(14, 0.15));

        service.evaluateCompletedDay(device, day);

        DeviceDataRtd aggregate = captureInsertedAggregate();
        assertEquals("Max8h", aggregate.getStatType());
        assertEquals("N", aggregate.getFactorFlag());
        assertEquals(14, aggregate.getSampleCount());
        assertEquals(0.15, aggregate.getFactorValue());
        verify(alarmService).checkStandardData(any(), any(), any());
    }

    @Test
    void ozoneMaximumAboveLimitRemainsValidWithFewerThanFourteenWindows() {
        stubSourceRows(List.of(), rollingOzoneRows(13, 0.17));

        service.evaluateCompletedDay(device, day);

        DeviceDataRtd aggregate = captureInsertedAggregate();
        assertEquals("N", aggregate.getFactorFlag());
        assertEquals(13, aggregate.getSampleCount());
        assertTrue(aggregate.getCalculationBasis().contains("已超限，统计仍有效"));
        verify(alarmService).checkStandardData(any(), any(), any());
    }

    @Test
    void ozoneMaximumBelowLimitIsInvalidWithFewerThanFourteenWindows() {
        stubSourceRows(List.of(), rollingOzoneRows(13, 0.15));

        service.evaluateCompletedDay(device, day);

        DeviceDataRtd aggregate = captureInsertedAggregate();
        assertEquals("I", aggregate.getFactorFlag());
        assertTrue(aggregate.getCalculationBasis().contains("统计无效"));
        verifyNoInteractions(alarmService);
    }

    @Test
    void ignoresNonAmbientAirDevices() {
        device.setMonitoringMode("emission_air");
        device.setStandardProfile("emission_air_permit");

        service.evaluateCompletedDay(device, day);

        verifyNoInteractions(rtdMapper, standardRuleMapper, alarmService);
    }

    private DeviceDataRtd captureInsertedAggregate() {
        ArgumentCaptor<DeviceDataRtd> captor = ArgumentCaptor.forClass(DeviceDataRtd.class);
        verify(rtdMapper).insert(captor.capture());
        return captor.getValue();
    }

    private void stubSourceRows(List<DeviceDataRtd> hourlyRows, List<DeviceDataRtd> ozoneRows) {
        doReturn(hourlyRows).doReturn(ozoneRows).when(rtdMapper).selectList(any());
    }

    private List<DeviceDataRtd> hourlyRows(String factorCode, int count, double value) {
        List<DeviceDataRtd> rows = new ArrayList<>();
        LocalDateTime end = day.plusDays(1).atStartOfDay();
        for (int i = 0; i < count; i++) {
            DeviceDataRtd row = hourlyRow(factorCode, end.minusHours(i), value);
            row.setId(100L - i);
            rows.add(row);
        }
        return rows;
    }

    private DeviceDataRtd hourlyRow(String factorCode, LocalDateTime time, double value) {
        DeviceDataRtd row = new DeviceDataRtd();
        row.setDeviceId(device.getId());
        row.setFactorCode(factorCode);
        row.setFactorValue(value);
        row.setFactorFlag("N");
        row.setDataType("hourly");
        row.setStatType("Avg");
        row.setDataTime(time);
        return row;
    }

    private List<DeviceDataRtd> rollingOzoneRows(int count, double value) {
        List<DeviceDataRtd> rows = new ArrayList<>();
        LocalDateTime end = day.plusDays(1).atStartOfDay();
        for (int i = 0; i < count; i++) {
            DeviceDataRtd row = hourlyRow("a21007", end.minusHours(i), value);
            row.setId(200L - i);
            row.setDataType("rolling_8h");
            rows.add(row);
        }
        return rows;
    }

    private MonitoringStandardRule ozoneRule() {
        MonitoringStandardRule rule = new MonitoringStandardRule();
        rule.setProfileCode(device == null ? "ambient_air_gb3095_2026_ii_transition"
                : device.getStandardProfile());
        rule.setFactorCode("a21007");
        rule.setDataType("daily_eval");
        rule.setStatType("Max8h");
        rule.setAlarmType("upper");
        rule.setThreshold(0.16);
        rule.setEffectiveFrom(LocalDate.of(2026, 3, 1));
        rule.setEffectiveTo(LocalDate.of(2030, 12, 31));
        rule.setEnabled(1);
        return rule;
    }
}
