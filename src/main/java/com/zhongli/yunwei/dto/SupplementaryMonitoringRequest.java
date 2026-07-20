package com.zhongli.yunwei.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class SupplementaryMonitoringRequest {
    private LocalDateTime sampledAt;
    private String samplingLocation;
    private String laboratory;
    private String reportNo;
    private List<Item> items;
    private String remark;

    @Data
    public static class Item {
        private String factorCode;
        private String resultValue;
        private String unit;
        private String analysisMethod;
    }
}
