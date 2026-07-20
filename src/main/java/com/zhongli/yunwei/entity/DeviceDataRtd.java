package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("device_data_rtd")
public class DeviceDataRtd {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long dataId;
    private Long deviceId;
    private String factorCode;
    private Double factorValue;
    private String factorFlag;
    private String dataType;
    private String statType;
    private LocalDateTime dataTime;
    private Integer sampleCount;
    private LocalDateTime windowStart;
    private LocalDateTime windowEnd;
    private String calculationBasis;
    private String reviewStatus;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Double reviewedValue;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String reviewReasonCode;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String reviewReason;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long reviewQcRecordId;
    private Long reviewedBy;
    private LocalDateTime reviewedAt;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    public Double effectiveValue() {
        return "corrected".equals(reviewStatus) ? reviewedValue : factorValue;
    }

    public boolean isEffectiveValid() {
        if ("invalid".equals(reviewStatus)) return false;
        Double value = effectiveValue();
        if (value == null || !Double.isFinite(value)) return false;
        return "N".equalsIgnoreCase(factorFlag == null ? "" : factorFlag.trim());
    }
}
