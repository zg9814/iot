package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.dto.QcPlan;
import com.zhongli.yunwei.dto.QcRecordRequest;
import com.zhongli.yunwei.entity.QcRecord;
import com.zhongli.yunwei.entity.Task;
import com.zhongli.yunwei.service.QcService;
import com.zhongli.yunwei.service.TaskService;
import com.zhongli.yunwei.service.AccessScopeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/qc")
public class QcController {
    @Autowired private QcService qcService;
    @Autowired private TaskService taskService;
    @Autowired private AccessScopeService accessScopeService;

    @GetMapping("/plans")
    public Result<List<QcPlan>> plans(@RequestParam(required = false) Long deviceId,
                                      @RequestParam(required = false) String monitoringMode,
                                      HttpServletRequest request) {
        if (deviceId != null) accessScopeService.requireDevice(deviceId,
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role"));
        return Result.ok(qcService.plans(deviceId, monitoringMode));
    }

    @GetMapping("/due")
    public Result<Map<String, Object>> due(@RequestParam(defaultValue = "7") int days,
                                           @RequestParam(defaultValue = "false") boolean includeOk,
                                           HttpServletRequest request) {
        return Result.ok(qcService.due(days, includeOk, accessScopeService.deviceIds(
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role"))));
    }

    @GetMapping("/records")
    public Result<PageResult<QcRecord>> records(
            @RequestParam(required = false) Long deviceId,
            @RequestParam(required = false) String planCode,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        LocalDateTime start = hasText(startTime) ? LocalDateTime.parse(startTime) : null;
        LocalDateTime end = hasText(endTime) ? LocalDateTime.parse(endTime) : null;
        return Result.ok(qcService.records(deviceId, planCode, result, start, end,
                accessScopeService.deviceIds((Long) request.getAttribute("userId"),
                        (String) request.getAttribute("role")), page, size));
    }

    @GetMapping("/record/{id}")
    public Result<QcRecord> get(@PathVariable Long id, HttpServletRequest request) {
        QcRecord record = qcService.getById(id);
        accessScopeService.requireDevice(record.getDeviceId(),
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role"));
        return Result.ok(record);
    }

    @PostMapping("/record")
    public Result<QcRecord> create(@RequestBody QcRecordRequest body, HttpServletRequest request) {
        accessScopeService.requireDevice(body.getDeviceId(),
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role"));
        return Result.ok(qcService.create(body, (Long) request.getAttribute("userId")));
    }

    @PostMapping("/record/{id}/task")
    public Result<Task> createTask(@PathVariable Long id,
                                   @RequestBody(required = false) Map<String, Object> body,
                                   HttpServletRequest request) {
        String role = (String) request.getAttribute("role");
        if (!"admin".equals(role) && !"analyst".equals(role)) {
            return Result.error(403, "仅运维主管或数据分析人员可从质控异常生成任务");
        }
        Long assigneeId = body == null || body.get("assigneeId") == null ? null
                : Long.valueOf(String.valueOf(body.get("assigneeId")));
        return Result.ok(taskService.createQcTask(
                id, (Long) request.getAttribute("userId"), assigneeId));
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
