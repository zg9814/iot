package com.zhongli.yunwei.dto;

import lombok.Data;

@Data
public class DataValidityReviewRequest {
    private String decision;
    private String reasonCode;
    private String reason;
    private Long qcRecordId;
}
