package com.zhongli.yunwei.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class TaskCreateRequest {
    private String type;
    private String title;
    private Long stationId;
    private Long deviceId;
    private String equipment;
    private String operationType;
    private String content;
    private Double price;
    private String frequency;
    private Long assigneeId;
    private LocalDateTime nextExecuteAt;
    private LocalDateTime dueAt;
}
