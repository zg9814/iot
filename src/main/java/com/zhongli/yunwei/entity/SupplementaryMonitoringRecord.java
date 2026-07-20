package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@TableName("supplementary_monitoring_record")
public class SupplementaryMonitoringRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long operationEventId;
    private Long stationId;
    private Long taskId;
    private LocalDateTime sampledAt;
    private String samplingLocation;
    private String laboratory;
    private String reportNo;
    private String itemsJson;
    private Integer expectedFactorCount;
    private Integer coveredFactorCount;
    private String coverageStatus;
    private String missingFactorCodes;
    private String reviewStatus;
    private Long reviewerId;
    private LocalDateTime reviewedAt;
    private String reviewRemark;
    private String fileName;
    private String filePath;
    private Long fileSize;
    private Long operatorId;
    private String remark;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableField(exist = false) private String stationName;
    @TableField(exist = false) private String operatorName;
    @TableField(exist = false) private String reviewerName;
    @TableField(exist = false) private List<String> expectedFactorCodes;
}
