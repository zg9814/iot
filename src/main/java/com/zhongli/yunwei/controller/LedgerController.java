package com.zhongli.yunwei.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.dto.DeviceOperationEventRequest;
import com.zhongli.yunwei.dto.DeviceOperationFilingRequest;
import com.zhongli.yunwei.dto.DeviceOperationRecoveryRequest;
import com.zhongli.yunwei.dto.DeviceOperationReviewRequest;
import com.zhongli.yunwei.dto.DataBackupRequest;
import com.zhongli.yunwei.dto.BackupVerificationRequest;
import com.zhongli.yunwei.dto.ParameterChangeRequest;
import com.zhongli.yunwei.dto.ParameterReviewRequest;
import com.zhongli.yunwei.dto.StationAccessRequest;
import com.zhongli.yunwei.dto.SupplementaryMonitoringRequest;
import com.zhongli.yunwei.dto.SupplementaryMonitoringReviewRequest;
import com.zhongli.yunwei.dto.WasteLiquidRequest;
import com.zhongli.yunwei.entity.DeviceOperationEvent;
import com.zhongli.yunwei.entity.DataBackupRecord;
import com.zhongli.yunwei.entity.ParameterChangeLog;
import com.zhongli.yunwei.entity.StationAccessLog;
import com.zhongli.yunwei.entity.SupplementaryMonitoringRecord;
import com.zhongli.yunwei.entity.WasteLiquidInventory;
import com.zhongli.yunwei.entity.WasteLiquidLog;
import com.zhongli.yunwei.service.DeviceOperationService;
import com.zhongli.yunwei.service.DataBackupService;
import com.zhongli.yunwei.service.LedgerService;
import com.zhongli.yunwei.service.FileService;
import com.zhongli.yunwei.service.SupplementaryMonitoringService;
import com.zhongli.yunwei.service.AccessScopeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/ledger")
public class LedgerController {
    @Autowired private LedgerService ledgerService;
    @Autowired private DeviceOperationService operationService;
    @Autowired private DataBackupService backupService;
    @Autowired private SupplementaryMonitoringService supplementaryMonitoringService;
    @Autowired private FileService fileService;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AccessScopeService accessScopeService;

    @GetMapping("/summary")
    public Result<Map<String, Long>> summary(HttpServletRequest request) {
        if (!accessScopeService.isGlobal((String) request.getAttribute("role"))) {
            return Result.ok(Map.of());
        }
        Map<String, Long> summary = new HashMap<>(ledgerService.summary());
        summary.putAll(operationService.summary());
        Map<String, Long> backupSummary = backupService.summary();
        summary.putAll(backupSummary);
        summary.compute("alerts", (key, value) -> (value == null ? 0L : value)
                + backupSummary.getOrDefault("backupAlerts", 0L));
        return Result.ok(summary);
    }

    @GetMapping("/backup")
    public Result<PageResult<DataBackupRecord>> backups(
            @RequestParam(required = false) Long stationId,
            @RequestParam(required = false) String backupType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String verificationStatus,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return Result.ok(backupService.records(stationId, backupType, status, verificationStatus,
                stations(request), page, size));
    }

    @PostMapping("/backup")
    public Result<DataBackupRecord> backup(@RequestBody DataBackupRequest body, HttpServletRequest request) {
        requireStation(body.getStationId(), request);
        return Result.ok(backupService.create(body, (Long) request.getAttribute("userId")));
    }

    @PostMapping("/backup/{id}/verify")
    public Result<DataBackupRecord> verifyBackup(@PathVariable Long id,
                                                  @RequestBody BackupVerificationRequest body,
                                                  HttpServletRequest request) {
        if (!"admin".equals(request.getAttribute("role"))) {
            return Result.error(403, "仅运维主管可确认备份恢复验证");
        }
        return Result.ok(backupService.verify(id, body, (Long) request.getAttribute("userId")));
    }

    @GetMapping("/operation")
    public Result<PageResult<DeviceOperationEvent>> operations(
            @RequestParam(required = false) Long stationId,
            @RequestParam(required = false) Long deviceId,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String filingStatus,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return Result.ok(operationService.events(
                stationId, deviceId, eventType, status, filingStatus,
                stations(request), devices(request), page, size));
    }

    @PostMapping("/operation")
    public Result<DeviceOperationEvent> operation(@RequestBody DeviceOperationEventRequest body,
                                                   HttpServletRequest request) {
        requireDevice(body.getDeviceId(), request);
        return Result.ok(operationService.create(body, (Long) request.getAttribute("userId")));
    }

