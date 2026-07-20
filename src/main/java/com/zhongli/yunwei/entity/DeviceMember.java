package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("device_member")
public class DeviceMember {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long deviceId;
    private Long memberId;
    private Boolean isPrimary;
}
