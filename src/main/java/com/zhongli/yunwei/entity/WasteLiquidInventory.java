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
@TableName("waste_liquid_inventory")
public class WasteLiquidInventory {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long stationId;
    private String wasteType;
    private String unit;
    private BigDecimal quantity;
    private BigDecimal storageCapacity;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableField(exist = false) private String stationName;
    @TableField(exist = false) private String inventoryStatus;
}
