package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("monitoring_standard_profile")
public class MonitoringStandardProfile {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    private String monitoringMode;
    private String standardCode;
    private String standardLevel;
    private String description;
    private Integer enabled;
}
