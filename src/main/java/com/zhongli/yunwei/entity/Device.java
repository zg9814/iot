package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@TableName("device")
public class Device {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String mn;
    private String type;
    private String monitoringMode;
    private String waterBodyType;
    private String standardProfile;
    private Boolean autoQcEnabled;
    private String manufacturer;
    private String model;
    private String serialNumber;
    private String assetCode;
    private String measurementPrinciple;
    private String analysisMethod;
    private String measurementRange;
    private LocalDate installedAt;
    private LocalDate commissionedAt;
    private LocalDate acceptedAt;
    private String assetStatus;
    private LocalDate retiredAt;
    private Long stationId;
    private String ipAddress;
    private Integer port;
    private String protocol;
    private String status;
    private LocalDateTime lastOnlineAt;
    private String remark;
    private Double latitude;
    private Double longitude;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(exist = false)
    private String stationName;
    @TableField(exist = false)
    private Integer archiveCompleteness;
    @TableField(exist = false)
    private List<String> archiveMissingItems;
    @TableField(exist = false)
    private List<Long> engineerIds;
    @TableField(exist = false)
    private Long primaryEngineerId;
}
