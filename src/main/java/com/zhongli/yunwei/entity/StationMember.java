package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("station_member")
public class StationMember {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long stationId;
    private Long memberId;
    private Boolean isPrimary;
}
