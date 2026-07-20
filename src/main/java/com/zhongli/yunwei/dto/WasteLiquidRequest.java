package com.zhongli.yunwei.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class WasteLiquidRequest {
    private Long stationId;
    private Long deviceId;
    private Long taskId;
    private String action;
    private String wasteType;
    private BigDecimal quantity;
    private String unit;
    private String containerNo;
    private String destination;
    private String manifestNo;
    private String receiver;
    private LocalDateTime occurredAt;
    private String remark;
}
