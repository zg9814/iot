package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.entity.MonitoringStandardRule;
import com.zhongli.yunwei.service.MonitoringStandardService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/standard")
public class MonitoringStandardController {

    @Autowired
    private MonitoringStandardService standardService;

    @GetMapping("/profiles")
    public Result<List<Map<String, Object>>> profiles(
            @RequestParam(required = false) String monitoringMode) {
        return Result.ok(standardService.listProfiles(monitoringMode));
    }

    @GetMapping("/rules")
    public Result<List<MonitoringStandardRule>> rules(@RequestParam String profileCode) {
        return Result.ok(standardService.getRules(profileCode));
    }
}
