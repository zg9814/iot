package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhongli.yunwei.dto.WaterQualityAssessment;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.entity.DeviceFactor;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.entity.MonitoringStandardRule;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.DeviceFactorMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import com.zhongli.yunwei.mapper.MonitoringStandardRuleMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class WaterQualityAssessmentService {

    private static final List<String> CORE_EVALUATION_CODES =
            List.of("w01001", "w01009", "w01019", "w21003", "w21011");
    private static final String OPTIONAL_COD = "w01018";
    private static final String RIVER_PROFILE_PREFIX = "surface_water_river_";
    private static final String LAKE_PROFILE_PREFIX = "surface_water_lake_reservoir_";
    private static final Set<String> LAKE_BODY_TYPES = Set.of("lake", "reservoir");
    private static final List<NutrientSpec> NUTRIENT_SPECS = List.of(
            new NutrientSpec("chla", "w01016", "叶绿素a", "mg/m3", 1.0, 240),
            new NutrientSpec("tp", "w21011", "总磷", "mg/L", 0.7056, 240),
            new NutrientSpec("tn", "w21001", "总氮", "mg/L", 0.6724, 240),
            new NutrientSpec("sd", "water_sd", "透明度", "m", 0.6889, 1440),
            new NutrientSpec("codmn", "w01019", "高锰酸盐指数", "mg/L", 0.6889, 240));

    @Autowired
    private DeviceMapper deviceMapper;
    @Autowired
    private DeviceDataRtdMapper rtdMapper;
    @Autowired
    private DeviceFactorMapper deviceFactorMapper;
    @Autowired
    private FactorMapper factorMapper;
    @Autowired
    private MonitoringStandardRuleMapper standardRuleMapper;

    public WaterQualityAssessment assess(Long deviceId) {
        return assess(deviceId, LocalDateTime.now());
    }

    WaterQualityAssessment assess(Long deviceId, LocalDateTime evaluationTime) {
        Device device = deviceMapper.selectById(deviceId);
        if (device == null) throw new IllegalArgumentException("设备不存在");
        if (!isSurfaceWater(device)) throw new IllegalArgumentException("该设备不是地表水监测设备");
        if (device.getStandardProfile() == null || device.getStandardProfile().isBlank()) {
            throw new IllegalArgumentException("设备未配置地表水目标类别");
        }

        String waterBodyType = normalizeWaterBodyType(device.getWaterBodyType());
        boolean nutritionApplicable = LAKE_BODY_TYPES.contains(waterBodyType);
        String profilePrefix = nutritionApplicable ? LAKE_PROFILE_PREFIX : RIVER_PROFILE_PREFIX;
        if (!device.getStandardProfile().startsWith(profilePrefix)) {
            throw new IllegalArgumentException("设备标准档案与水体类型不匹配");
        }

        List<MonitoringStandardRule> allRules = standardRuleMapper.selectList(
                new LambdaQueryWrapper<MonitoringStandardRule>()
                        .eq(MonitoringStandardRule::getEnabled, 1)
                        .eq(MonitoringStandardRule::getMonitoringMode, "surface_water")
                        .eq(MonitoringStandardRule::getDataType, "hourly")
                        .eq(MonitoringStandardRule::getStatType, "Avg"));
        List<MonitoringStandardRule> rules = allRules.stream()
                .filter(rule -> rule.getProfileCode() != null && rule.getProfileCode().startsWith(profilePrefix))
                .toList();
        Map<String, Map<Integer, Threshold>> thresholds = buildThresholds(rules);
        if (thresholds.isEmpty()) throw new IllegalStateException("地表水评价规则未初始化");

        int targetRank = rules.stream()
                .filter(rule -> device.getStandardProfile().equals(rule.getProfileCode()))
                .map(MonitoringStandardRule::getStandardLevel)
                .mapToInt(this::parseClassRank)
                .filter(rank -> rank >= 1 && rank <= 5)
                .findFirst().orElseThrow(() -> new IllegalArgumentException("设备目标类别无有效规则"));

        List<DeviceFactor> configured = deviceFactorMapper.selectList(
                new LambdaQueryWrapper<DeviceFactor>()
                        .eq(DeviceFactor::getDeviceId, deviceId)
                        .eq(DeviceFactor::getEnabled, 1));
        LinkedHashSet<String> expectedCodes = new LinkedHashSet<>(CORE_EVALUATION_CODES);
        if (configured.stream().anyMatch(item -> OPTIONAL_COD.equals(item.getFactorCode()))) {
            expectedCodes.add(OPTIONAL_COD);
        }
        expectedCodes.removeIf(code -> !thresholds.containsKey(code));

        LinkedHashSet<String> queryCodes = new LinkedHashSet<>(expectedCodes);
        configured.stream().map(DeviceFactor::getFactorCode).filter(code -> code != null && !code.isBlank())
                .forEach(queryCodes::add);
        if (nutritionApplicable) NUTRIENT_SPECS.forEach(spec -> queryCodes.add(spec.defaultCode()));

        List<DeviceDataRtd> rows = rtdMapper.selectList(new LambdaQueryWrapper<DeviceDataRtd>()
                .eq(DeviceDataRtd::getDeviceId, deviceId)
                .in(DeviceDataRtd::getFactorCode, queryCodes)
                .eq(DeviceDataRtd::getDataType, "hourly")
                .eq(DeviceDataRtd::getStatType, "Avg")
                .ge(DeviceDataRtd::getDataTime, evaluationTime.minusHours(48))
                .le(DeviceDataRtd::getDataTime, evaluationTime)
                .orderByDesc(DeviceDataRtd::getDataTime)
                .orderByDesc(DeviceDataRtd::getId));
        Map<String, DeviceDataRtd> latestByFactor = new LinkedHashMap<>();
        for (DeviceDataRtd row : rows) latestByFactor.putIfAbsent(row.getFactorCode(), row);

        Map<String, Factor> factorMap = new HashMap<>();
        for (Factor factor : factorMapper.selectList(
                new LambdaQueryWrapper<Factor>().in(Factor::getCode, queryCodes))) {
            factorMap.put(factor.getCode(), factor);
        }

        WaterQualityAssessment result = new WaterQualityAssessment();
        result.setDeviceId(deviceId);
        result.setDeviceName(device.getName());
        result.setWaterBodyType(waterBodyType);
        result.setWaterBodyTypeName(waterBodyTypeName(waterBodyType));
        result.setStandardCode("GB 3838-2002");
        result.setTargetClass(className(targetRank));
        result.setExpectedFactorCount(expectedCodes.size());
        result.setEvaluatedAt(evaluationTime);
        result.setNutritionApplicable(nutritionApplicable);
        result.setEvaluationBasis(evaluationBasis(waterBodyType));

        assessWaterClass(result, expectedCodes, factorMap, latestByFactor, thresholds, targetRank, evaluationTime);
        if (nutritionApplicable) {
            assessNutrition(result, configured, factorMap, latestByFactor, evaluationTime);
        }
        return result;
    }

    private void assessWaterClass(WaterQualityAssessment result,
                                  Set<String> expectedCodes,
                                  Map<String, Factor> factorMap,
                                  Map<String, DeviceDataRtd> latestByFactor,
                                  Map<String, Map<Integer, Threshold>> thresholds,
                                  int targetRank,
                                  LocalDateTime evaluationTime) {
        int overallRank = 0;
        int evaluatedCount = 0;
        Map<String, Integer> evaluatedRanks = new HashMap<>();
        List<String> orderedCodes = new ArrayList<>(expectedCodes);
        orderedCodes.sort(Comparator.naturalOrder());
        for (String code : orderedCodes) {
            Factor factor = factorMap.get(code);
            DeviceDataRtd row = latestByFactor.get(code);
            WaterQualityAssessment.FactorAssessment item = new WaterQualityAssessment.FactorAssessment();
            item.setFactorCode(code);
            item.setFactorName(factor == null ? code : factor.getName());
            item.setUnit(factor == null ? "" : factor.getUnit());
            item.setExpectedIntervalMinutes(expectedIntervalMinutes(code));
            Threshold target = thresholds.getOrDefault(code, Map.of()).get(targetRank);
            if (target != null) {
                item.setTargetLower(target.lower());
                item.setTargetUpper(target.upper());
            }

            String status = fillMeasurement(item, row, evaluationTime, item.getExpectedIntervalMinutes());
            if ("valid".equals(status)) {
                int rank = evaluateFactorClass(row.effectiveValue(), thresholds.get(code));
                item.setClassRank(rank);
                item.setWaterClass(className(rank));
                item.setMeetsTarget(rank <= targetRank);
                evaluatedRanks.put(code, rank);
                overallRank = Math.max(overallRank, rank);
                evaluatedCount++;
            }
            result.getFactors().add(item);
        }

        result.setEvaluatedFactorCount(evaluatedCount);
        result.setCoverageRate(rate(evaluatedCount, expectedCodes.size()));
        if (evaluatedCount == 0) {
            result.setComplianceStatus("no_data");
            result.setQualitativeStatus("暂无有效评价数据");
            return;
        }

        result.setCurrentClassRank(overallRank);
        result.setCurrentClass(className(overallRank));
        result.setQualitativeStatus(qualitativeStatus(overallRank));
        result.setComplianceStatus(overallRank <= targetRank ? "compliant" : "non_compliant");
        for (Map.Entry<String, Integer> entry : evaluatedRanks.entrySet()) {
            if (entry.getValue() != overallRank) continue;
            Factor factor = factorMap.get(entry.getKey());
            result.getLimitingFactors().add(factor == null ? entry.getKey() : factor.getName());
        }
        result.getLimitingFactors().sort(String::compareTo);
    }

    private void assessNutrition(WaterQualityAssessment result,
                                 List<DeviceFactor> configured,
                                 Map<String, Factor> factorMap,
                                 Map<String, DeviceDataRtd> latestByFactor,
                                 LocalDateTime evaluationTime) {
        List<NutrientWork> valid = new ArrayList<>();
        for (NutrientSpec spec : NUTRIENT_SPECS) {
            String code = resolveNutrientCode(spec, configured, factorMap);
            Factor factor = factorMap.get(code);
            DeviceDataRtd row = latestByFactor.get(code);
            WaterQualityAssessment.NutrientAssessment item = new WaterQualityAssessment.NutrientAssessment();
            item.setFactorCode(code);
            item.setFactorName(factor == null ? spec.name() : factor.getName());
            item.setUnit(factor == null ? defaultRawUnit(spec.key()) : factor.getUnit());
            String status = fillNutrientMeasurement(item, row, evaluationTime, spec.expectedIntervalMinutes());
            if ("valid".equals(status)) {
                double calculationValue = normalizeNutrientValue(spec.key(), row.effectiveValue(), item.getUnit());
                if (calculationValue <= 0 || !Double.isFinite(calculationValue)) {
                    item.setDataStatus("invalid");
                } else {
                    double index = nutrientIndex(spec.key(), calculationValue);
                    item.setCalculationValue(round(calculationValue, 4));
                    item.setCalculationUnit(spec.calculationUnit());
                    item.setParameterIndex(round(index, 2));
                    valid.add(new NutrientWork(item, spec.correlationSquared(), index));
                }
            }
            result.getNutritionFactors().add(item);
        }

        result.setNutritionExpectedFactorCount(NUTRIENT_SPECS.size());
        result.setNutritionFactorCount(valid.size());
        result.setNutritionCoverageRate(rate(valid.size(), NUTRIENT_SPECS.size()));
        result.setNutritionBasis("地表水环境质量评价办法（试行）：湖库采用综合营养状态指数 TLI(Σ)，以叶绿素a为基准，按实际有效项目的相关系数平方重新归一化权重；当前结果使用最新有效小时值，仅作运行趋势判断，正式时段评价应采用规定时段算术平均值");
        if (valid.isEmpty()) {
            result.setNutritionStatus("暂无有效营养评价数据");
            return;
        }

        double weightTotal = valid.stream().mapToDouble(NutrientWork::correlationSquared).sum();
        double totalIndex = 0;
        for (NutrientWork work : valid) {
            double weight = work.correlationSquared() / weightTotal;
            work.item().setNormalizedWeight(round(weight, 4));
            totalIndex += weight * work.index();
        }
        totalIndex = Math.max(0, Math.min(100, totalIndex));
        result.setTrophicLevelIndex(round(totalIndex, 2));
        result.setNutritionStatus(nutritionStatus(totalIndex));
    }

    private String fillMeasurement(WaterQualityAssessment.FactorAssessment item,
                                   DeviceDataRtd row,
                                   LocalDateTime evaluationTime,
                                   int expectedIntervalMinutes) {
        if (row == null) {
            item.setDataStatus("no_data");
            return "no_data";
        }
        item.setValue(row.effectiveValue());
        item.setFlag(row.getFactorFlag());
        item.setDataTime(row.getDataTime());
        long age = Math.max(0, Duration.between(row.getDataTime(), evaluationTime).toMinutes());
        item.setAgeMinutes(age);
        String status = measurementStatus(row, age, expectedIntervalMinutes);
        item.setDataStatus(status);
        return status;
    }

    private String fillNutrientMeasurement(WaterQualityAssessment.NutrientAssessment item,
                                           DeviceDataRtd row,
                                           LocalDateTime evaluationTime,
                                           int expectedIntervalMinutes) {
        if (row == null) {
            item.setDataStatus("no_data");
            return "no_data";
        }
        item.setValue(row.effectiveValue());
        item.setFlag(row.getFactorFlag());
        item.setDataTime(row.getDataTime());
        long age = Math.max(0, Duration.between(row.getDataTime(), evaluationTime).toMinutes());
        item.setAgeMinutes(age);
        String status = measurementStatus(row, age, expectedIntervalMinutes);
        item.setDataStatus(status);
        return status;
    }

    private String measurementStatus(DeviceDataRtd row, long age, int expectedIntervalMinutes) {
        if (!row.isEffectiveValid()) {
            return "invalid";
        }
        return age > Math.round(expectedIntervalMinutes * 1.5) ? "stale" : "valid";
    }

    private String resolveNutrientCode(NutrientSpec spec,
                                       List<DeviceFactor> configured,
                                       Map<String, Factor> factorMap) {
        if (!"sd".equals(spec.key())) return spec.defaultCode();
        if (factorMap.containsKey(spec.defaultCode())) return spec.defaultCode();
        for (DeviceFactor deviceFactor : configured) {
            Factor factor = factorMap.get(deviceFactor.getFactorCode());
            if (factor != null && factor.getName() != null && factor.getName().contains("透明度")) {
                return deviceFactor.getFactorCode();
            }
        }
        return spec.defaultCode();
    }

    private double normalizeNutrientValue(String key, double value, String unit) {
        String normalizedUnit = unit == null ? "" : unit.toLowerCase(Locale.ROOT)
                .replace(" ", "").replace("μ", "u").replace("³", "3");
        if ("chla".equals(key)) {
            if (normalizedUnit.contains("ug/l") || normalizedUnit.contains("mg/m3")) return value;
            return value * 1000.0;
        }
        if ("sd".equals(key)) {
            if (normalizedUnit.equals("cm")) return value / 100.0;
            if (normalizedUnit.equals("mm")) return value / 1000.0;
        }
        return value;
    }

    private double nutrientIndex(String key, double value) {
        return switch (key) {
            case "chla" -> 10 * (2.5 + 1.086 * Math.log(value));
            case "tp" -> 10 * (9.436 + 1.624 * Math.log(value));
            case "tn" -> 10 * (5.453 + 1.694 * Math.log(value));
            case "sd" -> 10 * (5.118 - 1.94 * Math.log(value));
            case "codmn" -> 10 * (0.109 + 2.661 * Math.log(value));
            default -> throw new IllegalArgumentException("不支持的营养评价因子");
        };
    }

    private String nutritionStatus(double index) {
        if (index < 30) return "贫营养";
        if (index <= 50) return "中营养";
        if (index <= 60) return "轻度富营养";
        if (index <= 70) return "中度富营养";
        return "重度富营养";
    }

    private Map<String, Map<Integer, Threshold>> buildThresholds(List<MonitoringStandardRule> rules) {
        Map<String, Map<Integer, ThresholdBuilder>> builders = new HashMap<>();
        for (MonitoringStandardRule rule : rules) {
            int rank = parseClassRank(rule.getStandardLevel());
            if (rank < 1 || rank > 5 || rule.getThreshold() == null) continue;
            ThresholdBuilder builder = builders
                    .computeIfAbsent(rule.getFactorCode(), ignored -> new HashMap<>())
                    .computeIfAbsent(rank, ignored -> new ThresholdBuilder());
            if ("lower".equalsIgnoreCase(rule.getAlarmType())) builder.lower = rule.getThreshold();
            if ("upper".equalsIgnoreCase(rule.getAlarmType())) builder.upper = rule.getThreshold();
        }
        Map<String, Map<Integer, Threshold>> result = new HashMap<>();
        for (Map.Entry<String, Map<Integer, ThresholdBuilder>> factorEntry : builders.entrySet()) {
            Map<Integer, Threshold> byClass = new HashMap<>();
            for (Map.Entry<Integer, ThresholdBuilder> classEntry : factorEntry.getValue().entrySet()) {
                byClass.put(classEntry.getKey(), new Threshold(
                        classEntry.getValue().lower, classEntry.getValue().upper));
            }
            result.put(factorEntry.getKey(), byClass);
        }
        return result;
    }

    private int evaluateFactorClass(double value, Map<Integer, Threshold> byClass) {
        if (byClass == null) return 6;
        for (int rank = 1; rank <= 5; rank++) {
            Threshold threshold = byClass.get(rank);
            if (threshold != null && threshold.matches(value)) return rank;
        }
        return 6;
    }

    private int parseClassRank(String level) {
        if (level == null) return 0;
        String value = level.trim().toUpperCase(Locale.ROOT);
        if (value.startsWith("III")) return 3;
        if (value.startsWith("II")) return 2;
        if (value.startsWith("IV")) return 4;
        if (value.startsWith("V")) return 5;
        if (value.startsWith("I")) return 1;
        return 0;
    }

    private String className(int rank) {
        return switch (rank) {
            case 1 -> "I类";
            case 2 -> "II类";
            case 3 -> "III类";
            case 4 -> "IV类";
            case 5 -> "V类";
            default -> "劣V类";
        };
    }

    private String qualitativeStatus(int rank) {
        return switch (rank) {
            case 1, 2 -> "优";
            case 3 -> "良好";
            case 4 -> "轻度污染";
            case 5 -> "中度污染";
            default -> "重度污染";
        };
    }

    private int expectedIntervalMinutes(String factorCode) {
        return Set.of("w01001", "w01009").contains(factorCode) ? 60 : 240;
    }

    private String normalizeWaterBodyType(String value) {
        if (value == null || value.isBlank()) return "river";
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (!Set.of("river", "lake", "reservoir", "river_reservoir").contains(normalized)) {
            throw new IllegalArgumentException("不支持的水体类型");
        }
        return normalized;
    }

    private String waterBodyTypeName(String value) {
        return switch (value) {
            case "lake" -> "湖泊";
            case "reservoir" -> "水库";
            case "river_reservoir" -> "河流型水库";
            default -> "河流";
        };
    }

    private String evaluationBasis(String waterBodyType) {
        String prefix = "GB 3838-2002、地表水环境质量评价办法（试行）：";
        if (LAKE_BODY_TYPES.contains(waterBodyType)) {
            return prefix + "湖库单点水质类别采用单因子评价，最差参评因子决定总体类别，总磷采用湖库限值；总氮不参与水质类别定类，单独用于营养状态评价。当前结果使用最新有效小时值，仅作运行趋势判断";
        }
        String typeText = "river_reservoir".equals(waterBodyType) ? "河流型水库按河流" : "河流断面";
        return prefix + typeText + "采用单因子评价，最差参评因子决定总体类别；水温、电导率、浊度不参与评价，总氮不参与河流类别评价。当前结果使用最新有效小时值，仅作运行趋势判断";
    }

    private boolean isSurfaceWater(Device device) {
        if ("surface_water".equalsIgnoreCase(device.getMonitoringMode())) return true;
        return (device.getMonitoringMode() == null || device.getMonitoringMode().isBlank())
                && "water".equalsIgnoreCase(device.getType());
    }

    private String normalizeFlag(String flag) {
        return flag == null ? "" : flag.trim();
    }

    private Double rate(int numerator, int denominator) {
        if (denominator <= 0) return null;
        return Math.round(numerator * 10000.0 / denominator) / 100.0;
    }

    private Double round(double value, int scale) {
        double multiplier = Math.pow(10, scale);
        return Math.round(value * multiplier) / multiplier;
    }

    private String defaultRawUnit(String key) {
        return "sd".equals(key) ? "m" : "mg/L";
    }

    private record Threshold(Double lower, Double upper) {
        private boolean matches(double value) {
            return (lower == null || value >= lower) && (upper == null || value <= upper);
        }
    }

    private record NutrientSpec(String key, String defaultCode, String name, String calculationUnit,
                                double correlationSquared, int expectedIntervalMinutes) {
    }

    private record NutrientWork(WaterQualityAssessment.NutrientAssessment item,
                                double correlationSquared, double index) {
    }

    private static final class ThresholdBuilder {
        private Double lower;
        private Double upper;
    }
}
