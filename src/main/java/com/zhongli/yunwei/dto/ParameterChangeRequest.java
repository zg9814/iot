package com.zhongli.yunwei.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ParameterChangeRequest {
    private Long deviceId;
    private Long taskId;
    private Long qcRecordId;
    private String factorCode;
    private String parameterName;
    private String parameterUnit;
    private String beforeValue;
    private String afterValue;
    private String reason;
    private LocalDateTime changedAt;
    private String remark;
}
