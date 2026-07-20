package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AirQualityAggregationService {

    public static final String ROLLING_8H = "rolling_8h";
    private static final Set<String> OZONE_CODES = Set.of("a21007", "a05024");
    private static final int MINIMUM_VALID_HOURS = 6;
    private static final String CALCULATION_BASIS =
            "GB 3095-2026/HJ 663-2026 O3 8小时滑动平均（至少6个有效小时）";
    private final Map<Long, java.time.LocalDate> lastDailyEvaluation = new ConcurrentHashMap<>();

    @Autowired
    private DeviceDataRtdMapper rtdMapper;
    @Autowired
    private AlarmService alarmService;
    @Autowired
    private AirQualityDailyEvaluationService dailyEvaluationService;

    @Transactional
    public void processHourlyData(Device device, LocalDateTime dataTime,
                                  List<AlarmService.AlarmData> incomingValues) {
        if (!isAmbientAir(device) || dataTime == null || incomingValues == null) return;

        LocalDateTime windowEnd = dataTime.truncatedTo(ChronoUnit.HOURS);
        if (isDailyEvaluationEndpoint(windowEnd)) {
            Set<String> incomingOzoneCodes = incomingValues.stream()
                    .filter(AlarmService.AlarmData::isValidMonitoringData)
                    .filter(value -> "hourly".equalsIgnoreCase(value.dataType()))
                    .filter(value -> "Avg".equalsIgnoreCase(value.statType()))
                    .map(AlarmService.AlarmData::factorCode)
                    .filter(OZONE_CODES::contains)
                    .collect(java.util.stream.Collectors.toSet());

            for (String factorCode : incomingOzoneCodes) {
                calculateAndStore(device, factorCode, windowEnd);
            }
        }

        java.time.LocalDate completedDate = windowEnd.toLocalDate().minusDays(1);
        if (windowEnd.getHour() == 0 || !completedDate.equals(lastDailyEvaluation.get(device.getId()))) {
            dailyEvaluationService.evaluateCompletedDay(device, completedDate);
            lastDailyEvaluation.put(device.getId(), completedDate);
        }
    }

    private void calculateAndStore(Device device, String factorCode, LocalDateTime windowEnd) {
        LocalDateTime windowStart = windowEnd.minusHours(7);
        List<DeviceDataRtd> sourceRows = rtdMapper.selectList(
                new LambdaQueryWrapper<DeviceDataRtd>()
                        .eq(DeviceDataRtd::getDeviceId, device.getId())
                        .eq(DeviceDataRtd::getFactorCode, factorCode)
                        .eq(DeviceDataRtd::getDataType, "hourly")
                        .eq(DeviceDataRtd::getStatType, "Avg")
                        .ge(DeviceDataRtd::getDataTime, windowStart)
                        .lt(DeviceDataRtd::getDataTime, windowEnd.plusHours(1))
                        .orderByDesc(DeviceDataRtd::getDataTime)
                        .orderByDesc(DeviceDataRtd::getId));

        Map<LocalDateTime, DeviceDataRtd> latestValidByHour = new LinkedHashMap<>();
        for (DeviceDataRtd row : sourceRows) {
            if (!row.isEffectiveValid()) continue;
            LocalDateTime hour = row.getDataTime().truncatedTo(ChronoUnit.HOURS);
            if (hour.isBefore(windowStart) || hour.isAfter(windowEnd)) continue;
            latestValidByHour.putIfAbsent(hour, row);
        }
        if (latestValidByHour.size() < MINIMUM_VALID_HOURS) {
            DeviceDataRtd existing = findExistingAggregate(device.getId(), factorCode, windowEnd);
            if (existing != null) rtdMapper.deleteById(existing.getId());
            return;
        }

        double sum = latestValidByHour.values().stream()
                .mapToDouble(DeviceDataRtd::effectiveValue)
                .sum();
        double roundedAverage = roundOzoneForEvaluation(sum / latestValidByHour.size());

        DeviceDataRtd aggregate = findExistingAggregate(device.getId(), factorCode, windowEnd);
        if (aggregate == null) {
            aggregate = new DeviceDataRtd();
            aggregate.setDeviceId(device.getId());
            aggregate.setFactorCode(factorCode);
            aggregate.setDataType(ROLLING_8H);
            aggregate.setStatType("Avg");
            aggregate.setDataTime(windowEnd);
        }
        aggregate.setFactorValue(roundedAverage);
        aggregate.setFactorFlag("N");
        aggregate.setSampleCount(latestValidByHour.size());
        aggregate.setWindowStart(windowStart);
        aggregate.setWindowEnd(windowEnd);
        aggregate.setCalculationBasis(CALCULATION_BASIS);

        if (aggregate.getId() == null) {
            rtdMapper.insert(aggregate);
        } else {
            rtdMapper.updateById(aggregate);
        }

        alarmService.checkStandardData(device, new AlarmService.AlarmData(
                factorCode, roundedAverage, "N", ROLLING_8H, "Avg"), windowEnd);
    }

    @Transactional
    public void rebuildAfterDataReview(Device device, DeviceDataRtd reviewedRow) {
        if (!isAmbientAir(device) || reviewedRow == null || reviewedRow.getDataTime() == null) return;
        if ("hourly".equals(reviewedRow.getDataType())
                && "Avg".equalsIgnoreCase(reviewedRow.getStatType())) {
            if (OZONE_CODES.contains(reviewedRow.getFactorCode())) {
                LocalDateTime firstEndpoint = reviewedRow.getDataTime().truncatedTo(ChronoUnit.HOURS);
                LocalDateTime currentHour = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS);
                for (int offset = 0; offset < 8; offset++) {
                    LocalDateTime endpoint = firstEndpoint.plusHours(offset);
                    if (!endpoint.isAfter(currentHour) && isDailyEvaluationEndpoint(endpoint)) {
                        calculateAndStore(device, reviewedRow.getFactorCode(), endpoint);
                    }
                }
            }
            if (reviewedRow.getDataTime().toLocalDate().isBefore(java.time.LocalDate.now())) {
                dailyEvaluationService.evaluateCompletedDay(device, reviewedRow.getDataTime().toLocalDate());
            }
        } else if (ROLLING_8H.equals(reviewedRow.getDataType())
                && reviewedRow.getDataTime().toLocalDate().isBefore(java.time.LocalDate.now())) {
            dailyEvaluationService.evaluateCompletedDay(device, reviewedRow.getDataTime().toLocalDate());
        }
    }

    private DeviceDataRtd findExistingAggregate(Long deviceId, String factorCode,
                                                  LocalDateTime windowEnd) {
        return rtdMapper.selectOne(new LambdaQueryWrapper<DeviceDataRtd>()
                .eq(DeviceDataRtd::getDeviceId, deviceId)
                .eq(DeviceDataRtd::getFactorCode, factorCode)
                .eq(DeviceDataRtd::getDataType, ROLLING_8H)
                .eq(DeviceDataRtd::getStatType, "Avg")
                .eq(DeviceDataRtd::getDataTime, windowEnd)
                .last("LIMIT 1"));
    }

    private boolean isAmbientAir(Device device) {
        if (device == null) return false;
        if ("ambient_air".equalsIgnoreCase(device.getMonitoringMode())) return true;
        String profile = device.getStandardProfile();
        return profile != null && profile.toLowerCase(Locale.ROOT).startsWith("ambient_air_");
    }

    private boolean isDailyEvaluationEndpoint(LocalDateTime time) {
        int hour = time.getHour();
        return hour == 0 || hour >= 8;
    }

    private boolean isNormalFlag(String flag) {
        return flag != null && "N".equalsIgnoreCase(flag.trim());
    }

    private double roundOzoneForEvaluation(double valueInMgPerCubicMeter) {
        return BigDecimal.valueOf(valueInMgPerCubicMeter)
                .movePointRight(3)
                .setScale(0, RoundingMode.HALF_EVEN)
                .movePointLeft(3)
                .doubleValue();
    }
}
