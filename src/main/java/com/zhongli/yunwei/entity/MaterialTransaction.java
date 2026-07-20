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
@TableName("material_transaction")
public class MaterialTransaction {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long materialId;
    private String type;
    private BigDecimal quantity;
    private BigDecimal balanceAfter;
    private String reason;
    private Long taskId;
    private Long operatorId;
    private LocalDateTime occurredAt;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(exist = false)
    private String operatorName;
}
