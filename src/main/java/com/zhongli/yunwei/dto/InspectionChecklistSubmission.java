package com.zhongli.yunwei.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class InspectionChecklistSubmission {
    private String templateCode;
    private List<ItemResult> items = new ArrayList<>();

    @Data
    public static class ItemResult {
        private String itemId;
        private String category;
        private String requirement;
        private String status;
        private String value;
        private String unit;
        private String remark;
        private Boolean handled;
    }
}
