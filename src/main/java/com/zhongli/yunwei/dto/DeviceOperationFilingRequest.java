package com.zhongli.yunwei.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class DeviceOperationFilingRequest {
    private String reference;
    private LocalDateTime filedAt;
    private String remark;
}
