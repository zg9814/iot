package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("task_approval")
public class TaskApproval {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long taskId;
    private Long approverId;
    private String action;
    private String reason;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(exist = false)
    private String approverName;
}