    @PostMapping("/operation/{id}/review")
    public Result<DeviceOperationEvent> reviewOperation(@PathVariable Long id,
                                                         @RequestBody DeviceOperationReviewRequest body,
                                                         HttpServletRequest request) {
        if (!"admin".equals(request.getAttribute("role"))) {
            return Result.error(403, "仅运维主管可审批计划停运申请");
        }
        return Result.ok(operationService.review(id, body, (Long) request.getAttribute("userId")));
    }

    @PostMapping("/operation/{id}/start")
    public Result<DeviceOperationEvent> startOperation(@PathVariable Long id,
                                                        @RequestBody(required = false) Map<String, String> body,
                                                        HttpServletRequest request) {
        requireOperation(id, request);
        LocalDateTime actualStart = body == null ? null : parse(body.get("actualStart"));
        return Result.ok(operationService.start(id, actualStart,
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role")));
    }

    @PostMapping("/operation/{id}/recover")
    public Result<DeviceOperationEvent> recoverOperation(@PathVariable Long id,
                                                          @RequestBody DeviceOperationRecoveryRequest body,
                                                          HttpServletRequest request) {
        requireOperation(id, request);
        return Result.ok(operationService.recover(id, body,
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role")));
    }

    @PostMapping("/operation/{id}/filing")
    public Result<DeviceOperationEvent> fileOperation(@PathVariable Long id,
                                                       @RequestBody DeviceOperationFilingRequest body,
                                                       HttpServletRequest request) {
        if (!"admin".equals(request.getAttribute("role"))) {
            return Result.error(403, "仅运维主管可登记停运或仪器更换备案");
        }
        return Result.ok(operationService.file(id, body, (Long) request.getAttribute("userId")));
    }

    @GetMapping("/operation/{id}/supplementary")
    public Result<List<SupplementaryMonitoringRecord>> supplementaryRecords(@PathVariable Long id,
                                                                             HttpServletRequest request) {
        requireOperation(id, request);
        return Result.ok(supplementaryMonitoringService.records(id));
    }

    @GetMapping("/operation/{id}/supplementary/factors")
    public Result<List<Map<String, String>>> supplementaryFactors(@PathVariable Long id,
                                                                  HttpServletRequest request) {
        requireOperation(id, request);
        return Result.ok(supplementaryMonitoringService.expectedFactorOptions(id));
    }

    @PostMapping("/operation/{id}/supplementary")
    public Result<SupplementaryMonitoringRecord> createSupplementaryRecord(
            @PathVariable Long id,
            @RequestParam("data") String data,
            @RequestParam("file") MultipartFile file,
            HttpServletRequest request) throws IOException {
        requireOperation(id, request);
        SupplementaryMonitoringRequest body = objectMapper.readValue(data, SupplementaryMonitoringRequest.class);
        return Result.ok(supplementaryMonitoringService.create(
                id, body, file, (Long) request.getAttribute("userId")));
    }

    @PostMapping("/operation/supplementary/{id}/review")
    public Result<SupplementaryMonitoringRecord> reviewSupplementaryRecord(
            @PathVariable Long id,
            @RequestBody SupplementaryMonitoringReviewRequest body,
            HttpServletRequest request) {
        if (!"admin".equals(request.getAttribute("role"))) {
            return Result.error(403, "仅运维主管可审核人工补充监测记录");
        }
        return Result.ok(supplementaryMonitoringService.review(
                id, body, (Long) request.getAttribute("userId")));
    }

    @GetMapping("/operation/supplementary/{id}/download")
    public ResponseEntity<Resource> downloadSupplementaryReport(@PathVariable Long id,
                                                                 HttpServletRequest request) {
        SupplementaryMonitoringRecord record = supplementaryMonitoringService.requireRecord(id);
        requireStation(record.getStationId(), request);
        File file = fileService.getFile(record.getFilePath());
        if (!file.exists() || !file.isFile()) return ResponseEntity.notFound().build();
        String encoded = URLEncoder.encode(record.getFileName(), StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(file.length())
                .body(new FileSystemResource(file));
    }

    @GetMapping("/access")
    public Result<PageResult<StationAccessLog>> access(
            @RequestParam(required = false) Long stationId,
            @RequestParam(defaultValue = "false") boolean openOnly,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return Result.ok(ledgerService.accessLogs(stationId, openOnly, parse(startTime), parse(endTime),
                stations(request), page, size));
    }

    @PostMapping("/access")
    public Result<StationAccessLog> enter(@RequestBody StationAccessRequest body, HttpServletRequest request) {
        requireStation(body.getStationId(), request);
        return Result.ok(ledgerService.enter(body, (Long) request.getAttribute("userId")));
    }

    @PostMapping("/access/{id}/checkout")
    public Result<StationAccessLog> checkout(@PathVariable Long id,
                                             @RequestBody(required = false) Map<String, String> body,
                                             HttpServletRequest request) {
        LocalDateTime exitAt = body == null ? null : parse(body.get("exitAt"));
        return Result.ok(ledgerService.checkout(id, exitAt,
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role")));
    }

    @GetMapping("/parameter")
    public Result<PageResult<ParameterChangeLog>> parameters(
            @RequestParam(required = false) Long stationId,
            @RequestParam(required = false) Long deviceId,
            @RequestParam(required = false) String approvalStatus,
            @RequestParam(required = false) String applicationStatus,
            @RequestParam(required = false) String verificationResult,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return Result.ok(ledgerService.parameterLogs(
                stationId, deviceId, approvalStatus, applicationStatus,
                verificationResult, stations(request), devices(request), page, size));
    }

    @PostMapping("/parameter")
    public Result<ParameterChangeLog> parameter(@RequestBody ParameterChangeRequest body,
                                                HttpServletRequest request) {
        requireDevice(body.getDeviceId(), request);
        return Result.ok(ledgerService.changeParameter(body, (Long) request.getAttribute("userId")));
    }

    @PostMapping("/parameter/{id}/review")
    public Result<ParameterChangeLog> review(@PathVariable Long id,
                                             @RequestBody ParameterReviewRequest body,
                                             HttpServletRequest request) {
        if (!"admin".equals(request.getAttribute("role"))) {
            return Result.error(403, "仅运维主管可审批参数变更申请");
        }
        return Result.ok(ledgerService.reviewParameter(
                id, body, (Long) request.getAttribute("userId")));
    }

    @PostMapping("/parameter/{id}/apply")
    public Result<ParameterChangeLog> apply(@PathVariable Long id, HttpServletRequest request) {
        return Result.ok(ledgerService.applyParameter(
                id, (Long) request.getAttribute("userId"), (String) request.getAttribute("role")));
    }

    @PostMapping("/parameter/{id}/verify")
    public Result<ParameterChangeLog> verify(@PathVariable Long id, @RequestBody Map<String, Long> body) {
        return Result.ok(ledgerService.verifyParameter(id, body.get("qcRecordId")));
    }

    @GetMapping("/waste")
    public Result<PageResult<WasteLiquidLog>> waste(
            @RequestParam(required = false) Long stationId,
            @RequestParam(required = false) Long deviceId,
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return Result.ok(ledgerService.wasteLogs(stationId, deviceId, action,
                stations(request), devices(request), page, size));
    }

    @PostMapping("/waste")
    public Result<WasteLiquidLog> waste(@RequestBody WasteLiquidRequest body, HttpServletRequest request) {
        if (body.getDeviceId() != null) requireDevice(body.getDeviceId(), request);
        else requireStation(body.getStationId(), request);
        return Result.ok(ledgerService.recordWaste(body, (Long) request.getAttribute("userId")));
    }

    @GetMapping("/waste/inventory")
    public Result<List<WasteLiquidInventory>> inventory(@RequestParam(required = false) Long stationId,
                                                        HttpServletRequest request) {
        return Result.ok(ledgerService.wasteInventory(stationId, stations(request)));
    }

    @PostMapping("/waste/inventory/{id}/capacity")
    public Result<WasteLiquidInventory> capacity(@PathVariable Long id,
                                                  @RequestBody Map<String, BigDecimal> body) {
        return Result.ok(ledgerService.setWasteCapacity(id, body.get("capacity")));
    }

    private LocalDateTime parse(String value) {
        return value == null || value.isBlank() ? null : LocalDateTime.parse(value);
    }

    private Set<Long> stations(HttpServletRequest request) {
        return accessScopeService.stationIds((Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
    }

    private Set<Long> devices(HttpServletRequest request) {
        return accessScopeService.deviceIds((Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
    }

    private void requireStation(Long id, HttpServletRequest request) {
        accessScopeService.requireStation(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
    }

    private void requireDevice(Long id, HttpServletRequest request) {
        accessScopeService.requireDevice(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
    }

    private void requireOperation(Long id, HttpServletRequest request) {
        requireDevice(operationService.getById(id).getDeviceId(), request);
    }
}
