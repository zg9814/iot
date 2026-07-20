package com.zhongli.yunwei.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class MaterialTransactionRequest {
    private String type;
    private BigDecimal quantity;
    private String reason;
    private Long taskId;
    private LocalDateTime occurredAt;
}
