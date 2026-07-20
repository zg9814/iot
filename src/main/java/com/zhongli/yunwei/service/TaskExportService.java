package com.zhongli.yunwei.service;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.write.metadata.style.WriteCellStyle;
import com.alibaba.excel.write.metadata.style.WriteFont;
import com.alibaba.excel.write.style.HorizontalCellStyleStrategy;
import com.zhongli.yunwei.entity.Task;
import com.zhongli.yunwei.entity.TaskApproval;
import com.zhongli.yunwei.entity.TaskAttachment;
import com.zhongli.yunwei.entity.TaskExecution;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Data;
import com.alibaba.excel.annotation.ExcelProperty;

import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class TaskExportService {

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private TaskService taskService;

    public void exportParentTask(Long taskId, HttpServletResponse response) throws IOException {
        Task parent = taskService.getById(taskId);
        if (parent == null) throw new RuntimeException("任务不存在");
        if ("repair".equals(parent.getType())) {
            doExport(null, List.of(parent), parent.getTitle(), response);
            return;
        }
        List<Task> subtasks = taskService.getSubTasks(taskId);
        doExport(parent, subtasks, parent.getTitle(), response);
    }

    public void exportSubTask(Long taskId, HttpServletResponse response) throws IOException {
        Task subtask = taskService.getById(taskId);
        if (subtask == null) throw new RuntimeException("任务不存在");
        Task parent = subtask.getParentId() != null ? taskService.getById(subtask.getParentId()) : null;
        doExport(parent, List.of(subtask), subtask.getTitle(), response);
    }

    public void exportBatch(List<Long> ids, HttpServletResponse response) throws IOException {
        if (ids == null || ids.isEmpty()) throw new RuntimeException("请选择任务");
        List<ExportRow> rows = new ArrayList<>();
        int seq = 1;
        for (Long id : ids) {
            Task task = taskService.getById(id);
            if (task == null) continue;
            List<Task> subtasks;
            if ("maintenance".equals(task.getType())) {
                subtasks = taskService.getSubTasks(id);
            } else {
                subtasks = List.of(task);
            }
            for (Task sub : subtasks) {
                ExportRow row = buildRow(sub, seq++);
                rows.add(row);
            }
        }
        writeExcel(rows, "批量导出_执行报告", response);
    }

    private void doExport(Task parent, List<Task> subtasks, String title,
                          HttpServletResponse response) throws IOException {
        List<ExportRow> rows = new ArrayList<>();
        int seq = 1;
        for (Task sub : subtasks) {
            rows.add(buildRow(sub, seq++));
        }
        writeExcel(rows, title, response);
    }

    private ExportRow buildRow(Task sub, int seq) {
        ExportRow row = new ExportRow();
        row.setSeq(seq);
        row.setTitle(sub.getTitle());
        row.setStationName(sub.getStationName());
        row.setDeviceName(sub.getDeviceName() != null ? sub.getDeviceName() : sub.getEquipment());
        row.setOperationType(operationLabel(sub.getOperationType()));
        row.setAssigneeName(sub.getAssigneeName());
        row.setStatus(statusLabel(sub.getStatus()));
        row.setCreatedAt(format(sub.getCreatedAt()));
        row.setDueAt(format(sub.getDueAt()));
        row.setCompletedAt(format(sub.getCompletedAt()));
        row.setPrice(sub.getPrice());
        row.setActualPrice(sub.getActualPrice());

        List<TaskExecution> executions = taskService.getExecutions(sub.getId());
        if (!executions.isEmpty()) {
            TaskExecution latest = executions.get(0);
            row.setExecuteTime(format(latest.getExecuteTime()));
            row.setContent(latest.getContent());
            row.setActionTaken(latest.getActionTaken());
            row.setResult(latest.getResult());
            row.setBeforeValue(latest.getBeforeValue());
            row.setReferenceValue(latest.getReferenceValue());
            row.setAfterValue(latest.getAfterValue());
            row.setRestored(latest.getRestored() == null ? "" : latest.getRestored() == 1 ? "已恢复" : "未恢复");
            row.setNextAction(latest.getNextAction());
            row.setChecklistName(latest.getChecklistName());
            if (latest.getChecklistTotalCount() != null) {
                row.setChecklistSummary("共" + latest.getChecklistTotalCount() + "项，异常"
                        + defaultCount(latest.getChecklistAbnormalCount()) + "项，未闭环"
                        + defaultCount(latest.getChecklistUnresolvedCount()) + "项");
            }
            row.setChecklistDetails(formatChecklist(latest));
        }

        List<TaskApproval> approvals = taskService.getApprovals(sub.getId());
        if (!approvals.isEmpty()) {
            TaskApproval latest = approvals.get(0);
            row.setApproverName(latest.getApproverName());
            row.setApprovalAction("approved".equals(latest.getAction()) ? "通过" : "驳回");
            row.setApprovalReason(latest.getReason());
        }

        List<TaskAttachment> attachments = taskService.getAttachments(sub.getId());
        StringBuilder nonImageList = new StringBuilder();
        StringBuilder imagePathBuilder = new StringBuilder();
        for (TaskAttachment att : attachments) {
            if (isImage(att.getFileName())) {
                if (imagePathBuilder.length() > 0) imagePathBuilder.append(" | ");
                imagePathBuilder.append(att.getFilePath());
            } else {
                if (nonImageList.length() > 0) nonImageList.append("、");
                nonImageList.append(att.getFileName());
            }
        }
        row.setAttachments(nonImageList.toString());
        row.setFirstImagePath(imagePathBuilder.toString());
        return row;
    }

    private void writeExcel(List<ExportRow> rows, String title, HttpServletResponse response) throws IOException {
        WriteCellStyle headStyle = new WriteCellStyle();
        headStyle.setHorizontalAlignment(HorizontalAlignment.CENTER);
        WriteFont headFont = new WriteFont();
        headFont.setFontHeightInPoints((short) 12);
        headFont.setBold(true);
        headStyle.setWriteFont(headFont);

        WriteCellStyle contentStyle = new WriteCellStyle();
        contentStyle.setHorizontalAlignment(HorizontalAlignment.LEFT);

        HorizontalCellStyleStrategy styleStrategy = new HorizontalCellStyleStrategy(headStyle, contentStyle);

        String fileName = title + "_执行报告";
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        String enc = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replaceAll("\\+", "%20");
        response.setHeader("Content-Disposition", "attachment;filename=" + enc + ".xlsx");

        EasyExcel.write(response.getOutputStream(), ExportRow.class)
                .head(buildHead())
                .registerWriteHandler(styleStrategy)
                .registerWriteHandler(new ImageWriteHandler("firstImagePath"))
                .sheet("执行报告")
                .doWrite(rows);
    }

    private List<List<String>> buildHead() {
        List<List<String>> head = new ArrayList<>();
        head.add(List.of("序号"));
        head.add(List.of("任务标题"));
        head.add(List.of("站点"));
        head.add(List.of("设备"));
        head.add(List.of("作业类别"));
        head.add(List.of("执行人"));
        head.add(List.of("状态"));
        head.add(List.of("创建时间"));
        head.add(List.of("计划截止"));
        head.add(List.of("完成时间"));
        head.add(List.of("执行时间"));
        head.add(List.of("执行内容"));
        head.add(List.of("采取措施"));
        head.add(List.of("处理结果"));
        head.add(List.of("处理前值"));
        head.add(List.of("参考值"));
        head.add(List.of("处理后值"));
        head.add(List.of("恢复状态"));
        head.add(List.of("后续建议"));
        head.add(List.of("巡检模板"));
        head.add(List.of("巡检统计"));
        head.add(List.of("巡检逐项结果"));
        head.add(List.of("审批人"));
        head.add(List.of("审批结果"));
        head.add(List.of("审批备注"));
        head.add(List.of("预估价格(元)"));
        head.add(List.of("实际价格(元)"));
        head.add(List.of("附件"));
        head.add(List.of("现场照片"));
        return head;
    }

    private boolean isImage(String name) {
        return name != null && name.matches(".*\\.(png|jpe?g|gif|bmp|webp)$");
    }

    private String statusLabel(String status) {
        return switch (status) {
            case "pending" -> "待执行";
            case "executed" -> "待审批";
            case "approved" -> "已通过";
            case "rejected" -> "已驳回";
            case "active" -> "进行中";
            case "completed" -> "已完成";
            case "executing" -> "执行中";
            default -> status;
        };
    }

    private String operationLabel(String operationType) {
        if (operationType == null) return "";
        return switch (operationType) {
            case "repair" -> "故障维修";
            case "maintenance" -> "例行维护";
            case "calibration" -> "校准质控";
            case "inspection" -> "巡检核查";
            case "data_quality" -> "数据异常";
            default -> operationType;
        };
    }

    private String format(LocalDateTime dt) {
        return dt != null ? dt.format(DTF) : "";
    }

    private int defaultCount(Integer value) {
        return value == null ? 0 : value;
    }

    private String formatChecklist(TaskExecution execution) {
        if (execution.getChecklistItems() == null || execution.getChecklistItems().isEmpty()) return "";
        return execution.getChecklistItems().stream().map(item -> {
            String status = switch (item.getStatus() == null ? "" : item.getStatus()) {
                case "normal" -> "正常";
                case "abnormal" -> "异常";
                case "not_applicable" -> "不适用";
                default -> item.getStatus();
            };
            String value = item.getValue() == null ? "" : "；记录值=" + item.getValue()
                    + (item.getUnit() == null ? "" : item.getUnit());
            String remark = item.getRemark() == null ? "" : "；说明=" + item.getRemark();
            String handled = "abnormal".equals(item.getStatus())
                    ? "；现场处理=" + (Boolean.TRUE.equals(item.getHandled()) ? "是" : "否") : "";
            return item.getCategory() + "/" + item.getRequirement() + "：" + status
                    + value + remark + handled;
        }).collect(java.util.stream.Collectors.joining("\n"));
    }

    @Data
    public static class ExportRow {
        @ExcelProperty(value = "序号")
        private Integer seq;

        @ExcelProperty(value = "任务标题")
        private String title;

        @ExcelProperty(value = "站点")
        private String stationName;

        @ExcelProperty(value = "设备")
        private String deviceName;

        @ExcelProperty(value = "作业类别")
        private String operationType;

        @ExcelProperty(value = "执行人")
        private String assigneeName;

        @ExcelProperty(value = "状态")
        private String status;

        @ExcelProperty(value = "创建时间")
        private String createdAt;

        @ExcelProperty(value = "计划截止")
        private String dueAt;

        @ExcelProperty(value = "完成时间")
        private String completedAt;

        @ExcelProperty(value = "执行时间")
        private String executeTime;

        @ExcelProperty(value = "执行内容")
        private String content;

        @ExcelProperty(value = "采取措施")
        private String actionTaken;

        @ExcelProperty(value = "处理结果")
        private String result;

        @ExcelProperty(value = "处理前值")
        private Double beforeValue;

        @ExcelProperty(value = "参考值")
        private Double referenceValue;

        @ExcelProperty(value = "处理后值")
        private Double afterValue;

        @ExcelProperty(value = "恢复状态")
        private String restored;

        @ExcelProperty(value = "后续建议")
        private String nextAction;

        @ExcelProperty(value = "巡检模板")
        private String checklistName;

        @ExcelProperty(value = "巡检统计")
        private String checklistSummary;

        @ExcelProperty(value = "巡检逐项结果")
        private String checklistDetails;

        @ExcelProperty(value = "审批人")
        private String approverName;

        @ExcelProperty(value = "审批结果")
        private String approvalAction;

        @ExcelProperty(value = "审批备注")
        private String approvalReason;

        @ExcelProperty(value = "预估价格(元)")
        private Double price;

        @ExcelProperty(value = "实际价格(元)")
        private Double actualPrice;

        @ExcelProperty(value = "附件")
        private String attachments;

        @ExcelProperty(value = "现场照片")
        private String firstImagePath;
    }
}
