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
@TableName("device_certificate")
public class DeviceCertificate {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long stationId;
    private Long deviceId;
    private String certificateType;
    private String certificateNo;
    private String issuingOrganization;
    private LocalDate issuedAt;
    private LocalDate validFrom;
    private LocalDate expiresAt;
    private String result;
    private String status;
    private String scope;
    private String fileName;
    private String filePath;
    private Long fileSize;
    private Long operatorId;
    private Long invalidatedBy;
    private LocalDateTime invalidatedAt;
    private String invalidReason;
    private String remark;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(exist = false)
    private String stationName;
    @TableField(exist = false)
    private String deviceName;
    @TableField(exist = false)
    private String operatorName;
    @TableField(exist = false)
    private String validityStatus;
    @TableField(exist = false)
    private Long daysUntilExpiry;
}
