package com.zhongli.yunwei.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class DeviceOperationEventRequest {
    private Long deviceId;
    private Long taskId;
    private String eventType;
    private Integer stationWide;
    private String interruptionCause;
    private String supplementalExemptionReason;
    private String reason;
    private LocalDateTime plannedStart;
    private LocalDateTime plannedEnd;
    private LocalDateTime actualStart;
    private String substituteName;
    private String substituteMn;
    private String substituteModel;
    private String substituteSerial;
    private String remark;
}
