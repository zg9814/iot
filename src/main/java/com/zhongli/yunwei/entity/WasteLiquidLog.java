package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("waste_liquid_log")
public class WasteLiquidLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long stationId;
    private Long deviceId;
    private Long taskId;
    private String action;
    private String wasteType;
    private BigDecimal quantity;
    private String unit;
    private BigDecimal balanceAfter;
    private String containerNo;
    private String destination;
    private String manifestNo;
    private String receiver;
    private LocalDateTime occurredAt;
    private Long operatorId;
    private String remark;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(exist = false) private String stationName;
    @TableField(exist = false) private String deviceName;
    @TableField(exist = false) private String operatorName;
}
