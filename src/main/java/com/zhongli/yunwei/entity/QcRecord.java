package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("qc_record")
public class QcRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long stationId;
    private Long deviceId;
    private Long taskId;
    private String planCode;
    private String planName;
    private String qcType;
    private String factorCode;
    private String standardCode;
    private LocalDateTime performedAt;
    private Double expectedValue;
    private Double measuredValue;
    private Double calculatedValue;
    private String metricUnit;
    private Double acceptanceLower;
    private Double acceptanceUpper;
    private Double checkUpperLimit;
    private Double driftValue;
    private Double driftLimit;
    private String driftResult;
    private String result;
    private String measurementData;
    private String correctiveAction;
    private String retestResult;
    private Long operatorId;
    private String recordSource;
    private Long sourceDataId;
    private String sourceQn;
    private Integer calibrationType;
    private String remark;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(exist = false)
    private String stationName;
    @TableField(exist = false)
    private String deviceName;
    @TableField(exist = false)
    private String factorName;
    @TableField(exist = false)
    private String operatorName;
}
