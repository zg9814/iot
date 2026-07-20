package com.zhongli.yunwei.dto;

import lombok.Data;

@Data
public class QcMeasurementPoint {
    private String label;
    private Double expectedValue;
    private Double measuredValue;
}
