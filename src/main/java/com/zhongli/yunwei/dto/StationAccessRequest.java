package com.zhongli.yunwei.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class StationAccessRequest {
    private Long stationId;
    private Long taskId;
    private String visitorName;
    private String organization;
    private String contact;
    private LocalDateTime entryAt;
    private String reason;
    private String escortName;
    private String remark;
}
