package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("project_station")
public class ProjectStation {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long projectId;
    private Long stationId;
}
