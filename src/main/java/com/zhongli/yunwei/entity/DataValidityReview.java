package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("data_validity_review")
public class DataValidityReview {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long rtdId;
    private Long dataId;
    private Long deviceId;
    private String factorCode;
    private String dataType;
    private String statType;
    private LocalDateTime dataTime;
    private Double originalValue;
    private String originalFlag;
    private String previousReviewStatus;
    private String reviewStatus;
    private Double reviewedValue;
    private String reasonCode;
    private String reason;
    private Long qcRecordId;
    private Long reviewerId;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(exist = false)
    private String reviewerName;
}
