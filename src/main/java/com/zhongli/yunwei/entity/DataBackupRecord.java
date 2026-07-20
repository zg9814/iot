package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("data_backup_record")
public class DataBackupRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long stationId;
    private String backupType;
    private LocalDate periodStart;
    private LocalDate periodEnd;
    private String backupSetName;
    private String storageLocation;
    private Long fileSizeBytes;
    private String checksumAlgorithm;
    private String checksumValue;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private String status;
    private String failureReason;
    private String verificationStatus;
    private String verificationMethod;
    private Long restoredItemCount;
    private LocalDateTime verifiedAt;
    private Long verifierId;
    private String verificationRemark;
    private Long operatorId;
    private String remark;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableField(exist = false) private String stationName;
    @TableField(exist = false) private String operatorName;
    @TableField(exist = false) private String verifierName;
    @TableField(exist = false) private String quarterLabel;
}
