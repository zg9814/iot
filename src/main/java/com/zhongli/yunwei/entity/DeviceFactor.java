package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("device_factor")
public class DeviceFactor {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long deviceId;
    private String factorCode;
    private String unit;
    private Double alarmUpper;
    private Double alarmLower;
    private Integer enabled;
}
