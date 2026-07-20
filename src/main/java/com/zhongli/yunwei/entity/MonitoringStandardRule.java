package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

@Data
@TableName("monitoring_standard_rule")
public class MonitoringStandardRule {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String profileCode;
    private String profileName;
    private String monitoringMode;
    private String standardCode;
    private String standardLevel;
    private String factorCode;
    private String dataType;
    private String statType;
    private String alarmType;
    private Double threshold;
    private String unit;
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private Integer enabled;
    private String remark;
}
