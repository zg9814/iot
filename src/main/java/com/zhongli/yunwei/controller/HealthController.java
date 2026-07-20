package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.service.HJ212Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.util.HashMap;
import java.util.Map;

@RestController
public class HealthController {

    @Value("${hj212.port:5212}")
    private int hj212Port;

    @Autowired
    private HJ212Service hj212Service;

    private final long startTime = System.currentTimeMillis();

    @GetMapping("/api/health")
    public Result<Map<String, Object>> health() {
        Runtime runtime = Runtime.getRuntime();
        RuntimeMXBean runtimeMXBean = ManagementFactory.getRuntimeMXBean();

        Map<String, Object> data = new HashMap<>();
        data.put("status", "UP");
        data.put("timestamp", System.currentTimeMillis());
        data.put("uptime", System.currentTimeMillis() - startTime);
        data.put("pid", runtimeMXBean.getPid());
        data.put("memoryUsed", (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024) + "MB");
        data.put("memoryMax", runtime.maxMemory() / (1024 * 1024) + "MB");
        data.put("hj212Port", hj212Port);
        data.put("hj212ActiveConnections", hj212Service.getActiveConnectionCount());
        data.put("hj212ActiveWorkers", hj212Service.getActiveWorkerCount());
        data.put("hj212MaxConnections", hj212Service.getMaxConnections());
        data.put("hj212RejectedConnections", hj212Service.getRejectedConnectionCount());
        return Result.ok(data);
    }
}
