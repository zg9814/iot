package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("alarm_rule")
public class AlarmRule {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private Long stationId;
    private Long deviceId;
    private String factorCode;
    private String alarmType;
    private Double threshold;
    private String dataType;
    private String statType;
    private Integer duration;
    private Integer enabled;
    private String notifyMethod;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
