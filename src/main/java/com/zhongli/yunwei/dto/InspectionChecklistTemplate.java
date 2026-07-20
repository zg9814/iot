package com.zhongli.yunwei.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class InspectionChecklistTemplate {
    private String code;
    private String name;
    private String monitoringMode;
    private String standardCode;
    private String frequency;
    private List<Item> items = new ArrayList<>();

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Item {
        private String id;
        private String category;
        private String requirement;
        private String expected;
        private String responseType;
        private String unit;
    }
}
