package com.zhongli.yunwei.service;

import com.zhongli.yunwei.entity.AlarmRecord;
import com.zhongli.yunwei.entity.AlarmRule;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceFactor;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.entity.MonitoringStandardRule;
import com.zhongli.yunwei.mapper.AlarmRecordMapper;
import com.zhongli.yunwei.mapper.AlarmRuleMapper;
import com.zhongli.yunwei.mapper.DeviceFactorMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import com.zhongli.yunwei.mapper.MonitoringStandardRuleMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AlarmServiceTest {

    @Mock
    private AlarmRecordMapper alarmRecordMapper;
    @Mock
    private AlarmRuleMapper alarmRuleMapper;
    @Mock
    private DeviceMapper deviceMapper;
    @Mock
    private FactorMapper factorMapper;
    @Mock
    private DeviceFactorMapper deviceFactorMapper;
    @Mock
    private MonitoringStandardRuleMapper monitoringStandardRuleMapper;
    @Mock
    private WebSocketService webSocketService;

    @InjectMocks
    private AlarmService alarmService;

    private Device device;
    private LocalDateTime dataTime;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        device = new Device();
        device.setId(1L);
        device.setName("test-station");
        device.setStationId(2L);
        dataTime = LocalDateTime.of(2026, 7, 16, 10, 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"D", "C", "M", "T", "Td"})
    void invalidHj212FlagsDoNotTriggerConcentrationAlarm(String flag) {
        AlarmService.AlarmData data = new AlarmService.AlarmData(
                "a21026", 9.9, flag, "minutely", "Avg");

        alarmService.checkData(device, List.of(data), dataTime);

        verifyNoInteractions(factorMapper, deviceFactorMapper, alarmRuleMapper, alarmRecordMapper);
    }

    @Test
    void auxiliaryStatisticsDoNotTriggerConcentrationAlarm() {
        alarmService.checkData(device, List.of(
                new AlarmService.AlarmData("a21026", 99.0, "N", "realtime", "RawRtd"),
                new AlarmService.AlarmData("a21026", 99.0, "N", "realtime", "WcRtd"),
                new AlarmService.AlarmData("a21026", 99.0, "N", "hourly", "Min"),
                new AlarmService.AlarmData("a21026", 99.0, "N", "hourly", "Max")), dataTime);

        verifyNoInteractions(factorMapper, deviceFactorMapper, alarmRuleMapper, alarmRecordMapper);
    }

    @Test
    void deviceThresholdOverridesGlobalThreshold() {
        Factor factor = factor("a21026", 0.15, null);
        DeviceFactor deviceFactor = deviceFactor("a21026", 0.10, null, 1);
        stubAlarmConfiguration(List.of(factor), List.of(deviceFactor));

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "a21026", 0.12, "N", "hourly", "Avg")), dataTime);

        AlarmRecord alarm = captureInsertedAlarm();
        assertEquals("a21026", alarm.getFactorCode());
        assertEquals(0.10, alarm.getThresholdValue());
        assertEquals(0.12, alarm.getAlarmValue());
    }

    @Test
    void disabledDeviceFactorDoesNotTriggerAlarm() {
        Factor factor = factor("w01018", 100.0, null);
        DeviceFactor deviceFactor = deviceFactor("w01018", 80.0, null, 0);
        stubAlarmConfiguration(List.of(factor), List.of(deviceFactor));

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "w01018", 120.0, "N", "hourly", "Avg")), dataTime);

        verify(alarmRecordMapper, never()).insert(any());
    }

    @Test
    void globalThresholdIsFallbackWhenDeviceThresholdIsEmpty() {
        Factor factor = factor("w21003", 15.0, null);
        DeviceFactor deviceFactor = deviceFactor("w21003", null, null, 1);
        stubAlarmConfiguration(List.of(factor), List.of(deviceFactor));

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "w21003", 16.0, "N", "hourly", "Avg")), dataTime);

        AlarmRecord alarm = captureInsertedAlarm();
        assertEquals(15.0, alarm.getThresholdValue());
    }

    @Test
    void deviceThresholdSupportsStandardStateFactor() {
        DeviceFactor standardStateFactor = deviceFactor("a21026N", 0.10, null, 1);
        stubAlarmConfiguration(List.of(), List.of(standardStateFactor));

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "a21026N", 0.12, "N", "hourly", "ZsAvg")), dataTime);

        AlarmRecord alarm = captureInsertedAlarm();
        assertEquals("a21026N", alarm.getFactorCode());
        assertEquals(0.10, alarm.getThresholdValue());
    }

    @Test
    void standardHourlyRuleDoesNotEvaluateMinutelyData() {
        device.setStandardProfile("ambient_air_gb3095_2026_ii_transition");
        stubAlarmConfiguration(List.of(factor("a21026", 0.15, null)), List.of());
        when(monitoringStandardRuleMapper.selectList(any())).thenReturn(List.of(
                standardRule("a21026", "hourly", "upper", 0.15)));

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "a21026", 0.30, "N", "minutely", "Avg")), dataTime);

        verify(alarmRecordMapper, never()).insert(any());
    }

    @Test
    void selectedProfileCreatesStandardAlarmWithTraceableMetadata() {
        device.setStandardProfile("ambient_air_gb3095_2026_ii_transition");
        stubAlarmConfiguration(List.of(factor("a21026", 0.50, null)), List.of());
        when(monitoringStandardRuleMapper.selectList(any())).thenReturn(List.of(
                standardRule("a21026", "hourly", "upper", 0.15)));

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "a21026", 0.20, "N", "hourly", "Avg")), dataTime);

        AlarmRecord alarm = captureInsertedAlarm();
        assertEquals("standard", alarm.getAlarmSource());
        assertEquals("GB 3095-2026", alarm.getStandardCode());
        assertEquals("二级", alarm.getStandardLevel());
        assertEquals("hourly", alarm.getDataType());
        assertEquals("Avg", alarm.getStatType());
        assertEquals(0.15, alarm.getThresholdValue());
    }

    @Test
    void rollingEightHourValueUsesOnlyTheMatchingStandardRule() {
        device.setStandardProfile("ambient_air_gb3095_2026_ii_transition");
        when(factorMapper.selectOne(any())).thenReturn(factor("a21007", 0.20, null));
        when(deviceFactorMapper.selectOne(any())).thenReturn(null);
        when(monitoringStandardRuleMapper.selectList(any())).thenReturn(List.of(
                standardRule("a21007", "hourly", "upper", 0.20),
                standardRule("a21007", "rolling_8h", "upper", 0.16)));
        when(alarmRecordMapper.selectCount(any())).thenReturn(0L);

        alarmService.checkStandardData(device, new AlarmService.AlarmData(
                "a21007", 0.17, "N", "rolling_8h", "Avg"), dataTime);

        AlarmRecord alarm = captureInsertedAlarm();
        assertEquals("standard", alarm.getAlarmSource());
        assertEquals("rolling_8h", alarm.getDataType());
        assertEquals(0.16, alarm.getThresholdValue());
        verify(alarmRuleMapper, never()).selectList(any());
    }

    @Test
    void ambientAirStandardRoundsToRequiredEvaluationPrecision() {
        device.setStandardProfile("ambient_air_gb3095_2026_ii_transition");
        stubAlarmConfiguration(List.of(factor("a21007", null, null)), List.of());
        when(monitoringStandardRuleMapper.selectList(any())).thenReturn(List.of(
                standardRule("a21007", "hourly", "upper", 0.20)));

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "a21007", 0.2004, "N", "hourly", "Avg")), dataTime);

        verify(alarmRecordMapper, never()).insert(any());
    }

    @Test
    void ambientAirStandardStoresTheRoundedEvaluationValue() {
        device.setStandardProfile("ambient_air_gb3095_2026_ii_transition");
        stubAlarmConfiguration(List.of(factor("a21007", null, null)), List.of());
        when(monitoringStandardRuleMapper.selectList(any())).thenReturn(List.of(
                standardRule("a21007", "hourly", "upper", 0.20)));

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "a21007", 0.2006, "N", "hourly", "Avg")), dataTime);

        AlarmRecord alarm = captureInsertedAlarm();
        assertEquals(0.201, alarm.getAlarmValue());
    }

    @Test
    void profileDeviceDoesNotUseLegacyGlobalThreshold() {
        device.setStandardProfile("surface_water_river_iii");
        stubAlarmConfiguration(List.of(factor("w21003", 0.50, null)), List.of());
        when(monitoringStandardRuleMapper.selectList(any())).thenReturn(List.of(
                standardRule("w21003", "hourly", "upper", 1.0)));

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "w21003", 0.75, "N", "hourly", "Avg")), dataTime);

        verify(alarmRecordMapper, never()).insert(any());
    }

    @Test
    void customRuleTriggersOnlyAfterContinuousExceedanceDuration() {
        AlarmRule rule = customRule("realtime", "Rtd", 10.0, 60);
        stubCustomRuleConfiguration(rule);

        AlarmService.AlarmData data = new AlarmService.AlarmData(
                "a21026", 12.0, "N", "realtime", "Rtd");
        alarmService.checkData(device, List.of(data), dataTime);
        verify(alarmRecordMapper, never()).insert(any());

        alarmService.checkData(device, List.of(data), dataTime.plusSeconds(60));

        AlarmRecord alarm = captureInsertedAlarm();
        assertEquals("custom", alarm.getAlarmSource());
        assertEquals("realtime", alarm.getDataType());
        assertEquals("Rtd", alarm.getStatType());
    }

    @Test
    void normalValueResetsCustomRuleDuration() {
        AlarmRule rule = customRule("realtime", "Rtd", 10.0, 60);
        stubCustomRuleConfiguration(rule);

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "a21026", 12.0, "N", "realtime", "Rtd")), dataTime);
        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "a21026", 9.0, "N", "realtime", "Rtd")), dataTime.plusSeconds(30));
        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "a21026", 12.0, "N", "realtime", "Rtd")), dataTime.plusSeconds(90));
        verify(alarmRecordMapper, never()).insert(any());

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "a21026", 12.0, "N", "realtime", "Rtd")), dataTime.plusSeconds(150));

        verify(alarmRecordMapper).insert(any());
    }

    @Test
    void customRuleDoesNotEvaluateAnotherDataPeriod() {
        AlarmRule rule = customRule("hourly", "Avg", 10.0, 0);
        stubCustomRuleConfiguration(rule);

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "a21026", 12.0, "N", "minutely", "Avg")), dataTime);

        verify(alarmRecordMapper, never()).insert(any());
    }

    @Test
    void wildcardCustomRuleRetainsLegacyImmediateBehaviorWhenDurationIsZero() {
        AlarmRule rule = customRule("*", "*", 10.0, 0);
        stubCustomRuleConfiguration(rule);

        alarmService.checkData(device, List.of(new AlarmService.AlarmData(
                "a21026", 12.0, "N", "hourly", "Avg")), dataTime);

        AlarmRecord alarm = captureInsertedAlarm();
        assertEquals(10.0, alarm.getThresholdValue());
    }

    private void stubAlarmConfiguration(List<Factor> factors, List<DeviceFactor> deviceFactors) {
        when(factorMapper.selectList(any())).thenReturn(factors);
        when(deviceFactorMapper.selectList(any())).thenReturn(deviceFactors);
        when(alarmRuleMapper.selectList(any())).thenReturn(List.of());
        when(alarmRecordMapper.selectCount(any())).thenReturn(0L);
    }

    private void stubCustomRuleConfiguration(AlarmRule rule) {
        when(factorMapper.selectList(any())).thenReturn(List.of(factor("a21026", null, null)));
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of());
        when(alarmRuleMapper.selectList(any())).thenReturn(List.of(rule));
        when(alarmRecordMapper.selectCount(any())).thenReturn(0L);
    }

    private AlarmRecord captureInsertedAlarm() {
        ArgumentCaptor<AlarmRecord> captor = ArgumentCaptor.forClass(AlarmRecord.class);
        verify(alarmRecordMapper).insert(captor.capture());
        return captor.getValue();
    }

    private Factor factor(String code, Double upper, Double lower) {
        Factor factor = new Factor();
        factor.setCode(code);
        factor.setAlarmUpper(upper);
        factor.setAlarmLower(lower);
        factor.setEnabled(1);
        return factor;
    }

    private DeviceFactor deviceFactor(String code, Double upper, Double lower, int enabled) {
        DeviceFactor factor = new DeviceFactor();
        factor.setDeviceId(device.getId());
        factor.setFactorCode(code);
        factor.setAlarmUpper(upper);
        factor.setAlarmLower(lower);
        factor.setEnabled(enabled);
        return factor;
    }

    private MonitoringStandardRule standardRule(String factorCode, String dataType,
                                                  String alarmType, double threshold) {
        MonitoringStandardRule rule = new MonitoringStandardRule();
        rule.setProfileCode(device.getStandardProfile());
        rule.setStandardCode(device.getStandardProfile().startsWith("ambient_air")
                ? "GB 3095-2026" : "GB 3838-2002");
        rule.setStandardLevel(device.getStandardProfile().startsWith("ambient_air") ? "二级" : "III类");
        rule.setFactorCode(factorCode);
        rule.setDataType(dataType);
        rule.setStatType("Avg");
        rule.setAlarmType(alarmType);
        rule.setThreshold(threshold);
        rule.setEnabled(1);
        return rule;
    }

    private AlarmRule customRule(String dataType, String statType, double threshold, int duration) {
        AlarmRule rule = new AlarmRule();
        rule.setId(11L);
        rule.setName("custom-threshold");
        rule.setFactorCode("a21026");
        rule.setAlarmType("upper");
        rule.setThreshold(threshold);
        rule.setDataType(dataType);
        rule.setStatType(statType);
        rule.setDuration(duration);
        rule.setEnabled(1);
        return rule;
    }
}
