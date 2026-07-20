package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("material_item")
public class MaterialItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String category;
    private Long stationId;
    private Long deviceId;
    private String specification;
    private String unit;
    private String batchNo;
    private String manufacturer;
    private String certificateNo;
    private LocalDate expiryDate;
    private BigDecimal stockQuantity;
    private BigDecimal minStock;
    private String storageLocation;
    private Boolean enabled;
    private String remark;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableField(exist = false)
    private String stationName;
    @TableField(exist = false)
    private String deviceName;
    @TableField(exist = false)
    private String stockStatus;
    @TableField(exist = false)
    private String expiryStatus;
    @TableField(exist = false)
    private Long expiryDays;
}
