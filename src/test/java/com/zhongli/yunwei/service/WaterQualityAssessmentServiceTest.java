package com.zhongli.yunwei.service;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class WaterQualityAssessmentServiceTest {

    private static final Map<String, double[]> UPPER_LIMITS = Map.of(
            "w01019", new double[]{2, 4, 6, 10, 15},
            "w01018", new double[]{15, 15, 20, 30, 40},
            "w21003", new double[]{0.15, 0.5, 1.0, 1.5, 2.0},
            "w21011", new double[]{0.02, 0.1, 0.2, 0.3, 0.4});
    private static final double[] DO_LIMITS = {7.5, 6, 5, 3, 2};

    @Mock
    private DeviceMapper deviceMapper;
    @Mock
    private DeviceDataRtdMapper rtdMapper;
    @Mock
    private DeviceFactorMapper deviceFactorMapper;
    @Mock
    private FactorMapper factorMapper;
    @Mock
    private MonitoringStandardRuleMapper standardRuleMapper;
    @InjectMocks
    private WaterQualityAssessmentService service;

    private Device device;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        now = LocalDateTime.of(2026, 7, 16, 12, 0);
        device = new Device();
        device.setId(1L);
        device.setName("河流断面站");
        device.setMonitoringMode("surface_water");
        device.setWaterBodyType("river");
        device.setStandardProfile("surface_water_river_iii");
        when(deviceMapper.selectById(1L)).thenReturn(device);
        when(standardRuleMapper.selectList(any())).thenReturn(allRules());
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of());
        when(factorMapper.selectList(any())).thenReturn(factors());
    }

    @Test
    void worstSingleFactorDeterminesTheOverallClass() {
        when(rtdMapper.selectList(any())).thenReturn(List.of(
                row("w01001", 7.0, "N", 10),
                row("w01009", 6.0, "N", 10),
                row("w01019", 5.0, "N", 30),
                row("w21003", 0.8, "N", 30),
                row("w21011", 0.15, "N", 30)));

        WaterQualityAssessment result = service.assess(1L, now);

        assertEquals("III类", result.getCurrentClass());
        assertEquals("良好", result.getQualitativeStatus());
        assertEquals("compliant", result.getComplianceStatus());
        assertEquals(5, result.getEvaluatedFactorCount());
        assertEquals(100.0, result.getCoverageRate());
        assertTrue(result.getLimitingFactors().contains("氨氮"));
    }

    @Test
    void lowDissolvedOxygenMakesTargetClassNonCompliant() {
        when(rtdMapper.selectList(any())).thenReturn(List.of(row("w01009", 4.0, "N", 10)));

        WaterQualityAssessment result = service.assess(1L, now);

        assertEquals("IV类", result.getCurrentClass());
        assertEquals("轻度污染", result.getQualitativeStatus());
        assertEquals("non_compliant", result.getComplianceStatus());
        WaterQualityAssessment.FactorAssessment oxygen = factor(result, "w01009");
        assertEquals(5.0, oxygen.getTargetLower());
        assertFalse(oxygen.getMeetsTarget());
    }

    @Test
    void phOutsideSixToNineIsWorseThanClassFive() {
        when(rtdMapper.selectList(any())).thenReturn(List.of(row("w01001", 9.1, "N", 10)));

        WaterQualityAssessment result = service.assess(1L, now);

        assertEquals("劣V类", result.getCurrentClass());
        assertEquals("重度污染", result.getQualitativeStatus());
        assertEquals(6, result.getCurrentClassRank());
    }

    @Test
    void staleOrInvalidMeasurementsDoNotParticipate() {
        when(rtdMapper.selectList(any())).thenReturn(List.of(
                row("w01001", 7.0, "N", 91),
                row("w01009", 6.5, "D", 10)));

        WaterQualityAssessment result = service.assess(1L, now);

        assertEquals("no_data", result.getComplianceStatus());
        assertEquals("stale", factor(result, "w01001").getDataStatus());
        assertEquals("invalid", factor(result, "w01009").getDataStatus());
        assertEquals(0, result.getEvaluatedFactorCount());
    }

    @Test
    void supervisorInvalidationOverridesNormalWaterDeviceFlag() {
        DeviceDataRtd reviewedInvalid = row("w01001", 7.0, "N", 10);
        reviewedInvalid.setReviewStatus("invalid");
        when(rtdMapper.selectList(any())).thenReturn(List.of(reviewedInvalid));

        WaterQualityAssessment result = service.assess(1L, now);

        assertEquals("invalid", factor(result, "w01001").getDataStatus());
        assertEquals(0, result.getEvaluatedFactorCount());
    }

    @Test
    void configuredCodIsIncludedAsAnXFactor() {
        DeviceFactor cod = new DeviceFactor();
        cod.setDeviceId(1L);
        cod.setFactorCode("w01018");
        cod.setEnabled(1);
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of(cod));
        when(rtdMapper.selectList(any())).thenReturn(List.of(row("w01018", 25.0, "N", 30)));

        WaterQualityAssessment result = service.assess(1L, now);

        assertEquals(6, result.getExpectedFactorCount());
        assertEquals("IV类", result.getCurrentClass());
        assertTrue(result.getLimitingFactors().contains("化学需氧量"));
    }

    @Test
    void referenceParametersAreNotAddedToRiverAssessment() {
        DeviceFactor waterTemperature = new DeviceFactor();
        waterTemperature.setDeviceId(1L);
        waterTemperature.setFactorCode("w01010");
        waterTemperature.setEnabled(1);
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of(waterTemperature));
        when(rtdMapper.selectList(any())).thenReturn(List.of());

        WaterQualityAssessment result = service.assess(1L, now);

        assertEquals(5, result.getExpectedFactorCount());
        assertTrue(result.getFactors().stream().noneMatch(item -> "w01010".equals(item.getFactorCode())));
        assertTrue(result.getEvaluationBasis().contains("总氮不参与河流类别评价"));
    }

    @Test
    void lakeUsesLakeTotalPhosphorusLimitsAndCalculatesTli() {
        device.setWaterBodyType("lake");
        device.setStandardProfile("surface_water_lake_reservoir_iii");
        when(rtdMapper.selectList(any())).thenReturn(List.of(
                row("w21011", 0.08, "N", 30),
                row("w01016", 0.01, "N", 30),
                row("w21001", 1.0, "N", 30),
                row("water_sd", 1.0, "N", 30),
                row("w01019", 5.0, "N", 30)));

        WaterQualityAssessment result = service.assess(1L, now);

        assertEquals("湖泊", result.getWaterBodyTypeName());
        assertEquals("IV类", result.getCurrentClass());
        assertEquals(0.05, factor(result, "w21011").getTargetUpper());
        assertTrue(result.getNutritionApplicable());
        assertEquals(5, result.getNutritionFactorCount());
        assertEquals(100.0, result.getNutritionCoverageRate());
        assertTrue(result.getTrophicLevelIndex() > 50 && result.getTrophicLevelIndex() <= 60);
        assertEquals("轻度富营养", result.getNutritionStatus());
        WaterQualityAssessment.NutrientAssessment chlorophyll = nutrient(result, "w01016");
        assertEquals(10.0, chlorophyll.getCalculationValue());
        assertEquals("mg/m3", chlorophyll.getCalculationUnit());
        double weightSum = result.getNutritionFactors().stream()
                .map(WaterQualityAssessment.NutrientAssessment::getNormalizedWeight)
                .mapToDouble(value -> value == null ? 0 : value)
                .sum();
        assertTrue(Math.abs(weightSum - 1.0) < 0.001);
    }

    @Test
    void riverDoesNotCalculateLakeNutritionStatus() {
        when(rtdMapper.selectList(any())).thenReturn(List.of(row("w21001", 1.0, "N", 30)));

        WaterQualityAssessment result = service.assess(1L, now);

        assertFalse(result.getNutritionApplicable());
        assertNull(result.getTrophicLevelIndex());
        assertTrue(result.getNutritionFactors().isEmpty());
    }

    @Test
    void waterBodyTypeMustMatchTheSelectedProfileFamily() {
        device.setWaterBodyType("reservoir");
        device.setStandardProfile("surface_water_river_iii");

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class, () -> service.assess(1L, now));

        assertEquals("设备标准档案与水体类型不匹配", error.getMessage());
    }

    private WaterQualityAssessment.FactorAssessment factor(WaterQualityAssessment result, String code) {
        return result.getFactors().stream()
                .filter(item -> code.equals(item.getFactorCode()))
                .findFirst().orElseThrow();
    }

    private WaterQualityAssessment.NutrientAssessment nutrient(WaterQualityAssessment result, String code) {
        return result.getNutritionFactors().stream()
                .filter(item -> code.equals(item.getFactorCode()))
                .findFirst().orElseThrow();
    }

    private DeviceDataRtd row(String code, double value, String flag, long ageMinutes) {
        DeviceDataRtd row = new DeviceDataRtd();
        row.setId((long) (100 + ageMinutes));
        row.setDeviceId(1L);
        row.setFactorCode(code);
        row.setFactorValue(value);
        row.setFactorFlag(flag);
        row.setDataType("hourly");
        row.setStatType("Avg");
        row.setDataTime(now.minusMinutes(ageMinutes));
        return row;
    }

    private List<MonitoringStandardRule> allRules() {
        List<MonitoringStandardRule> rules = new ArrayList<>();
        for (int rank = 1; rank <= 5; rank++) {
            addRules(rules, profile(rank), rank, UPPER_LIMITS.get("w21011")[rank - 1]);
            double[] lakeTp = {0.01, 0.025, 0.05, 0.1, 0.2};
            addRules(rules, lakeProfile(rank), rank, lakeTp[rank - 1]);
        }
        return rules;
    }

    private void addRules(List<MonitoringStandardRule> rules, String profile, int rank, double totalPhosphorus) {
        String level = level(rank);
        rules.add(rule(profile, level, "w01001", "lower", 6));
        rules.add(rule(profile, level, "w01001", "upper", 9));
        rules.add(rule(profile, level, "w01009", "lower", DO_LIMITS[rank - 1]));
        for (Map.Entry<String, double[]> entry : UPPER_LIMITS.entrySet()) {
            double threshold = "w21011".equals(entry.getKey())
                    ? totalPhosphorus : entry.getValue()[rank - 1];
            rules.add(rule(profile, level, entry.getKey(), "upper", threshold));
        }
    }

    private MonitoringStandardRule rule(String profile, String level, String code,
                                        String alarmType, double threshold) {
        MonitoringStandardRule rule = new MonitoringStandardRule();
        rule.setProfileCode(profile);
        rule.setMonitoringMode("surface_water");
        rule.setStandardCode("GB 3838-2002");
        rule.setStandardLevel(level);
        rule.setFactorCode(code);
        rule.setDataType("hourly");
        rule.setStatType("Avg");
        rule.setAlarmType(alarmType);
        rule.setThreshold(threshold);
        rule.setEnabled(1);
        return rule;
    }

    private List<Factor> factors() {
        return List.of(
                factor("w01001", "pH", ""), factor("w01009", "溶解氧", "mg/L"),
                factor("w01019", "高锰酸盐指数", "mg/L"), factor("w21003", "氨氮", "mg/L"),
                factor("w21011", "总磷", "mg/L"), factor("w01018", "化学需氧量", "mg/L"),
                factor("w21001", "总氮", "mg/L"), factor("w01016", "叶绿素a", "mg/L"),
                factor("water_sd", "透明度（扩展采集项）", "m"));
    }

    private Factor factor(String code, String name, String unit) {
        Factor factor = new Factor();
        factor.setCode(code);
        factor.setName(name);
        factor.setUnit(unit);
        return factor;
    }

    private String level(int rank) {
        return switch (rank) {
            case 1 -> "I类";
            case 2 -> "II类";
            case 3 -> "III类";
            case 4 -> "IV类";
            default -> "V类";
        };
    }

    private String profile(int rank) {
        return switch (rank) {
            case 1 -> "surface_water_river_i";
            case 2 -> "surface_water_river_ii";
            case 3 -> "surface_water_river_iii";
            case 4 -> "surface_water_river_iv";
            default -> "surface_water_river_v";
        };
    }

    private String lakeProfile(int rank) {
        return switch (rank) {
            case 1 -> "surface_water_lake_reservoir_i";
            case 2 -> "surface_water_lake_reservoir_ii";
            case 3 -> "surface_water_lake_reservoir_iii";
            case 4 -> "surface_water_lake_reservoir_iv";
            default -> "surface_water_lake_reservoir_v";
        };
    }
}
