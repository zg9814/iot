package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("parameter_change_log")
public class ParameterChangeLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long stationId;
    private Long deviceId;
    private Long taskId;
    private Long qcRecordId;
    private String factorCode;
    private String parameterName;
    private String parameterUnit;
    private String beforeValue;
    private String afterValue;
    private String reason;
    private LocalDateTime changedAt;
    private String approvalStatus;
    private Long reviewerId;
    private LocalDateTime reviewedAt;
    private String reviewRemark;
    private LocalDateTime appliedAt;
    private String verificationResult;
    private Long operatorId;
    private String remark;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(exist = false) private String stationName;
    @TableField(exist = false) private String deviceName;
    @TableField(exist = false) private String factorName;
    @TableField(exist = false) private String operatorName;
    @TableField(exist = false) private String reviewerName;
}
