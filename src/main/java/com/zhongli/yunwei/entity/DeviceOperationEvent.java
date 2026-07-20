package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("device_operation_event")
public class DeviceOperationEvent {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long stationId;
    private Long deviceId;
    private Long taskId;
    private String eventType;
    private Integer stationWide;
    private String interruptionCause;
    private String supplementalMonitoringStatus;
    private String supplementalExemptionReason;
    private String reason;
    private String status;
    private String approvalStatus;
    private LocalDateTime plannedStart;
    private LocalDateTime plannedEnd;
    private LocalDateTime actualStart;
    private LocalDateTime actualEnd;
    private String substituteName;
    private String substituteMn;
    private String substituteModel;
    private String substituteSerial;
    private Long reviewerId;
    private LocalDateTime reviewedAt;
    private String reviewRemark;
    private Long recoveryQcRecordId;
    private String recoveryResult;
    private Integer filingRequired;
    private LocalDateTime filingDeadline;
    private String filingStatus;
    private LocalDateTime filedAt;
    private String filingReference;
    private String filingRemark;
    private Long operatorId;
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
    private String operatorName;
    @TableField(exist = false)
    private String reviewerName;
    @TableField(exist = false)
    private Long durationHours;
}
