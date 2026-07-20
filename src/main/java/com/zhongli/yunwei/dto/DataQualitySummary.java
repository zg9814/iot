package com.zhongli.yunwei.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
public class DataQualitySummary {
    private Long deviceId;
    private String deviceName;
    private String dataType;
    private LocalDateTime windowStart;
    private LocalDateTime windowEnd;
    private Integer expectedBuckets;
    private Integer receivedBuckets;
    private Integer expectedFactorCount;
    private Double completenessRate;
    private Double factorCoverageRate;
    private Long totalValues;
    private Long validValues;
    private Double validityRate;
    private LocalDateTime latestDataTime;
    private Long delayMinutes;
    private String freshnessStatus;
    private String overallStatus;
    private String qualityBasis;
    private Map<String, Long> flagCounts = new LinkedHashMap<>();
    private Map<String, Long> reviewStatusCounts = new LinkedHashMap<>();
    private List<FactorQuality> factors = new ArrayList<>();

    @Data
    public static class FactorQuality {
        private String factorCode;
        private String factorName;
        private Integer receivedBuckets;
        private Integer expectedBuckets;
        private Integer expectedIntervalMinutes;
        private String requirementSource;
        private Double completenessRate;
        private Long totalValues;
        private Long validValues;
        private Double validityRate;
        private LocalDateTime latestDataTime;
        private Long delayMinutes;
        private String freshnessStatus;
        private Map<String, Long> flagCounts = new LinkedHashMap<>();
        private Map<String, Long> reviewStatusCounts = new LinkedHashMap<>();
    }
}
