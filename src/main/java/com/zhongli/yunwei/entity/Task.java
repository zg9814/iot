package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("task")
public class Task {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String type;
    private String title;
    private Long parentId;
    private Long stationId;
    private Long deviceId;
    private String equipment;
    private String operationType;
    private String sourceType;
    private Long sourceId;
    private String content;
    private Double price;
    private String frequency;
    private Long creatorId;
    private Long assigneeId;
    private String status;
    private String rejectReason;
    private Double actualPrice;
    private LocalDateTime nextExecuteAt;
    private LocalDateTime dueAt;
    private LocalDateTime completedAt;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableField(exist = false)
    private String creatorName;
    @TableField(exist = false)
    private String assigneeName;
    @TableField(exist = false)
    private String stationName;
    @TableField(exist = false)
    private String deviceName;
    @TableField(exist = false)
    private String dueStatus;
}
