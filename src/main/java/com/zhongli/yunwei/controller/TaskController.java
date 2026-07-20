package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.entity.*;
import com.zhongli.yunwei.dto.TaskCreateRequest;
import com.zhongli.yunwei.service.FileService;
import com.zhongli.yunwei.service.TaskService;
import com.zhongli.yunwei.service.TaskExportService;
import com.zhongli.yunwei.service.DataQualityService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.*;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

@RestController
@RequestMapping("/api/task")
public class TaskController {

    @Autowired
    private TaskService taskService;

    @Autowired
    private FileService fileService;

    @Autowired
    private TaskExportService taskExportService;
    @Autowired
    private DataQualityService dataQualityService;

    @GetMapping("/list")
    public Result<PageResult<Task>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String dueStatus,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        String role = (String) request.getAttribute("role");
        return Result.ok(taskService.list(keyword, type, status, dueStatus, userId, role, page, size));
    }

    @GetMapping("/due")
    public Result<?> due(@RequestParam(defaultValue = "7") int days,
                         HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        String role = (String) request.getAttribute("role");
        return Result.ok(taskService.getDueOverview(days, userId, role));
    }

    @GetMapping("/{id}")
    public Result<Task> getById(@PathVariable Long id, HttpServletRequest request) {
        return Result.ok(taskService.getById(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role")));
    }

    @GetMapping("/{id}/inspection-template")
    public Result<?> getInspectionTemplate(@PathVariable Long id, HttpServletRequest request) {
        taskService.assertReadable(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
        return Result.ok(taskService.getInspectionTemplate(id));
    }

    @PostMapping
    public Result<?> create(@RequestBody TaskCreateRequest body, HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        Task task = taskService.create(body, userId, (String) request.getAttribute("role"));
        Map<String, Object> data = new HashMap<>();
        data.put("id", task.getId());
        return Result.ok(data);
    }

    @PostMapping("/from-quality")
    public Result<?> createFromQuality(@RequestBody Map<String, Object> body,
                                       HttpServletRequest request) {
        String role = (String) request.getAttribute("role");
        if (!"admin".equals(role) && !"analyst".equals(role)) {
            return Result.error(403, "仅运维主管或数据分析人员可从数据异常生成任务");
        }
        Long deviceId = Long.valueOf(String.valueOf(body.get("deviceId")));
        String dataType = String.valueOf(body.getOrDefault("dataType", "hourly"));
        int hours = Integer.parseInt(String.valueOf(body.getOrDefault("hours", 24)));
        Long assigneeId = body.get("assigneeId") == null ? null
                : Long.valueOf(String.valueOf(body.get("assigneeId")));
        Long creatorId = (Long) request.getAttribute("userId");
        var quality = dataQualityService.summarize(deviceId, dataType, hours);
        Task task = taskService.createQualityTask(deviceId, creatorId, assigneeId, quality);
        return Result.ok(task);
    }

    @PutMapping("/{id}")
    public Result<?> update(@PathVariable Long id, @RequestBody TaskCreateRequest task,
                            HttpServletRequest request) {
        if (!"admin".equals(request.getAttribute("role"))) {
            return Result.error(403, "仅运维主管可修改或改派任务");
        }
        taskService.update(id, task);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<?> delete(@PathVariable Long id, HttpServletRequest request) {
        String role = (String) request.getAttribute("role");
        if (!"admin".equals(role)) {
            return Result.error(403, "仅运维主管可删除任务");
        }
        taskService.delete(id);
        return Result.ok();
    }

    @PostMapping("/{id}/approve")
    public Result<?> approve(@PathVariable Long id, @RequestBody Map<String, String> body,
                             HttpServletRequest request) {
        if (!"admin".equals(request.getAttribute("role"))) {
            return Result.error(403, "仅运维主管可审批任务");
        }
        Long userId = (Long) request.getAttribute("userId");
        taskService.approve(id, userId, body.get("action"), body.get("reason"));
        return Result.ok();
    }

    @PostMapping("/{id}/execute")
    public Result<?> execute(@PathVariable Long id,
                             @RequestParam("content") String content,
                             @RequestParam(value = "actionTaken", required = false) String actionTaken,
                             @RequestParam(value = "result", required = false) String result,
                             @RequestParam(value = "beforeValue", required = false) Double beforeValue,
                             @RequestParam(value = "afterValue", required = false) Double afterValue,
                             @RequestParam(value = "referenceValue", required = false) Double referenceValue,
                             @RequestParam(value = "restored", required = false) Integer restored,
                             @RequestParam(value = "nextAction", required = false) String nextAction,
                             @RequestParam(value = "checklistCode", required = false) String checklistCode,
                             @RequestParam(value = "checklistData", required = false) String checklistData,
                             @RequestParam(value = "files", required = false) List<MultipartFile> files,
                             HttpServletRequest request) throws IOException {
        Long userId = (Long) request.getAttribute("userId");
        TaskExecution execution = new TaskExecution();
        execution.setContent(content);
        execution.setActionTaken(actionTaken);
        execution.setResult(result);
        execution.setBeforeValue(beforeValue);
        execution.setAfterValue(afterValue);
        execution.setReferenceValue(referenceValue);
        execution.setRestored(restored);
        execution.setNextAction(nextAction);
        execution.setChecklistCode(checklistCode);
        execution.setChecklistData(checklistData);
        TaskExecution savedExecution = taskService.execute(id, userId, execution);

        if (files != null) {
            for (MultipartFile file : files) {
                String fileName = fileService.upload(file);
                TaskAttachment attachment = new TaskAttachment();
                attachment.setTaskId(id);
                attachment.setExecutionId(savedExecution.getId());
                attachment.setFileName(file.getOriginalFilename());
                attachment.setFilePath(fileName);
                attachment.setFileSize(file.getSize());
                attachment.setUploaderId(userId);
                taskService.addAttachment(attachment);
            }
        }
        return Result.ok();
    }

    @PostMapping("/{id}/complete")
    public Result<?> complete(@PathVariable Long id, HttpServletRequest request) {
        String role = (String) request.getAttribute("role");
        if (!"admin".equals(role)) {
            return Result.error(403, "仅运维主管可完结任务");
        }
        taskService.complete(id);
        return Result.ok();
    }

    @PostMapping("/{id}/complete-repair")
    public Result<?> completeRepair(@PathVariable Long id,
                                    @RequestParam(required = false) Double actualPrice,
                                    @RequestParam(value = "files", required = false) List<MultipartFile> files,
                                    HttpServletRequest request) throws IOException {
        String role = (String) request.getAttribute("role");
        if (!"admin".equals(role)) {
            return Result.error(403, "仅运维主管可完结任务");
        }
        Long userId = (Long) request.getAttribute("userId");
        taskService.completeRepair(id, actualPrice);
        if (files != null) {
            for (MultipartFile file : files) {
                String fileName = fileService.upload(file);
                TaskAttachment attachment = new TaskAttachment();
                attachment.setTaskId(id);
                attachment.setFileName(file.getOriginalFilename());
                attachment.setFilePath(fileName);
                attachment.setFileSize(file.getSize());
                attachment.setUploaderId(userId);
                taskService.addAttachment(attachment);
            }
        }
        return Result.ok();
    }

    @PostMapping("/{id}/resubmit")
    public Result<?> resubmit(@PathVariable Long id,
                              @RequestParam("content") String content,
                              @RequestParam(value = "files", required = false) List<MultipartFile> files,
                              HttpServletRequest request) throws IOException {
        Long userId = (Long) request.getAttribute("userId");
        TaskExecution execution = taskService.resubmit(id, userId, content);

        if (files != null) {
            for (MultipartFile file : files) {
                String fileName = fileService.upload(file);
                TaskAttachment attachment = new TaskAttachment();
                attachment.setTaskId(id);
                attachment.setExecutionId(execution.getId());
                attachment.setFileName(file.getOriginalFilename());
                attachment.setFilePath(fileName);
                attachment.setFileSize(file.getSize());
                attachment.setUploaderId(userId);
                taskService.addAttachment(attachment);
            }
        }
        return Result.ok();
    }

    @GetMapping("/{id}/summary")
    public Result<?> getSummary(@PathVariable Long id, HttpServletRequest request) {
        taskService.assertReadable(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
        return Result.ok(taskService.getParentSummary(id));
    }

    @GetMapping("/{id}/approvals")
    public Result<List<TaskApproval>> getApprovals(@PathVariable Long id, HttpServletRequest request) {
        taskService.assertReadable(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
        return Result.ok(taskService.getApprovals(id));
    }

    @GetMapping("/{id}/executions")
    public Result<List<TaskExecution>> getExecutions(@PathVariable Long id, HttpServletRequest request) {
        taskService.assertReadable(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
        return Result.ok(taskService.getExecutions(id));
    }

    @GetMapping("/{id}/attachments")
    public Result<List<TaskAttachment>> getAttachments(@PathVariable Long id, HttpServletRequest request) {
        taskService.assertReadable(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
        return Result.ok(taskService.getAttachments(id));
    }

    @PostMapping("/{id}/upload")
    public Result<?> upload(@PathVariable Long id,
                            @RequestParam("file") MultipartFile file,
                            @RequestParam(required = false) Long executionId,
                            HttpServletRequest request) throws IOException {
        Long userId = (Long) request.getAttribute("userId");
        if (!"admin".equals(request.getAttribute("role"))) {
            taskService.assertAssignee(id, userId);
        }
        String fileName = fileService.upload(file);

        TaskAttachment attachment = new TaskAttachment();
        attachment.setTaskId(id);
        attachment.setExecutionId(executionId);
        attachment.setFileName(file.getOriginalFilename());
        attachment.setFilePath(fileName);
        attachment.setFileSize(file.getSize());
        attachment.setUploaderId(userId);
        taskService.addAttachment(attachment);

        return Result.ok(attachment);
    }

    @GetMapping("/{id}/subtasks")
    public Result<List<Task>> getSubTasks(@PathVariable Long id, HttpServletRequest request) {
        taskService.assertReadable(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
        return Result.ok(taskService.getSubTasks(id));
    }

    @PostMapping("/{id}/subtask")
    public Result<Task> createSubTask(@PathVariable Long id) {
        return Result.ok(taskService.createSubTask(id));
    }

    @GetMapping("/attachment/{id}/download")
    public void downloadAttachment(@PathVariable Long id, HttpServletRequest request,
                                   HttpServletResponse response)
            throws IOException {
        TaskAttachment attachment = taskService.getAttachment(id);
        if (attachment == null) {
            response.setStatus(404);
            return;
        }
        taskService.assertReadable(attachment.getTaskId(), (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
        File file = fileService.getFile(attachment.getFilePath());
        if (!file.exists()) {
            response.setStatus(404);
            response.getWriter().write("{\"msg\":\"文件不存在\"}");
            return;
        }
        response.setContentType("application/octet-stream");
        response.setHeader("Content-Disposition",
                "attachment; filename=" + java.net.URLEncoder.encode(attachment.getFileName(), "UTF-8"));
        response.setContentLengthLong(file.length());
        try (FileInputStream fis = new FileInputStream(file)) {
            fis.transferTo(response.getOutputStream());
        }
    }

    @GetMapping("/{id}/export")
    public void export(@PathVariable Long id, HttpServletRequest request,
                       HttpServletResponse response) throws IOException {
        taskService.assertReadable(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
        taskExportService.exportParentTask(id, response);
    }

    @GetMapping("/{id}/export-single")
    public void exportSingle(@PathVariable Long id, HttpServletRequest request,
                             HttpServletResponse response) throws IOException {
        taskService.assertReadable(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
        taskExportService.exportSubTask(id, response);
    }

    @PostMapping("/export-batch")
    public void exportBatch(@RequestBody List<Long> ids, HttpServletRequest request,
                            HttpServletResponse response) throws IOException {
        for (Long id : ids) {
            taskService.assertReadable(id, (Long) request.getAttribute("userId"),
                    (String) request.getAttribute("role"));
        }
        taskExportService.exportBatch(ids, response);
    }
}
