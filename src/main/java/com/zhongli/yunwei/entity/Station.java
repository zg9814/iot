package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("station")
public class Station {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String location;
    private String equipment;
    private String operator;
    private String phone;
    private Long projectId;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(exist = false)
    private String projectName;

    @TableField(exist = false)
    private java.util.List<Long> engineerIds;

    @TableField(exist = false)
    private Long primaryEngineerId;
}
