package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("factor")
public class Factor {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    private String unit;
    private Double standardValue;
    private Double alarmUpper;
    private Double alarmLower;
    private String deviceType;
    private Integer enabled;
    private Integer sortOrder;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
