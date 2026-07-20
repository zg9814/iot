package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhongli.yunwei.dto.AirQualityIndexAssessment;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class AirQualityIndexService {

    public static final String REALTIME = "realtime";
    public static final String DAILY = "daily";
    private static final String STANDARD_CODE = "HJ 633-2026";
    private static final int EXPECTED_FACTOR_COUNT = 6;
    private static final long REALTIME_STALE_MINUTES = 90;
    private static final int[] IAQI_BREAKPOINTS = {0, 50, 100, 150, 200, 300, 400, 500};
    private static final List<PollutantSpec> SPECS = List.of(
            new PollutantSpec("SO2", "二氧化硫", List.of("a21026"), "ug/m3",
                    new double[]{0, 150, 500, 650, 800, 800, 800, 800},
                    new double[]{0, 50, 150, 475, 800, 1600, 2100, 2620}, 200),
            new PollutantSpec("NO2", "二氧化氮", List.of("a21004"), "ug/m3",
                    new double[]{0, 100, 200, 700, 1200, 2340, 3090, 3840},
                    new double[]{0, 40, 80, 180, 280, 565, 750, 940}, null),
            new PollutantSpec("CO", "一氧化碳", List.of("a21005"), "mg/m3",
                    new double[]{0, 5, 10, 35, 60, 90, 120, 150},
                    new double[]{0, 2, 4, 14, 24, 36, 48, 60}, null),
            new PollutantSpec("O3", "臭氧", List.of("a21007", "a05024"), "ug/m3",
                    new double[]{0, 160, 200, 300, 400, 800, 1000, 1200},
                    new double[]{0, 100, 160, 215, 265, 800, 800, 800}, 300),
            new PollutantSpec("PM10", "可吸入颗粒物", List.of("a34002"), "ug/m3",
                    new double[]{0, 50, 120, 250, 350, 420, 500, 600},
                    new double[]{0, 50, 120, 250, 350, 420, 500, 600}, null),
            new PollutantSpec("PM2.5", "细颗粒物", List.of("a34004"), "ug/m3",
                    new double[]{0, 35, 60, 115, 150, 250, 350, 500},
                    new double[]{0, 35, 60, 115, 150, 250, 350, 500}, null));
    private static final Set<String> ALL_CODES = Set.of(
            "a21026", "a21004", "a21005", "a21007", "a05024", "a34002", "a34004");

    @Autowired
    private DeviceMapper deviceMapper;
    @Autowired
    private DeviceDataRtdMapper rtdMapper;
    @Autowired
    private FactorMapper factorMapper;

    public AirQualityIndexAssessment assess(Long deviceId, String reportType, LocalDate date) {
        String normalizedType = normalizeReportType(reportType);
        LocalDateTime evaluationTime = DAILY.equals(normalizedType)
                ? (date == null ? LocalDate.now().minusDays(1) : date).atTime(LocalTime.of(23, 59, 59))
                : LocalDateTime.now();
        return assessAt(deviceId, normalizedType, evaluationTime);
    }

    AirQualityIndexAssessment assessAt(Long deviceId, String reportType, LocalDateTime evaluationTime) {
        Device device = deviceMapper.selectById(deviceId);
        if (device == null) throw new IllegalArgumentException("设备不存在");
        if (!isAmbientAir(device)) throw new IllegalArgumentException("该设备不是环境空气监测设备");

        String normalizedType = normalizeReportType(reportType);
        List<DeviceDataRtd> rows = loadRows(deviceId, normalizedType, evaluationTime);
        Map<String, DeviceDataRtd> latestByCode = latestByCode(rows);
        Map<String, Factor> factorMap = loadFactorMap();

        AirQualityIndexAssessment result = initializeResult(device, normalizedType, evaluationTime);
        int maximumIaqi = 0;
        int validCount = 0;
        for (PollutantSpec spec : SPECS) {
            DeviceDataRtd row = findLatest(spec.codes(), latestByCode);
            AirQualityIndexAssessment.FactorIndex item = evaluateFactor(
                    spec, row, factorMap.get(row == null ? spec.codes().get(0) : row.getFactorCode()),
                    normalizedType, evaluationTime);
            result.getFactors().add(item);
            if (!"valid".equals(item.getDataStatus())) {
                result.getMissingFactors().add(spec.name());
                continue;
            }
            validCount++;
            maximumIaqi = Math.max(maximumIaqi, item.getIaqi());
        }

        result.setValidFactorCount(validCount);
        result.setCoverageRate(roundRate(validCount, EXPECTED_FACTOR_COUNT));
        boolean complete = validCount == EXPECTED_FACTOR_COUNT;
        boolean partialPublish = !complete && maximumIaqi > 100;
        result.setPublishable(complete || partialPublish);
        result.setCompletenessStatus(complete ? "complete" : partialPublish ? "partial_publish" : "insufficient");
        if (result.getPublishable()) {
            result.setAqi(maximumIaqi);
            fillCategory(result, maximumIaqi);
            if (maximumIaqi > 50) {
                int finalAqi = maximumIaqi;
                result.getFactors().stream()
                        .filter(item -> item.getIaqi() != null && item.getIaqi() == finalAqi)
                        .map(AirQualityIndexAssessment.FactorIndex::getFactorName)
                        .forEach(result.getPrimaryPollutants()::add);
            }
        }
        result.setCalculationBasis(calculationBasis(normalizedType, result));
        return result;
    }

    private List<DeviceDataRtd> loadRows(Long deviceId, String reportType,
                                         LocalDateTime evaluationTime) {
        LambdaQueryWrapper<DeviceDataRtd> query = new LambdaQueryWrapper<DeviceDataRtd>()
                .eq(DeviceDataRtd::getDeviceId, deviceId)
                .in(DeviceDataRtd::getFactorCode, ALL_CODES)
                .orderByDesc(DeviceDataRtd::getDataTime)
                .orderByDesc(DeviceDataRtd::getId);
        if (DAILY.equals(reportType)) {
            LocalDateTime start = evaluationTime.toLocalDate().atStartOfDay();
            query.eq(DeviceDataRtd::getDataType, AirQualityDailyEvaluationService.DAILY_EVALUATION)
                    .ge(DeviceDataRtd::getDataTime, start)
                    .lt(DeviceDataRtd::getDataTime, start.plusDays(1));
        } else {
            query.eq(DeviceDataRtd::getDataType, "hourly")
                    .eq(DeviceDataRtd::getStatType, "Avg")
                    .ge(DeviceDataRtd::getDataTime, evaluationTime.minusHours(4))
                    .le(DeviceDataRtd::getDataTime, evaluationTime);
        }
        return rtdMapper.selectList(query);
    }

    private Map<String, DeviceDataRtd> latestByCode(List<DeviceDataRtd> rows) {
        Map<String, DeviceDataRtd> result = new LinkedHashMap<>();
        for (DeviceDataRtd row : rows) {
            if (row.getFactorCode() != null) result.putIfAbsent(row.getFactorCode(), row);
        }
        return result;
    }

    private Map<String, Factor> loadFactorMap() {
        Map<String, Factor> result = new HashMap<>();
        for (Factor factor : factorMapper.selectList(
                new LambdaQueryWrapper<Factor>().in(Factor::getCode, ALL_CODES))) {
            result.put(factor.getCode(), factor);
        }
        return result;
    }

    private AirQualityIndexAssessment initializeResult(Device device, String reportType,
                                                        LocalDateTime evaluationTime) {
        AirQualityIndexAssessment result = new AirQualityIndexAssessment();
        result.setDeviceId(device.getId());
        result.setDeviceName(device.getName());
        result.setStandardCode(STANDARD_CODE);
        result.setReportType(reportType);
        result.setReportTypeName(DAILY.equals(reportType) ? "空气质量指数日报" : "空气质量指数实时报");
        result.setEvaluatedAt(evaluationTime);
        result.setExpectedFactorCount(EXPECTED_FACTOR_COUNT);
        return result;
    }

    private AirQualityIndexAssessment.FactorIndex evaluateFactor(
            PollutantSpec spec, DeviceDataRtd row, Factor factor,
            String reportType, LocalDateTime evaluationTime) {
        AirQualityIndexAssessment.FactorIndex item = new AirQualityIndexAssessment.FactorIndex();
        item.setFactorCode(row == null ? spec.codes().get(0) : row.getFactorCode());
        item.setFactorName(spec.name());
        item.setConcentrationUnit(spec.targetUnit());
        if (row == null) {
            item.setDataStatus("no_data");
            return item;
        }

        String sourceUnit = factor == null || factor.getUnit() == null || factor.getUnit().isBlank()
                ? "mg/m3" : factor.getUnit();
        Double effectiveValue = row.effectiveValue();
        item.setSourceValue(effectiveValue);
        item.setSourceUnit(sourceUnit);
        item.setFlag(row.getFactorFlag());
        item.setDataTime(row.getDataTime());
        item.setDataType(row.getDataType());
        item.setStatType(row.getStatType());
        item.setSampleCount(row.getSampleCount());
        item.setWindowStart(row.getWindowStart());
        item.setWindowEnd(row.getWindowEnd());
        item.setCalculationBasis(row.getCalculationBasis());
        long ageMinutes = Math.max(0, Duration.between(row.getDataTime(), evaluationTime).toMinutes());
        item.setAgeMinutes(ageMinutes);

        if (!row.isEffectiveValid() || effectiveValue < 0) {
            item.setDataStatus("invalid");
            return item;
        }
        if (REALTIME.equals(reportType) && ageMinutes > REALTIME_STALE_MINUTES) {
            item.setDataStatus("stale");
            return item;
        }
        if (DAILY.equals(reportType) && !matchesDailyStatistic(spec.key(), row)) {
            item.setDataStatus("invalid");
            return item;
        }

        double converted = convertConcentration(effectiveValue, sourceUnit, spec.targetUnit());
        double rounded = roundConcentration(converted, spec.targetUnit());
        item.setConcentration(rounded);
        item.setIaqi(calculateIaqi(spec, rounded, reportType));
        item.setDataStatus("valid");
        return item;
    }

    private int calculateIaqi(PollutantSpec spec, double concentration, String reportType) {
        double[] breakpoints = DAILY.equals(reportType) ? spec.dailyBreakpoints() : spec.realtimeBreakpoints();
        if (REALTIME.equals(reportType) && "SO2".equals(spec.key()) && concentration > 800) return 200;
        if (DAILY.equals(reportType) && "O3".equals(spec.key()) && concentration > 800) return 300;
        if (concentration >= breakpoints[breakpoints.length - 1]) return 500;
        for (int i = 1; i < breakpoints.length; i++) {
            if (concentration <= breakpoints[i]) {
                double value = (IAQI_BREAKPOINTS[i] - IAQI_BREAKPOINTS[i - 1])
                        * (concentration - breakpoints[i - 1])
                        / (breakpoints[i] - breakpoints[i - 1]) + IAQI_BREAKPOINTS[i - 1];
                return (int) Math.ceil(value);
            }
        }
        return spec.specialUpperIaqi() == null ? 500 : spec.specialUpperIaqi();
    }

    private boolean matchesDailyStatistic(String key, DeviceDataRtd row) {
        return "O3".equals(key)
                ? "Max8h".equalsIgnoreCase(row.getStatType())
                : "Avg".equalsIgnoreCase(row.getStatType());
    }

    private DeviceDataRtd findLatest(List<String> codes, Map<String, DeviceDataRtd> rows) {
        DeviceDataRtd latest = null;
        for (String code : codes) {
            DeviceDataRtd candidate = rows.get(code);
            if (candidate != null && (latest == null || candidate.getDataTime().isAfter(latest.getDataTime()))) {
                latest = candidate;
            }
        }
        return latest;
    }

    private double convertConcentration(double value, String sourceUnit, String targetUnit) {
        String unit = normalizeUnit(sourceUnit);
        if ("ug/m3".equals(targetUnit)) {
            return unit.contains("ug/m3") ? value : value * 1000.0;
        }
        return unit.contains("ug/m3") ? value / 1000.0 : value;
    }

    private double roundConcentration(double value, String unit) {
        int scale = "mg/m3".equals(unit) ? 1 : 0;
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_EVEN).doubleValue();
    }

    private String normalizeUnit(String unit) {
        return unit == null ? "" : unit.toLowerCase(Locale.ROOT)
                .replace(" ", "").replace("μ", "u").replace("µ", "u").replace("³", "3");
    }

    private void fillCategory(AirQualityIndexAssessment result, int aqi) {
        if (aqi <= 50) setCategory(result, 1, "优", "绿色", "#00E400");
        else if (aqi <= 100) setCategory(result, 2, "良", "黄色", "#FFFF00");
        else if (aqi <= 150) setCategory(result, 3, "轻度污染", "橙色", "#FF7E00");
        else if (aqi <= 200) setCategory(result, 4, "中度污染", "红色", "#FF0000");
        else if (aqi <= 300) setCategory(result, 5, "重度污染", "紫色", "#8F3F97");
        else setCategory(result, 6, "严重污染", "褐红色", "#7E0023");
    }

    private void setCategory(AirQualityIndexAssessment result, int level, String category,
                             String colorName, String colorHex) {
        result.setLevel(level);
        result.setCategory(category);
        result.setColorName(colorName);
        result.setColorHex(colorHex);
    }

    private String calculationBasis(String reportType, AirQualityIndexAssessment result) {
        String indicator = DAILY.equals(reportType)
                ? "SO2、NO2、CO、PM10、PM2.5日平均和O3日最大8小时平均"
                : "SO2、NO2、CO、O3、PM10、PM2.5当前1小时平均";
        String completeness = switch (result.getCompletenessStatus()) {
            case "complete" -> "六项指标完整";
            case "partial_publish" -> "存在缺测，但已知污染物AQI大于100，按完整性要求继续发布";
            default -> "存在缺测且已知污染物AQI不大于100，AQI标记为NA";
        };
        return STANDARD_CODE + "：使用" + indicator
                + "计算IAQI并取最大值；浓度按GB/T 8170修约，IAQI和AQI向上取整；" + completeness;
    }

    private String normalizeReportType(String value) {
        if (value == null || value.isBlank()) return REALTIME;
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (!Set.of(REALTIME, DAILY).contains(normalized)) {
            throw new IllegalArgumentException("不支持的空气质量指数报告类型");
        }
        return normalized;
    }

    private boolean isAmbientAir(Device device) {
        if (device.getMonitoringMode() != null && !device.getMonitoringMode().isBlank()) {
            return "ambient_air".equalsIgnoreCase(device.getMonitoringMode());
        }
        String profile = device.getStandardProfile();
        if (profile != null && !profile.isBlank()) {
            return profile.toLowerCase(Locale.ROOT).startsWith("ambient_air_");
        }
        return "air".equalsIgnoreCase(device.getType());
    }

    private boolean isNormalFlag(String flag) {
        return flag != null && "N".equalsIgnoreCase(flag.trim());
    }

    private Double roundRate(int numerator, int denominator) {
        return Math.round(numerator * 10000.0 / denominator) / 100.0;
    }

    private record PollutantSpec(String key, String name, List<String> codes, String targetUnit,
                                 double[] realtimeBreakpoints, double[] dailyBreakpoints,
                                 Integer specialUpperIaqi) {
    }
}
