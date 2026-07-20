package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("alarm_record")
public class AlarmRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long deviceId;
    private String factorCode;
    private String alarmType;
    private Double alarmValue;
    private Double thresholdValue;
    private String alarmSource;
    private String standardCode;
    private String standardLevel;
    private String dataType;
    private String statType;
    private LocalDateTime dataTime;
    private String status;
    private Long handlerId;
    private LocalDateTime handleTime;
    private String handleRemark;
    private Long taskId;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(exist = false)
    private String deviceName;
    @TableField(exist = false)
    private String factorName;
    @TableField(exist = false)
    private String handlerName;
}
