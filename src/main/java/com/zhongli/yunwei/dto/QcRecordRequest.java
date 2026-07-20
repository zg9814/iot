package com.zhongli.yunwei.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class QcRecordRequest {
    private Long deviceId;
    private Long taskId;
    private String planCode;
    private String factorCode;
    private LocalDateTime performedAt;
    private Double expectedValue;
    private Double measuredValue;
    private Double acceptanceLower;
    private Double acceptanceUpper;
    private Double checkUpperLimit;
    private String result;
    private List<QcMeasurementPoint> points;
    private String correctiveAction;
    private String retestResult;
    private String remark;
}
