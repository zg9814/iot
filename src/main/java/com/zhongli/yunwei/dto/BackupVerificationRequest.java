package com.zhongli.yunwei.dto;

import lombok.Data;

@Data
public class BackupVerificationRequest {
    private String method;
    private String result;
    private Long restoredItemCount;
    private String remark;
}
