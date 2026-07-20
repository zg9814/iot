package com.zhongli.yunwei.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class WaterQualityAssessment {
    private Long deviceId;
    private String deviceName;
    private String waterBodyType;
    private String waterBodyTypeName;
    private String standardCode;
    private String targetClass;
    private String currentClass;
    private Integer currentClassRank;
    private String qualitativeStatus;
    private String complianceStatus;
    private Integer evaluatedFactorCount;
    private Integer expectedFactorCount;
    private Double coverageRate;
    private LocalDateTime evaluatedAt;
    private String evaluationBasis;
    private List<String> limitingFactors = new ArrayList<>();
    private List<FactorAssessment> factors = new ArrayList<>();
    private Boolean nutritionApplicable;
    private Double trophicLevelIndex;
    private String nutritionStatus;
    private Integer nutritionFactorCount;
    private Integer nutritionExpectedFactorCount;
    private Double nutritionCoverageRate;
    private String nutritionBasis;
    private List<NutrientAssessment> nutritionFactors = new ArrayList<>();

    @Data
    public static class FactorAssessment {
        private String factorCode;
        private String factorName;
        private String unit;
        private Double value;
        private String flag;
        private LocalDateTime dataTime;
        private Long ageMinutes;
        private Integer expectedIntervalMinutes;
        private String dataStatus;
        private String waterClass;
        private Integer classRank;
        private Double targetLower;
        private Double targetUpper;
        private Boolean meetsTarget;
    }

    @Data
    public static class NutrientAssessment {
        private String factorCode;
        private String factorName;
        private String unit;
        private Double value;
        private String flag;
        private LocalDateTime dataTime;
        private Long ageMinutes;
        private String dataStatus;
        private Double calculationValue;
        private String calculationUnit;
        private Double parameterIndex;
        private Double normalizedWeight;
    }
}
