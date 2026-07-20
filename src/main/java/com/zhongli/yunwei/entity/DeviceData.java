package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("device_data")
public class DeviceData {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long deviceId;
    private String mn;
    private LocalDateTime dataTime;
    private String cnCode;
    private String dataType;
    private String flag;
    private String rawMessage;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
