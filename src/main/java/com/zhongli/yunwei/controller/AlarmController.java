package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.entity.AlarmRecord;
import com.zhongli.yunwei.entity.AlarmRule;
import com.zhongli.yunwei.entity.Task;
import com.zhongli.yunwei.service.AlarmService;
import com.zhongli.yunwei.service.TaskService;
import com.zhongli.yunwei.service.AccessScopeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/alarm")
public class AlarmController {

    @Autowired
    private AlarmService alarmService;
    @Autowired
    private TaskService taskService;
    @Autowired
    private AccessScopeService accessScopeService;

    @GetMapping("/list")
    public Result<PageResult<AlarmRecord>> list(
            @RequestParam(required = false) String alarmType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long deviceId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpServletRequest request) {
        return Result.ok(alarmService.list(alarmType, status, deviceId,
                accessScopeService.deviceIds((Long) request.getAttribute("userId"),
                        (String) request.getAttribute("role")), page, size));
    }

    @GetMapping("/latest")
    public Result<List<AlarmRecord>> getLatest(HttpServletRequest request) {
        return Result.ok(alarmService.getLatest5(accessScopeService.deviceIds(
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role"))));
    }

    @PostMapping("/{id}/handle")
    public Result<?> handle(@PathVariable Long id, @RequestBody Map<String, String> body,
                            HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        AlarmRecord alarm = alarmService.getById(id);
        if (alarm == null) throw new IllegalArgumentException("报警记录不存在");
        accessScopeService.requireDevice(alarm.getDeviceId(), userId,
                (String) request.getAttribute("role"));
        alarmService.handle(id, userId, body.get("remark"));
        return Result.ok();
    }

    @PostMapping("/{id}/resolve")
    public Result<?> resolve(@PathVariable Long id, HttpServletRequest request) {
        AlarmRecord alarm = alarmService.getById(id);
        if (alarm == null) throw new IllegalArgumentException("报警记录不存在");
        accessScopeService.requireDevice(alarm.getDeviceId(),
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role"));
        alarmService.resolve(id);
        return Result.ok();
    }

    @PostMapping("/{id}/task")
    public Result<Task> createTask(@PathVariable Long id,
                                   @RequestBody(required = false) Map<String, Object> body,
                                   HttpServletRequest request) {
        String role = (String) request.getAttribute("role");
        if (!"admin".equals(role) && !"analyst".equals(role)) {
            return Result.error(403, "仅运维主管或数据分析人员可从报警生成任务");
        }
        Long assigneeId = body == null || body.get("assigneeId") == null ? null
                : Long.valueOf(String.valueOf(body.get("assigneeId")));
        return Result.ok(taskService.createAlarmTask(
                id, (Long) request.getAttribute("userId"), assigneeId));
    }

    @DeleteMapping("/{id}")
    public Result<?> delete(@PathVariable Long id, HttpServletRequest request) {
        String role = (String) request.getAttribute("role");
        if (!"admin".equals(role)) {
            return Result.error(403, "仅运维主管可删除报警");
        }
        alarmService.delete(id);
        return Result.ok();
    }

    @GetMapping("/stats")
    public Result<Map<String, Object>> getStats(HttpServletRequest request) {
        return Result.ok(alarmService.getStats(accessScopeService.deviceIds(
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role"))));
    }

    // Alarm Rule endpoints
    @GetMapping("/rule/list")
    public Result<PageResult<AlarmRule>> listRules(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return Result.ok(alarmService.listRules(page, size));
    }

    @GetMapping("/rule/{id}")
    public Result<AlarmRule> getRuleById(@PathVariable Long id) {
        return Result.ok(alarmService.getRuleById(id));
    }

    @PostMapping("/rule")
    public Result<?> createRule(@RequestBody AlarmRule rule) {
        alarmService.createRule(rule);
        return Result.ok();
    }

    @PutMapping("/rule/{id}")
    public Result<?> updateRule(@PathVariable Long id, @RequestBody AlarmRule rule) {
        rule.setId(id);
        alarmService.updateRule(rule);
        return Result.ok();
    }

    @DeleteMapping("/rule/{id}")
    public Result<?> deleteRule(@PathVariable Long id) {
        alarmService.deleteRule(id);
        return Result.ok();
    }
}
