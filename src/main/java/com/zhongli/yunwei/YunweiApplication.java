package com.zhongli.yunwei;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@MapperScan("com.zhongli.yunwei.mapper")
@EnableScheduling
public class YunweiApplication {
    public static void main(String[] args) {
        SpringApplication.run(YunweiApplication.class, args);
    }
}
