package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.entity.MonitoringStandardRule;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.MonitoringStandardRuleMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class AirQualityDailyEvaluationService {

    public static final String DAILY_EVALUATION = "daily_eval";
    public static final String INVALID_STATISTIC_FLAG = "I";
    private static final int MINIMUM_DAILY_HOURS = 20;
    private static final int MINIMUM_OZONE_WINDOWS = 14;
    private static final Set<String> DAILY_AVERAGE_CODES =
            Set.of("a21026", "a21004", "a21005", "a34002", "a34004");
    private static final Set<String> OZONE_CODES = Set.of("a21007", "a05024");

    @Autowired
    private DeviceDataRtdMapper rtdMapper;
    @Autowired
    private MonitoringStandardRuleMapper standardRuleMapper;
    @Autowired
    private AlarmService alarmService;

    @Transactional
    public void evaluateCompletedDay(Device device, LocalDate completedDate) {
        if (!isAmbientAir(device) || completedDate == null) return;

        LocalDateTime sourceStart = completedDate.atStartOfDay();
        LocalDateTime sourceEnd = completedDate.plusDays(1).atStartOfDay();
        LocalDateTime statisticTime = completedDate.atTime(LocalTime.of(23, 59, 59));

        evaluateDailyAverages(device, sourceStart, sourceEnd, statisticTime);
        evaluateOzoneDailyMaximum(device, sourceStart, sourceEnd, statisticTime);
    }

    private void evaluateDailyAverages(Device device, LocalDateTime sourceStart,
                                       LocalDateTime sourceEnd, LocalDateTime statisticTime) {
        List<DeviceDataRtd> rows = rtdMapper.selectList(new LambdaQueryWrapper<DeviceDataRtd>()
                .eq(DeviceDataRtd::getDeviceId, device.getId())
                .in(DeviceDataRtd::getFactorCode, DAILY_AVERAGE_CODES)
                .eq(DeviceDataRtd::getDataType, "hourly")
                .eq(DeviceDataRtd::getStatType, "Avg")
                .gt(DeviceDataRtd::getDataTime, sourceStart)
                .le(DeviceDataRtd::getDataTime, sourceEnd)
                .orderByDesc(DeviceDataRtd::getDataTime)
                .orderByDesc(DeviceDataRtd::getId));

        Map<String, List<DeviceDataRtd>> byFactor = new HashMap<>();
        for (DeviceDataRtd row : rows) {
            byFactor.computeIfAbsent(row.getFactorCode(), ignored -> new ArrayList<>()).add(row);
        }
        for (Map.Entry<String, List<DeviceDataRtd>> entry : byFactor.entrySet()) {
            Map<LocalDateTime, DeviceDataRtd> validHours = latestValidByHour(entry.getValue());
            if (validHours.isEmpty()) {
                deleteAggregate(device.getId(), entry.getKey(), "Avg", statisticTime);
                continue;
            }

            double average = validHours.values().stream()
                    .mapToDouble(DeviceDataRtd::effectiveValue)
                    .average().orElseThrow();
            double statisticValue = roundDailyStatistic(entry.getKey(), average);
            boolean valid = validHours.size() >= MINIMUM_DAILY_HOURS;
            String basis = valid
                    ? "GB 3095-2026 日平均；有效小时数不少于20个"
                    : "GB 3095-2026 日平均；有效小时数少于20个，统计无效";
            DeviceDataRtd aggregate = upsertAggregate(device.getId(), entry.getKey(), "Avg",
                    statisticTime, statisticValue, valid, validHours.size(),
                    sourceStart, sourceEnd, basis);
            if (valid) checkStandard(device, aggregate);
        }
    }

    private void evaluateOzoneDailyMaximum(Device device, LocalDateTime sourceStart,
                                            LocalDateTime sourceEnd, LocalDateTime statisticTime) {
        LocalDateTime firstEndpoint = sourceStart.plusHours(8);
        List<DeviceDataRtd> rows = rtdMapper.selectList(new LambdaQueryWrapper<DeviceDataRtd>()
                .eq(DeviceDataRtd::getDeviceId, device.getId())
                .in(DeviceDataRtd::getFactorCode, OZONE_CODES)
                .eq(DeviceDataRtd::getDataType, AirQualityAggregationService.ROLLING_8H)
                .eq(DeviceDataRtd::getStatType, "Avg")
                .ge(DeviceDataRtd::getDataTime, firstEndpoint)
                .le(DeviceDataRtd::getDataTime, sourceEnd)
                .orderByDesc(DeviceDataRtd::getDataTime)
                .orderByDesc(DeviceDataRtd::getId));

        Map<String, List<DeviceDataRtd>> byFactor = new HashMap<>();
        for (DeviceDataRtd row : rows) {
            byFactor.computeIfAbsent(row.getFactorCode(), ignored -> new ArrayList<>()).add(row);
        }
        Map<String, Double> ozoneLimits = loadOzoneLimits(device, statisticTime.toLocalDate());
        for (Map.Entry<String, List<DeviceDataRtd>> entry : byFactor.entrySet()) {
            Map<LocalDateTime, DeviceDataRtd> validWindows = latestByTimestamp(entry.getValue());
            if (validWindows.isEmpty()) {
                deleteAggregate(device.getId(), entry.getKey(), "Max8h", statisticTime);
                continue;
            }

            double maximum = validWindows.values().stream()
                    .mapToDouble(DeviceDataRtd::effectiveValue)
                    .max().orElseThrow();
            Double limit = ozoneLimits.get(entry.getKey());
            boolean exceedsLimit = limit != null && maximum > limit;
            boolean valid = validWindows.size() >= MINIMUM_OZONE_WINDOWS || exceedsLimit;
            String basis;
            if (validWindows.size() >= MINIMUM_OZONE_WINDOWS) {
                basis = "HJ 663-2026 O3日最大8小时平均；有效窗口数不少于14个";
            } else if (exceedsLimit) {
                basis = "HJ 663-2026 O3日最大8小时平均；有效窗口少于14个但已超限，统计仍有效";
            } else {
                basis = "HJ 663-2026 O3日最大8小时平均；有效窗口少于14个且未超限，统计无效";
            }
            DeviceDataRtd aggregate = upsertAggregate(device.getId(), entry.getKey(), "Max8h",
                    statisticTime, maximum, valid, validWindows.size(),
                    firstEndpoint, sourceEnd, basis);
            if (valid) checkStandard(device, aggregate);
        }
    }

    private DeviceDataRtd upsertAggregate(Long deviceId, String factorCode, String statType,
                                          LocalDateTime statisticTime, double value, boolean valid,
                                          int sampleCount, LocalDateTime windowStart,
                                          LocalDateTime windowEnd, String basis) {
        DeviceDataRtd aggregate = rtdMapper.selectOne(new LambdaQueryWrapper<DeviceDataRtd>()
                .eq(DeviceDataRtd::getDeviceId, deviceId)
                .eq(DeviceDataRtd::getFactorCode, factorCode)
                .eq(DeviceDataRtd::getDataType, DAILY_EVALUATION)
                .eq(DeviceDataRtd::getStatType, statType)
                .eq(DeviceDataRtd::getDataTime, statisticTime)
                .last("LIMIT 1"));
        if (aggregate == null) {
            aggregate = new DeviceDataRtd();
            aggregate.setDeviceId(deviceId);
            aggregate.setFactorCode(factorCode);
            aggregate.setDataType(DAILY_EVALUATION);
            aggregate.setStatType(statType);
            aggregate.setDataTime(statisticTime);
        }
        aggregate.setFactorValue(value);
        aggregate.setFactorFlag(valid ? "N" : INVALID_STATISTIC_FLAG);
        aggregate.setSampleCount(sampleCount);
        aggregate.setWindowStart(windowStart);
        aggregate.setWindowEnd(windowEnd);
        aggregate.setCalculationBasis(basis);
        if (aggregate.getId() == null) rtdMapper.insert(aggregate);
        else rtdMapper.updateById(aggregate);
        return aggregate;
    }

    private void deleteAggregate(Long deviceId, String factorCode, String statType,
                                 LocalDateTime statisticTime) {
        rtdMapper.delete(new LambdaQueryWrapper<DeviceDataRtd>()
                .eq(DeviceDataRtd::getDeviceId, deviceId)
                .eq(DeviceDataRtd::getFactorCode, factorCode)
                .eq(DeviceDataRtd::getDataType, DAILY_EVALUATION)
                .eq(DeviceDataRtd::getStatType, statType)
                .eq(DeviceDataRtd::getDataTime, statisticTime));
    }

    private void checkStandard(Device device, DeviceDataRtd aggregate) {
        alarmService.checkStandardData(device, new AlarmService.AlarmData(
                aggregate.getFactorCode(), aggregate.getFactorValue(), "N",
                aggregate.getDataType(), aggregate.getStatType()), aggregate.getDataTime());
    }

    private Map<LocalDateTime, DeviceDataRtd> latestValidByHour(List<DeviceDataRtd> rows) {
        Map<LocalDateTime, DeviceDataRtd> result = new LinkedHashMap<>();
        for (DeviceDataRtd row : rows) {
            if (!row.isEffectiveValid()) continue;
            result.putIfAbsent(row.getDataTime().truncatedTo(ChronoUnit.HOURS), row);
        }
        return result;
    }

    private Map<LocalDateTime, DeviceDataRtd> latestByTimestamp(List<DeviceDataRtd> rows) {
        Map<LocalDateTime, DeviceDataRtd> result = new LinkedHashMap<>();
        for (DeviceDataRtd row : rows) {
            if (row.isEffectiveValid()) result.putIfAbsent(row.getDataTime(), row);
        }
        return result;
    }

    private Map<String, Double> loadOzoneLimits(Device device, LocalDate date) {
        Map<String, Double> result = new HashMap<>();
        if (device.getStandardProfile() == null || device.getStandardProfile().isBlank()) return result;
        List<MonitoringStandardRule> rules = standardRuleMapper.selectList(
                new LambdaQueryWrapper<MonitoringStandardRule>()
                        .eq(MonitoringStandardRule::getEnabled, 1)
                        .eq(MonitoringStandardRule::getProfileCode, device.getStandardProfile())
                        .in(MonitoringStandardRule::getFactorCode, OZONE_CODES)
                        .eq(MonitoringStandardRule::getDataType, DAILY_EVALUATION)
                        .eq(MonitoringStandardRule::getStatType, "Max8h")
                        .eq(MonitoringStandardRule::getAlarmType, "upper"));
        for (MonitoringStandardRule rule : rules) {
            if (rule.getThreshold() == null) continue;
            if (rule.getEffectiveFrom() != null && date.isBefore(rule.getEffectiveFrom())) continue;
            if (rule.getEffectiveTo() != null && date.isAfter(rule.getEffectiveTo())) continue;
            result.put(rule.getFactorCode(), rule.getThreshold());
        }
        return result;
    }

    private double roundDailyStatistic(String factorCode, double value) {
        if ("a21005".equals(factorCode)) {
            return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_EVEN).doubleValue();
        }
        int microgramScale = "a34004".equals(factorCode) ? 1 : 0;
        return BigDecimal.valueOf(value)
                .movePointRight(3)
                .setScale(microgramScale, RoundingMode.HALF_EVEN)
                .movePointLeft(3)
                .doubleValue();
    }

    private boolean isAmbientAir(Device device) {
        if (device == null) return false;
        if ("ambient_air".equalsIgnoreCase(device.getMonitoringMode())) return true;
        String profile = device.getStandardProfile();
        return profile != null && profile.toLowerCase(Locale.ROOT).startsWith("ambient_air_");
    }

    private boolean isNormalFlag(String flag) {
        return flag != null && "N".equalsIgnoreCase(flag.trim());
    }
}
