package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("station_access_log")
public class StationAccessLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long stationId;
    private Long taskId;
    private String visitorName;
    private String organization;
    private String contact;
    private LocalDateTime entryAt;
    private LocalDateTime exitAt;
    private String reason;
    private String escortName;
    private Long operatorId;
    private String remark;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(exist = false) private String stationName;
    @TableField(exist = false) private String operatorName;
    @TableField(exist = false) private Long durationMinutes;
    @TableField(exist = false) private String accessStatus;
}
