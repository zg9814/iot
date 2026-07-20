package com.zhongli.yunwei.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class DeviceOperationRecoveryRequest {
    private Long qcRecordId;
    private LocalDateTime actualEnd;
    private String remark;
}
