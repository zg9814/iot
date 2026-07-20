package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.service.DataExportService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import com.zhongli.yunwei.service.AccessScopeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/export")
public class ExportController {

    @Autowired
    private DataExportService dataExportService;
    @Autowired
    private AccessScopeService accessScopeService;

    @GetMapping("/daily")
    public void exportDaily(
            @RequestParam(required = false) Long deviceId,
            @RequestParam(required = false) String date,
            HttpServletRequest request,
            HttpServletResponse response) throws Exception {
        LocalDate d = (date != null && !date.isEmpty()) ? LocalDate.parse(date) : LocalDate.now();
        requireSelectedDevice(deviceId, request);
        dataExportService.exportDailyReport(deviceId, d, allowedDevices(request), response);
    }

    @GetMapping("/weekly")
    public void exportWeekly(
            @RequestParam(required = false) Long deviceId,
            @RequestParam(required = false) String startDate,
            HttpServletRequest request,
            HttpServletResponse response) throws Exception {
        LocalDate d = (startDate != null && !startDate.isEmpty()) ? LocalDate.parse(startDate) : LocalDate.now().minusDays(6);
        requireSelectedDevice(deviceId, request);
        dataExportService.exportWeeklyReport(deviceId, d, allowedDevices(request), response);
    }

    @GetMapping("/monthly")
    public void exportMonthly(
            @RequestParam(required = false) Long deviceId,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            HttpServletRequest request,
            HttpServletResponse response) throws Exception {
        int y = (year != null) ? year : LocalDate.now().getYear();
        int m = (month != null) ? month : LocalDate.now().getMonthValue();
        requireSelectedDevice(deviceId, request);
        dataExportService.exportMonthlyReport(deviceId, y, m, allowedDevices(request), response);
    }

    private java.util.Set<Long> allowedDevices(HttpServletRequest request) {
        return accessScopeService.deviceIds((Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
    }

    private void requireSelectedDevice(Long deviceId, HttpServletRequest request) {
        if (deviceId != null) accessScopeService.requireDevice(deviceId,
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role"));
    }
}
