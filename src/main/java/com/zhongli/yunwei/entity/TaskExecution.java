package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;
import com.zhongli.yunwei.dto.InspectionChecklistSubmission;

@Data
@TableName("task_execution")
public class TaskExecution {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long taskId;
    private Long executorId;
    private LocalDateTime executeTime;
    private String content;
    private String actionTaken;
    private String result;
    private Double beforeValue;
    private Double afterValue;
    private Double referenceValue;
    private Integer restored;
    private String nextAction;
    private String checklistCode;
    private String checklistName;
    private String checklistData;
    private Integer checklistTotalCount;
    private Integer checklistAbnormalCount;
    private Integer checklistUnresolvedCount;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(exist = false)
    private String executorName;
    @TableField(exist = false)
    private List<InspectionChecklistSubmission.ItemResult> checklistItems;
}
