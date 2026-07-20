package com.zhongli.yunwei.dto;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class DataBackupRequest {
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
    private String remark;
}
