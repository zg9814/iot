package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhongli.yunwei.dto.DataQualitySummary;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.entity.DeviceFactor;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.DeviceFactorMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class DataQualityService {
    private static final Set<String> SUPPORTED_TYPES =
            Set.of("realtime", "minutely", "hourly", "daily");
    private static final Set<String> WATER_CONVENTIONAL =
            Set.of("w01010", "w01001", "w01009", "w01014", "w01003");

    @Autowired
    private DeviceMapper deviceMapper;
    @Autowired
    private DeviceDataRtdMapper rtdMapper;
    @Autowired
    private DeviceFactorMapper deviceFactorMapper;
    @Autowired
    private FactorMapper factorMapper;

    public DataQualitySummary summarize(Long deviceId, String dataType, int hours) {
        String normalizedType = normalizeDataType(dataType);
        int normalizedHours = Math.max(1, Math.min(hours, 24 * 30));
        Device device = deviceMapper.selectById(deviceId);
        if (device == null) throw new IllegalArgumentException("设备不存在");

        LocalDateTime end = LocalDateTime.now();
        LocalDateTime start = end.minusHours(normalizedHours);
        List<DeviceDataRtd> rows = loadRows(deviceId, normalizedType, start, end);
        if ("realtime".equals(normalizedType) && rows.isEmpty()) {
            normalizedType = "minutely";
            rows = loadRows(deviceId, normalizedType, start, end);
        }

        List<DeviceFactor> configuredFactors = deviceFactorMapper.selectList(
                new LambdaQueryWrapper<DeviceFactor>()
                        .eq(DeviceFactor::getDeviceId, deviceId)
                        .eq(DeviceFactor::getEnabled, 1));
        LinkedHashSet<String> expectedCodes = configuredFactors.stream()
                .map(DeviceFactor::getFactorCode)
                .filter(code -> code != null && !code.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        LinkedHashSet<String> observedCodes = rows.stream()
                .map(DeviceDataRtd::getFactorCode)
                .filter(code -> code != null && !code.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (expectedCodes.isEmpty()) expectedCodes.addAll(observedCodes);

        LinkedHashSet<String> allCodes = new LinkedHashSet<>(expectedCodes);
        allCodes.addAll(observedCodes);
        Map<String, String> factorNames = loadFactorNames(allCodes);
        Map<String, List<DeviceDataRtd>> rowsByFactor = rows.stream()
                .collect(Collectors.groupingBy(DeviceDataRtd::getFactorCode));
        Map<String, ExpectedCadence> cadenceByFactor = new LinkedHashMap<>();
        for (String code : expectedCodes) {
            cadenceByFactor.put(code, expectedCadence(
                    device, normalizedType, normalizedHours, code,
                    rowsByFactor.getOrDefault(code, Collections.emptyList())));
        }
        Integer expectedBuckets = cadenceByFactor.values().stream()
                .map(ExpectedCadence::buckets).filter(java.util.Objects::nonNull)
                .max(Integer::compareTo).orElse(null);

        DataQualitySummary summary = new DataQualitySummary();
        summary.setDeviceId(deviceId);
        summary.setDeviceName(device.getName());
        summary.setDataType(normalizedType);
        summary.setWindowStart(start);
        summary.setWindowEnd(end);
        summary.setExpectedBuckets(expectedBuckets);
        summary.setExpectedFactorCount(expectedCodes.size());
        summary.setQualityBasis(qualityBasis(device, normalizedType));

        List<DeviceDataRtd> expectedRows = expectedCodes.isEmpty() ? rows : rows.stream()
                .filter(row -> expectedCodes.contains(row.getFactorCode())).toList();
        Set<LocalDateTime> receivedTimes = expectedRows.stream()
                .map(DeviceDataRtd::getDataTime)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        summary.setReceivedBuckets(receivedTimes.size());
        summary.setCompletenessRate(rate(receivedTimes.size(), expectedBuckets));
        summary.setTotalValues((long) rows.size());
        summary.setValidValues(rows.stream().filter(this::isValid).count());
        summary.setValidityRate(rate(summary.getValidValues(), summary.getTotalValues()));
        summary.setFlagCounts(countFlags(rows));
        summary.setReviewStatusCounts(countReviewStatuses(rows));

        LocalDateTime latest = expectedRows.stream().map(DeviceDataRtd::getDataTime)
                .filter(java.util.Objects::nonNull).max(LocalDateTime::compareTo).orElse(null);
        summary.setLatestDataTime(latest);
        Long delayMinutes = latest == null ? null : Math.max(0, Duration.between(latest, end).toMinutes());
        summary.setDelayMinutes(delayMinutes);
        Integer summaryInterval = cadenceByFactor.values().stream()
                .map(ExpectedCadence::intervalMinutes).filter(java.util.Objects::nonNull)
                .min(Integer::compareTo).orElse(null);
        summary.setFreshnessStatus(freshnessStatus(normalizedType, delayMinutes, summaryInterval));

        long receivedExpectedPairs = 0;
        long expectedPairs = 0;
        for (String code : allCodes) {
            List<DeviceDataRtd> factorRows = rowsByFactor.getOrDefault(code, Collections.emptyList());
            ExpectedCadence cadence = expectedCodes.contains(code)
                    ? cadenceByFactor.get(code) : new ExpectedCadence(null, null, "未配置因子，仅展示观测数据");
            DataQualitySummary.FactorQuality quality = buildFactorQuality(
                    code, factorNames.getOrDefault(code, code), factorRows, cadence, end, normalizedType);
            summary.getFactors().add(quality);
            if (expectedCodes.contains(code) && cadence.buckets() != null) {
                receivedExpectedPairs += Math.min(quality.getReceivedBuckets(), cadence.buckets());
                expectedPairs += cadence.buckets();
            }
        }
        summary.getFactors().sort(Comparator.comparing(DataQualitySummary.FactorQuality::getFactorCode));
        summary.setFactorCoverageRate(rate(receivedExpectedPairs, expectedPairs));
        summary.setOverallStatus(overallStatus(summary));
        return summary;
    }

    private List<DeviceDataRtd> loadRows(Long deviceId, String dataType,
                                         LocalDateTime start, LocalDateTime end) {
        return rtdMapper.selectList(new LambdaQueryWrapper<DeviceDataRtd>()
                        .eq(DeviceDataRtd::getDeviceId, deviceId)
                        .eq(DeviceDataRtd::getDataType, dataType)
                        .ge(DeviceDataRtd::getDataTime, start)
                        .le(DeviceDataRtd::getDataTime, end)
                        .orderByAsc(DeviceDataRtd::getDataTime))
                .stream().filter(row -> isPrimaryStatistic(row, dataType)).toList();
    }

    private String normalizeDataType(String dataType) {
        String value = dataType == null ? "hourly" : dataType.trim().toLowerCase(Locale.ROOT);
        if (!SUPPORTED_TYPES.contains(value)) throw new IllegalArgumentException("不支持的数据类型");
        return value;
    }

    private boolean isPrimaryStatistic(DeviceDataRtd row, String dataType) {
        String statType = row.getStatType();
        if (statType == null || statType.isBlank()) return true;
        return "realtime".equals(dataType)
                ? "Rtd".equalsIgnoreCase(statType) || "ZsRtd".equalsIgnoreCase(statType)
                : "Avg".equalsIgnoreCase(statType) || "ZsAvg".equalsIgnoreCase(statType);
    }

    private DataQualitySummary.FactorQuality buildFactorQuality(
            String code, String name, List<DeviceDataRtd> rows, ExpectedCadence cadence,
            LocalDateTime windowEnd, String dataType) {
        DataQualitySummary.FactorQuality quality = new DataQualitySummary.FactorQuality();
        quality.setFactorCode(code);
        quality.setFactorName(name);
        Set<LocalDateTime> times = rows.stream().map(DeviceDataRtd::getDataTime)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        quality.setReceivedBuckets(times.size());
        quality.setExpectedBuckets(cadence.buckets());
        quality.setExpectedIntervalMinutes(cadence.intervalMinutes());
        quality.setRequirementSource(cadence.source());
        quality.setCompletenessRate(rate(Math.min(times.size(), cadence.buckets() == null ? times.size() : cadence.buckets()), cadence.buckets()));
        quality.setTotalValues((long) rows.size());
        quality.setValidValues(rows.stream().filter(this::isValid).count());
        quality.setValidityRate(rate(quality.getValidValues(), quality.getTotalValues()));
        quality.setLatestDataTime(rows.stream().map(DeviceDataRtd::getDataTime)
                .filter(java.util.Objects::nonNull).max(LocalDateTime::compareTo).orElse(null));
        quality.setDelayMinutes(quality.getLatestDataTime() == null ? null
                : Math.max(0, Duration.between(quality.getLatestDataTime(), windowEnd).toMinutes()));
        quality.setFreshnessStatus(freshnessStatus(dataType, quality.getDelayMinutes(), cadence.intervalMinutes()));
        quality.setFlagCounts(countFlags(rows));
        quality.setReviewStatusCounts(countReviewStatuses(rows));
        return quality;
    }

    private Map<String, String> loadFactorNames(Set<String> codes) {
        if (codes.isEmpty()) return Collections.emptyMap();
        Set<String> lookupCodes = new LinkedHashSet<>(codes);
        codes.stream().filter(code -> code.endsWith("N") && code.length() > 1)
                .map(code -> code.substring(0, code.length() - 1)).forEach(lookupCodes::add);
        Map<String, String> names = new HashMap<>();
        for (Factor factor : factorMapper.selectList(
                new LambdaQueryWrapper<Factor>().in(Factor::getCode, lookupCodes))) {
            names.put(factor.getCode(), factor.getName());
        }
        for (String code : codes) {
            if (!names.containsKey(code) && code.endsWith("N")) {
                String baseName = names.get(code.substring(0, code.length() - 1));
                if (baseName != null) names.put(code, baseName + "(标态)");
            }
        }
        return names;
    }

    private boolean isValid(DeviceDataRtd row) {
        return row.isEffectiveValid();
    }

    private Map<String, Long> countFlags(List<DeviceDataRtd> rows) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String flag : List.of("N", "D", "C", "M", "T", "Td", "unknown")) counts.put(flag, 0L);
        for (DeviceDataRtd row : rows) {
            String flag = normalizeFlag(row.getFactorFlag());
            counts.merge(flag, 1L, Long::sum);
        }
        counts.entrySet().removeIf(entry -> entry.getValue() == 0);
        return counts;
    }

    private Map<String, Long> countReviewStatuses(List<DeviceDataRtd> rows) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String status : List.of("unreviewed", "valid", "invalid", "corrected")) counts.put(status, 0L);
        for (DeviceDataRtd row : rows) {
            String status = row.getReviewStatus();
            counts.merge(status == null || status.isBlank() ? "unreviewed" : status, 1L, Long::sum);
        }
        counts.entrySet().removeIf(entry -> entry.getValue() == 0);
        return counts;
    }

    private String normalizeFlag(String flag) {
        if (flag == null || flag.isBlank()) return "unknown";
        String value = flag.trim();
        if ("Td".equalsIgnoreCase(value)) return "Td";
        String upper = value.toUpperCase(Locale.ROOT);
        return Set.of("N", "D", "C", "M", "T").contains(upper) ? upper : "unknown";
    }

    private ExpectedCadence expectedCadence(Device device, String dataType, int hours,
                                            String factorCode, List<DeviceDataRtd> observedRows) {
        if ("realtime".equals(dataType)) return new ExpectedCadence(null, null, "实时数据不设置人工完整率目标");
        if ("minutely".equals(dataType)) {
            int interval = inferIntervalMinutes(observedRows);
            int buckets = Math.max(1, (int) Math.ceil(hours * 60.0 / interval));
            String source = interval == 1 ? "按每1分钟上报间隔统计"
                    : "按实际稳定上报间隔约" + interval + "分钟统计";
            return new ExpectedCadence(buckets, interval, source);
        }
        if ("daily".equals(dataType)) {
            return new ExpectedCadence(Math.max(1, (int) Math.ceil(hours / 24.0)), 24 * 60, "按日数据类型统计");
        }
        if ("surface_water".equals(resolveMode(device))) {
            String baseCode = factorCode != null && factorCode.endsWith("N")
                    ? factorCode.substring(0, factorCode.length() - 1) : factorCode;
            int interval = WATER_CONVENTIONAL.contains(baseCode) ? 60 : 240;
            int buckets = Math.max(1, (int) Math.ceil(hours * 60.0 / interval));
            String source = WATER_CONVENTIONAL.contains(baseCode)
                    ? "HJ 915.3-2024 3.2.1.1：常规五参数每1小时"
                    : "HJ 915.3-2024 3.2.1.1：其他监测项目每4小时";
            return new ExpectedCadence(buckets, interval, source);
        }
        return new ExpectedCadence(hours, 60, "按小时数据类型统计");
    }

    private int inferIntervalMinutes(List<DeviceDataRtd> rows) {
        List<LocalDateTime> times = rows.stream().map(DeviceDataRtd::getDataTime)
                .filter(java.util.Objects::nonNull).distinct().sorted().toList();
        if (times.size() < 2) return 1;
        List<Long> gaps = new ArrayList<>();
        for (int i = 1; i < times.size(); i++) {
            long minutes = Duration.between(times.get(i - 1), times.get(i)).toMinutes();
            if (minutes > 0 && minutes <= 60) gaps.add(minutes);
        }
        if (gaps.isEmpty()) return 1;
        gaps.sort(Long::compareTo);
        return Math.max(1, Math.toIntExact(gaps.get(gaps.size() / 2)));
    }

    private String freshnessStatus(String dataType, Long delayMinutes, Integer expectedIntervalMinutes) {
        if (delayMinutes == null) return "no_data";
        long threshold = expectedIntervalMinutes == null ? switch (dataType) {
            case "realtime" -> 10;
            case "minutely" -> 5;
            case "hourly" -> 90;
            case "daily" -> 36 * 60;
            default -> 60;
        } : Math.max(expectedIntervalMinutes + 5L, Math.round(expectedIntervalMinutes * 1.5));
        if (delayMinutes <= threshold) return "normal";
        return delayMinutes <= threshold * 2 ? "delayed" : "stale";
    }

    private String overallStatus(DataQualitySummary summary) {
        if ("no_data".equals(summary.getFreshnessStatus()) || "stale".equals(summary.getFreshnessStatus())) {
            return "critical";
        }
        if (below(summary.getValidityRate(), 80) || below(summary.getCompletenessRate(), 70)
                || below(summary.getFactorCoverageRate(), 70)) return "critical";
        boolean factorCritical = summary.getFactors().stream()
                .filter(factor -> factor.getExpectedBuckets() != null)
                .anyMatch(factor -> "no_data".equals(factor.getFreshnessStatus())
                        || "stale".equals(factor.getFreshnessStatus()));
        if (factorCritical) return "critical";
        if ("delayed".equals(summary.getFreshnessStatus()) || below(summary.getValidityRate(), 95)
                || below(summary.getCompletenessRate(), 90) || below(summary.getFactorCoverageRate(), 90)) {
            return "warning";
        }
        return "good";
    }

    private boolean below(Double value, double threshold) {
        return value != null && value < threshold;
    }

    private Double rate(long numerator, Number denominator) {
        if (denominator == null || denominator.longValue() <= 0) return null;
        double percentage = Math.min(100.0, numerator * 100.0 / denominator.doubleValue());
        return Math.round(percentage * 100.0) / 100.0;
    }

    private String resolveMode(Device device) {
        if (device.getMonitoringMode() != null && !device.getMonitoringMode().isBlank()) {
            return device.getMonitoringMode();
        }
        return "water".equals(device.getType()) ? "surface_water"
                : "air".equals(device.getType()) ? "ambient_air" : device.getType();
    }

    private String qualityBasis(Device device, String dataType) {
        if ("hourly".equals(dataType) && "surface_water".equals(resolveMode(device))) {
            return "HJ 915.3-2024 3.2.1.1：常规五参数1小时，其他监测项目4小时";
        }
        return "按当前数据类型与设备因子配置统计";
    }

    private record ExpectedCadence(Integer buckets, Integer intervalMinutes, String source) {}
}
