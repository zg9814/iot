package com.zhongli.yunwei.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class QcPlan {
    private String code;
    private String name;
    private String monitoringMode;
    private String standardCode;
    private String qcType;
    private List<String> factorCodes;
    private Integer frequencyHours;
    private Integer minIntervalHours;
    private String comparisonMode;
    private Double acceptanceLower;
    private Double acceptanceUpper;
    private String metricUnit;
    private String acceptanceDescription;
    private String applicability;
}
