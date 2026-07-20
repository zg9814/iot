package com.zhongli.yunwei.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class AirQualityIndexAssessment {
    private Long deviceId;
    private String deviceName;
    private String standardCode;
    private String reportType;
    private String reportTypeName;
    private LocalDateTime evaluatedAt;
    private Integer aqi;
    private Boolean publishable;
    private Integer level;
    private String category;
    private String colorName;
    private String colorHex;
    private Integer validFactorCount;
    private Integer expectedFactorCount;
    private Double coverageRate;
    private String completenessStatus;
    private String calculationBasis;
    private List<String> primaryPollutants = new ArrayList<>();
    private List<String> missingFactors = new ArrayList<>();
    private List<FactorIndex> factors = new ArrayList<>();

    @Data
    public static class FactorIndex {
        private String factorCode;
        private String factorName;
        private Double sourceValue;
        private String sourceUnit;
        private Double concentration;
        private String concentrationUnit;
        private Integer iaqi;
        private String dataStatus;
        private String flag;
        private LocalDateTime dataTime;
        private Long ageMinutes;
        private String dataType;
        private String statType;
        private Integer sampleCount;
        private LocalDateTime windowStart;
        private LocalDateTime windowEnd;
        private String calculationBasis;
    }
}
