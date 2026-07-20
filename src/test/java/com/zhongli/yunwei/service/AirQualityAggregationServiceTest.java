package com.zhongli.yunwei.service;

import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AirQualityAggregationServiceTest {

    @Mock
    private DeviceDataRtdMapper rtdMapper;
    @Mock
    private AlarmService alarmService;
    @Mock
    private AirQualityDailyEvaluationService dailyEvaluationService;
    @InjectMocks
    private AirQualityAggregationService service;

    private Device device;
    private LocalDateTime endpoint;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        device = new Device();
        device.setId(1L);
        device.setMonitoringMode("ambient_air");
        device.setStandardProfile("ambient_air_gb3095_2026_ii_transition");
        endpoint = LocalDateTime.of(2026, 7, 16, 12, 0);
        when(rtdMapper.selectOne(any())).thenReturn(null);
    }

    @Test
    void storesTraceableRollingAverageWithSixValidHours() {
        when(rtdMapper.selectList(any())).thenReturn(hourlyRows(6, 0.17, "N"));

        service.processHourlyData(device, endpoint, incomingOzone("N"));

        ArgumentCaptor<DeviceDataRtd> captor = ArgumentCaptor.forClass(DeviceDataRtd.class);
        verify(rtdMapper).insert(captor.capture());
        DeviceDataRtd aggregate = captor.getValue();
        assertNull(aggregate.getDataId());
        assertEquals("rolling_8h", aggregate.getDataType());
        assertEquals("Avg", aggregate.getStatType());
        assertEquals(0.17, aggregate.getFactorValue());
        assertEquals(6, aggregate.getSampleCount());
        assertEquals(endpoint.minusHours(7), aggregate.getWindowStart());
        assertEquals(endpoint, aggregate.getWindowEnd());
        assertTrue(aggregate.getCalculationBasis().contains("HJ 663-2026"));
        verify(alarmService).checkStandardData(any(), any(), any());
    }

    @Test
    void doesNotCalculateWhenFewerThanSixHoursAreValid() {
        List<DeviceDataRtd> rows = hourlyRows(6, 0.17, "N");
        rows.get(0).setFactorFlag("D");
        when(rtdMapper.selectList(any())).thenReturn(rows.subList(0, 6));

        service.processHourlyData(device, endpoint, incomingOzone("N"));

        verify(rtdMapper, never()).insert(any());
        verifyNoInteractions(alarmService);
    }

    @Test
    void duplicateRowsInOneHourCountOnlyLatestValidValue() {
        List<DeviceDataRtd> rows = new ArrayList<>(hourlyRows(6, 0.15, "N"));
        DeviceDataRtd olderDuplicate = row(endpoint, 0.99, "N");
        olderDuplicate.setId(1L);
        rows.add(olderDuplicate);
        when(rtdMapper.selectList(any())).thenReturn(rows);

        service.processHourlyData(device, endpoint, incomingOzone("N"));

        ArgumentCaptor<DeviceDataRtd> captor = ArgumentCaptor.forClass(DeviceDataRtd.class);
        verify(rtdMapper).insert(captor.capture());
        assertEquals(6, captor.getValue().getSampleCount());
        assertEquals(0.15, captor.getValue().getFactorValue());
    }

    @Test
    void roundsOzoneToWholeMicrogramsBeforeEvaluation() {
        when(rtdMapper.selectList(any())).thenReturn(hourlyRows(8, 0.1604, "N"));

        service.processHourlyData(device, endpoint, incomingOzone("N"));

        ArgumentCaptor<AlarmService.AlarmData> captor = ArgumentCaptor.forClass(AlarmService.AlarmData.class);
        verify(alarmService).checkStandardData(any(), captor.capture(), any());
        assertEquals(0.16, captor.getValue().value());
    }

    @Test
    void earlyMorningDoesNotCreateOzoneWindowButFinalizesPreviousDay() {
        service.processHourlyData(device, endpoint.withHour(7), incomingOzone("N"));

        verifyNoInteractions(rtdMapper, alarmService);
        verify(dailyEvaluationService).evaluateCompletedDay(
                device, endpoint.toLocalDate().minusDays(1));
    }

    @Test
    void ignoresEmissionAirDevices() {
        device.setMonitoringMode("emission_air");
        device.setStandardProfile("emission_air_permit");

        service.processHourlyData(device, endpoint, incomingOzone("N"));

        verifyNoInteractions(rtdMapper, alarmService);
    }

    @Test
    void midnightHourlyPacketFinalizesThePreviousNaturalDay() {
        List<AlarmService.AlarmData> sulfurDioxide = List.of(new AlarmService.AlarmData(
                "a21026", 0.02, "N", "hourly", "Avg"));

        service.processHourlyData(device, endpoint.withHour(0), sulfurDioxide);

        verify(dailyEvaluationService).evaluateCompletedDay(
                device, endpoint.toLocalDate().minusDays(1));
    }

    private List<AlarmService.AlarmData> incomingOzone(String flag) {
        return List.of(new AlarmService.AlarmData("a21007", 0.17, flag, "hourly", "Avg"));
    }

    private List<DeviceDataRtd> hourlyRows(int count, double value, String flag) {
        List<DeviceDataRtd> rows = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            DeviceDataRtd row = row(endpoint.minusHours(i), value, flag);
            row.setId(100L - i);
            rows.add(row);
        }
        return rows;
    }

    private DeviceDataRtd row(LocalDateTime time, double value, String flag) {
        DeviceDataRtd row = new DeviceDataRtd();
        row.setDeviceId(device.getId());
        row.setFactorCode("a21007");
        row.setFactorValue(value);
        row.setFactorFlag(flag);
        row.setDataType("hourly");
        row.setStatType("Avg");
        row.setDataTime(time);
        return row;
    }
}
