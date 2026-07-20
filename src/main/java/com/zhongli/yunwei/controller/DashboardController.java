package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.entity.*;
import com.zhongli.yunwei.service.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletRequest;

import java.util.*;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    @Autowired
    private DeviceService deviceService;
    @Autowired
    private TaskService taskService;
    @Autowired
    private AlarmService alarmService;
    @Autowired
    private DeviceDataService deviceDataService;
    @Autowired
    private StationService stationService;
    @Autowired
    private MaterialService materialService;
    @Autowired
    private QcService qcService;
    @Autowired
    private LedgerService ledgerService;
    @Autowired
    private AccessScopeService accessScopeService;

    @GetMapping
    public Result<Map<String, Object>> dashboard(HttpServletRequest request) {
        Map<String, Object> data = new HashMap<>();
        Long userId = (Long) request.getAttribute("userId");
        String role = (String) request.getAttribute("role");
        Set<Long> deviceIds = accessScopeService.deviceIds(userId, role);

        // Device stats
        Map<String, Object> deviceStats = new HashMap<>();
        long totalDevices = deviceService.countTotal(deviceIds);
        long onlineDevices = deviceService.countOnline(deviceIds);
        deviceStats.put("total", totalDevices);
        deviceStats.put("online", onlineDevices);
        deviceStats.put("offline", totalDevices - onlineDevices);
        deviceStats.put("rate", totalDevices > 0 ? Math.round(onlineDevices * 100.0 / totalDevices) : 0);
        data.put("deviceStats", deviceStats);

        // Task stats
        Map<String, Object> taskStats = new HashMap<>();
        taskStats.put("pending", taskService.countByStatus("pending", userId, role));
        taskStats.put("executing", taskService.countByStatus("executing", userId, role));
        taskStats.put("completed", taskService.countByStatus("completed", userId, role));
        Map<String, Object> dueOverview = taskService.getDueOverview(7, userId, role);
        taskStats.put("overdue", dueOverview.get("overdue"));
        taskStats.put("dueSoon", dueOverview.get("dueSoon"));
        data.put("taskStats", taskStats);
        data.put("dueTasks", dueOverview.get("tasks"));

        // Materials, reagents and spare-parts requiring attention.
        data.put("materialStats", materialService.summary(
                accessScopeService.stationIds(userId, role), deviceIds));
        Map<String, Object> qcStats = qcService.due(7, false, deviceIds);
        Object qcItems = qcStats.get("items");
        if (qcItems instanceof List<?> list && list.size() > 5) {
            qcStats.put("items", new ArrayList<>(list.subList(0, 5)));
        }
        data.put("qcStats", qcStats);
        data.put("ledgerStats", accessScopeService.isGlobal(role)
                ? ledgerService.summary() : Map.of());

        // Latest alarms
        data.put("alarms", alarmService.getLatest5(deviceIds));
        data.put("alarmStats", alarmService.getStats(deviceIds));

        // Station overview
        List<Station> stations = stationService.listAll(userId, role);
        List<Map<String, Object>> stationOverview = new ArrayList<>();
        for (Station station : stations) {
            Map<String, Object> item = new HashMap<>();
            item.put("id", station.getId());
            item.put("name", station.getName());
            item.put("location", station.getLocation());
            stationOverview.add(item);
        }
        data.put("stations", stationOverview);

        return Result.ok(data);
    }
}
