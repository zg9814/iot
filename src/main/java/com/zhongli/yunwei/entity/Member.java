package com.zhongli.yunwei.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("member")
public class Member {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String name;
    private String position;
    private String phone;
    private String email;
    @TableField(exist = false)
    private String username;
    @TableField(exist = false)
    private String password;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
