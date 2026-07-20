package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.dto.DeviceOperationEventRequest;
import com.zhongli.yunwei.dto.DeviceOperationFilingRequest;
import com.zhongli.yunwei.dto.DeviceOperationRecoveryRequest;
import com.zhongli.yunwei.dto.DeviceOperationReviewRequest;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceOperationEvent;
import com.zhongli.yunwei.entity.QcRecord;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.entity.SysUser;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.DeviceOperationEventMapper;
import com.zhongli.yunwei.mapper.QcRecordMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class DeviceOperationService {
    private static final Set<String> EVENT_TYPES = Set.of(
            "planned_shutdown", "fault_shutdown", "maintenance_shutdown",
            "backup_activation", "instrument_replacement");
    private static final Set<String> SHUTDOWN_TYPES = Set.of(
            "planned_shutdown", "fault_shutdown", "maintenance_shutdown");
    private static final Set<String> INTERRUPTION_CAUSES = Set.of(
            "infrastructure_failure", "complex_water_condition", "station_upgrade",
            "instrument_failure", "planned_maintenance", "force_majeure", "other");
    private static final Duration LONG_SHUTDOWN = Duration.ofDays(3);

    @Autowired private DeviceOperationEventMapper eventMapper;
    @Autowired private DeviceMapper deviceMapper;
    @Autowired private StationMapper stationMapper;
    @Autowired private SysUserMapper userMapper;
    @Autowired private QcRecordMapper qcRecordMapper;

    public PageResult<DeviceOperationEvent> events(Long stationId, Long deviceId,
                                                   String eventType, String status,
                                                   String filingStatus, int page, int size) {
        return events(stationId, deviceId, eventType, status, filingStatus,
                null, null, page, size);
    }

    public PageResult<DeviceOperationEvent> events(Long stationId, Long deviceId,
                                                   String eventType, String status,
                                                   String filingStatus,
                                                   Set<Long> allowedStationIds, Set<Long> allowedDeviceIds,
                                                   int page, int size) {
        synchronizeComplianceState();
        LambdaQueryWrapper<DeviceOperationEvent> wrapper = new LambdaQueryWrapper<>();
        if (stationId != null) wrapper.eq(DeviceOperationEvent::getStationId, stationId);
        if (deviceId != null) wrapper.eq(DeviceOperationEvent::getDeviceId, deviceId);
        if (hasText(eventType)) wrapper.eq(DeviceOperationEvent::getEventType, eventType);
        if (hasText(status)) wrapper.eq(DeviceOperationEvent::getStatus, status);
        if (hasText(filingStatus)) wrapper.eq(DeviceOperationEvent::getFilingStatus, filingStatus);
        if (allowedStationIds != null || allowedDeviceIds != null) {
            boolean noStations = allowedStationIds == null || allowedStationIds.isEmpty();
            boolean noDevices = allowedDeviceIds == null || allowedDeviceIds.isEmpty();
            if (noStations && noDevices) wrapper.eq(DeviceOperationEvent::getId, -1L);
            else wrapper.and(scope -> {
                boolean added = false;
                if (!noStations) {
                    scope.in(DeviceOperationEvent::getStationId, allowedStationIds);
                    added = true;
                }
                if (!noDevices) {
                    if (added) scope.or();
                    scope.in(DeviceOperationEvent::getDeviceId, allowedDeviceIds);
                }
            });
        }
        wrapper.orderByDesc(DeviceOperationEvent::getCreatedAt)
                .orderByDesc(DeviceOperationEvent::getId);
        Page<DeviceOperationEvent> result = eventMapper.selectPage(
                new Page<>(Math.max(1, page), Math.min(100, Math.max(1, size))), wrapper);
        fill(result.getRecords());
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    public DeviceOperationEvent getById(Long id) {
        return requireEvent(id);
    }

    @Transactional
    public DeviceOperationEvent create(DeviceOperationEventRequest request, Long operatorId) {
        if (request == null || request.getDeviceId() == null) {
            throw new IllegalArgumentException("请选择设备");
        }
        Device device = requireDevice(request.getDeviceId());
        String eventType = trim(request.getEventType());
        if (!EVENT_TYPES.contains(eventType)) {
            throw new IllegalArgumentException("请选择有效的设备运行事件类型");
        }
        if (!hasText(request.getReason())) throw new IllegalArgumentException("停运或更换原因不能为空");

        DeviceOperationEvent event = new DeviceOperationEvent();
        event.setStationId(device.getStationId());
        event.setDeviceId(device.getId());
        event.setTaskId(request.getTaskId());
        event.setEventType(eventType);
        initializeSupplementalMonitoring(event, device, request);
        event.setReason(request.getReason().trim());
        event.setPlannedStart(request.getPlannedStart());
        event.setPlannedEnd(request.getPlannedEnd());
        event.setSubstituteName(trim(request.getSubstituteName()));
        event.setSubstituteMn(trim(request.getSubstituteMn()));
        event.setSubstituteModel(trim(request.getSubstituteModel()));
        event.setSubstituteSerial(trim(request.getSubstituteSerial()));
        event.setOperatorId(operatorId);
        event.setRemark(trim(request.getRemark()));
        event.setRecoveryResult("pending");

        if ("planned_shutdown".equals(eventType)) {
            validatePlannedWindow(request.getPlannedStart(), request.getPlannedEnd());
            event.setStatus("pending_approval");
            event.setApprovalStatus("pending");
            initializePlannedFiling(event);
        } else {
            LocalDateTime actualStart = request.getActualStart() == null
                    ? LocalDateTime.now() : request.getActualStart();
            if (actualStart.isAfter(LocalDateTime.now().plusMinutes(1))) {
                throw new IllegalArgumentException("实际开始时间不能晚于当前时间");
            }
            if (requiresSubstitute(eventType)) validateSubstitute(request);
            event.setActualStart(actualStart);
            event.setStatus("active");
            event.setApprovalStatus("not_required");
            initializeActiveFiling(event);
        }
        eventMapper.insert(event);
        fill(List.of(event));
        return event;
    }

    @Transactional
    public DeviceOperationEvent review(Long id, DeviceOperationReviewRequest request, Long reviewerId) {
        DeviceOperationEvent event = requireEvent(id);
        if (!"planned_shutdown".equals(event.getEventType())
                || !"pending".equals(event.getApprovalStatus())) {
            throw new IllegalArgumentException("该计划停运申请已经审批或无需审批");
        }
        String action = request == null ? null : trim(request.getAction());
        if (!"approved".equals(action) && !"rejected".equals(action)) {
            throw new IllegalArgumentException("审批结果必须为通过或驳回");
        }
        if ("rejected".equals(action) && !hasText(request.getRemark())) {
            throw new IllegalArgumentException("驳回计划停运申请必须填写原因");
        }
        if ("approved".equals(action) && event.getPlannedStart() != null
                && !event.getPlannedStart().isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("计划开始时间已到，不能补做事前审批");
        }
        event.setApprovalStatus(action);
        event.setStatus("approved".equals(action) ? "approved" : "rejected");
        event.setReviewerId(reviewerId);
        event.setReviewedAt(LocalDateTime.now());
        event.setReviewRemark(trim(request.getRemark()));
        eventMapper.updateById(event);
        fill(List.of(event));
        return event;
    }

    @Transactional
    public DeviceOperationEvent start(Long id, LocalDateTime actualStart, Long userId, String role) {
        DeviceOperationEvent event = requireEvent(id);
        if (!"planned_shutdown".equals(event.getEventType()) || !"approved".equals(event.getStatus())) {
            throw new IllegalArgumentException("只有审批通过的计划停运才能开始");
        }
        requireOwnerOrAdmin(event, userId, role);
        LocalDateTime start = actualStart == null ? LocalDateTime.now() : actualStart;
        if (start.isAfter(LocalDateTime.now().plusMinutes(1))) {
            throw new IllegalArgumentException("实际开始时间不能晚于当前时间");
        }
        if (event.getReviewedAt() != null && start.isBefore(event.getReviewedAt())) {
            throw new IllegalArgumentException("实际停运时间不能早于审批时间");
        }
        refreshCompliance(event, start);
        if (Integer.valueOf(1).equals(event.getFilingRequired())
                && !"filed".equals(event.getFilingStatus())) {
            throw new IllegalArgumentException("预计停运超过3天，完成备案后才能开始停运");
        }
        event.setActualStart(start);
        event.setStatus("active");
        refreshCompliance(event, start);
        eventMapper.updateById(event);
        fill(List.of(event));
        return event;
    }

    @Transactional
    public DeviceOperationEvent recover(Long id, DeviceOperationRecoveryRequest request,
                                        Long userId, String role) {
        DeviceOperationEvent event = requireEvent(id);
        if (!"active".equals(event.getStatus()) || event.getActualStart() == null) {
            throw new IllegalArgumentException("只有正在停运或替换中的设备才能恢复");
        }
        requireOwnerOrAdmin(event, userId, role);
        if ("pending".equals(event.getSupplementalMonitoringStatus())) {
            throw new IllegalArgumentException("整站停运人工补充监测尚未审核通过，不能恢复运行");
        }
        if (request == null || request.getQcRecordId() == null) {
            throw new IllegalArgumentException("恢复运行前必须关联质控验证记录");
        }
        QcRecord qc = qcRecordMapper.selectById(request.getQcRecordId());
        if (qc == null) throw new IllegalArgumentException("质控记录不存在");
        if (!Objects.equals(qc.getDeviceId(), event.getDeviceId())) {
            throw new IllegalArgumentException("质控记录与运行事件设备不一致");
        }
        Device device = requireDevice(event.getDeviceId());
        String expectedPlan = recoveryPlan(device);
        if (!expectedPlan.equals(qc.getPlanCode())) {
            throw new IllegalArgumentException("恢复运行必须使用“" + recoveryPlanName(device) + "”质控记录");
        }
        if (qc.getPerformedAt() == null || qc.getPerformedAt().isBefore(event.getActualStart())) {
            throw new IllegalArgumentException("恢复质控时间不能早于设备停运或替换开始时间");
        }
        LocalDateTime end = request.getActualEnd() == null ? LocalDateTime.now() : request.getActualEnd();
        if (end.isBefore(qc.getPerformedAt())) {
            throw new IllegalArgumentException("恢复时间不能早于恢复质控时间");
        }
        if (end.isAfter(LocalDateTime.now().plusMinutes(1))) {
            throw new IllegalArgumentException("恢复时间不能晚于当前时间");
        }

        event.setRecoveryQcRecordId(qc.getId());
        event.setRecoveryResult("pass".equals(qc.getResult()) ? "pass" : "fail");
        if (hasText(request.getRemark())) event.setRemark(request.getRemark().trim());
        if ("pass".equals(event.getRecoveryResult())) {
            event.setActualEnd(end);
            event.setStatus("closed");
        }
        refreshCompliance(event, end);
        eventMapper.updateById(event);
        fill(List.of(event));
        return event;
    }

    @Transactional
    public DeviceOperationEvent file(Long id, DeviceOperationFilingRequest request, Long filerId) {
        DeviceOperationEvent event = requireEvent(id);
        refreshCompliance(event, LocalDateTime.now());
        if (!Integer.valueOf(1).equals(event.getFilingRequired())) {
            throw new IllegalArgumentException("该运行事件无需备案");
        }
        if ("planned_shutdown".equals(event.getEventType())
                && !"approved".equals(event.getApprovalStatus())) {
            throw new IllegalArgumentException("计划停运审批通过后才能登记备案");
        }
        if (request == null || !hasText(request.getReference())) {
            throw new IllegalArgumentException("备案编号或凭证不能为空");
        }
        LocalDateTime filedAt = request.getFiledAt() == null ? LocalDateTime.now() : request.getFiledAt();
        if (filedAt.isAfter(LocalDateTime.now().plusMinutes(1))) {
            throw new IllegalArgumentException("备案时间不能晚于当前时间");
        }
        event.setFiledAt(filedAt);
        event.setFilingReference(request.getReference().trim());
        event.setFilingRemark(trim(request.getRemark()));
        event.setFilingStatus("filed");
        if (event.getReviewerId() == null) event.setReviewerId(filerId);
        eventMapper.updateById(event);
        fill(List.of(event));
        return event;
    }

    public Map<String, Long> summary() {
        synchronizeComplianceState();
        Map<String, Long> summary = new HashMap<>();
        summary.put("pendingOperationApprovals", eventMapper.selectCount(
                new LambdaQueryWrapper<DeviceOperationEvent>()
                        .eq(DeviceOperationEvent::getStatus, "pending_approval")));
        summary.put("activeOperationEvents", eventMapper.selectCount(
                new LambdaQueryWrapper<DeviceOperationEvent>()
                        .eq(DeviceOperationEvent::getStatus, "active")));
        summary.put("failedRecoveryEvents", eventMapper.selectCount(
                new LambdaQueryWrapper<DeviceOperationEvent>()
                        .eq(DeviceOperationEvent::getStatus, "active")
                        .eq(DeviceOperationEvent::getRecoveryResult, "fail")));
        summary.put("pendingOperationFilings", eventMapper.selectCount(
                new LambdaQueryWrapper<DeviceOperationEvent>()
                        .eq(DeviceOperationEvent::getFilingStatus, "pending")));
        summary.put("overdueOperationFilings", eventMapper.selectCount(
                new LambdaQueryWrapper<DeviceOperationEvent>()
                        .eq(DeviceOperationEvent::getFilingStatus, "overdue")));
        summary.put("pendingSupplementalMonitoring", eventMapper.selectCount(
                new LambdaQueryWrapper<DeviceOperationEvent>()
                        .eq(DeviceOperationEvent::getSupplementalMonitoringStatus, "pending")));
        return summary;
    }

    private void initializeSupplementalMonitoring(DeviceOperationEvent event, Device device,
                                                   DeviceOperationEventRequest request) {
        boolean stationWide = Integer.valueOf(1).equals(request.getStationWide());
        if (stationWide && !SHUTDOWN_TYPES.contains(event.getEventType())) {
            throw new IllegalArgumentException("整站停运仅适用于计划、故障或维修停运事件");
        }
        event.setStationWide(stationWide ? 1 : 0);
        event.setSupplementalMonitoringStatus("not_required");
        event.setInterruptionCause(null);
        event.setSupplementalExemptionReason(null);
        if (!stationWide || !isSurfaceWater(device)) return;

        String cause = trim(request.getInterruptionCause());
        if (!INTERRUPTION_CAUSES.contains(cause)) {
            throw new IllegalArgumentException("整站停运必须选择有效的监测中断原因");
        }
        event.setInterruptionCause(cause);
        if ("force_majeure".equals(cause)) {
            if (!hasText(request.getSupplementalExemptionReason())) {
                throw new IllegalArgumentException("不可抗力无法人工采样时必须填写豁免原因");
            }
            event.setSupplementalMonitoringStatus("exempt");
            event.setSupplementalExemptionReason(request.getSupplementalExemptionReason().trim());
        } else {
            event.setSupplementalMonitoringStatus("pending");
        }
    }

    private void synchronizeComplianceState() {
        List<DeviceOperationEvent> candidates = eventMapper.selectList(
                new LambdaQueryWrapper<DeviceOperationEvent>()
                        .eq(DeviceOperationEvent::getStatus, "active")
                        .or(w -> w.eq(DeviceOperationEvent::getFilingRequired, 1)
                                .ne(DeviceOperationEvent::getFilingStatus, "filed")));
        LocalDateTime now = LocalDateTime.now();
        for (DeviceOperationEvent event : candidates) {
            String beforeStatus = event.getFilingStatus();
            Integer beforeRequired = event.getFilingRequired();
            LocalDateTime beforeDeadline = event.getFilingDeadline();
            refreshCompliance(event, now);
            if (!Objects.equals(beforeStatus, event.getFilingStatus())
                    || !Objects.equals(beforeRequired, event.getFilingRequired())
                    || !Objects.equals(beforeDeadline, event.getFilingDeadline())) {
                eventMapper.updateById(event);
            }
        }
    }

    private void initializePlannedFiling(DeviceOperationEvent event) {
        if (longerThanThreeDays(event.getPlannedStart(), event.getPlannedEnd())) {
            event.setFilingRequired(1);
            event.setFilingDeadline(event.getPlannedStart());
            event.setFilingStatus("pending");
        } else {
            event.setFilingRequired(0);
            event.setFilingStatus("not_required");
        }
    }

    private void initializeActiveFiling(DeviceOperationEvent event) {
        if (requiresSubstitute(event.getEventType())) {
            event.setFilingRequired(1);
            event.setFilingDeadline(event.getActualStart().plusDays(7));
            event.setFilingStatus("pending");
        } else {
            event.setFilingRequired(0);
            event.setFilingDeadline(event.getActualStart().plusDays(3));
            event.setFilingStatus("not_required");
        }
    }

    private void refreshCompliance(DeviceOperationEvent event, LocalDateTime reference) {
        if ("filed".equals(event.getFilingStatus())) return;
        LocalDateTime start = event.getActualStart() != null ? event.getActualStart() : event.getPlannedStart();
        LocalDateTime end = event.getActualEnd() != null ? event.getActualEnd()
                : "active".equals(event.getStatus()) ? reference : event.getPlannedEnd();
        boolean substitute = requiresSubstitute(event.getEventType());
        boolean longShutdown = longerThanThreeDays(start, end);
        if (substitute || longShutdown || Integer.valueOf(1).equals(event.getFilingRequired())) {
            event.setFilingRequired(1);
            if (event.getFilingDeadline() == null && start != null) {
                event.setFilingDeadline(substitute ? start.plusDays(7) : start.plusDays(3));
            }
            event.setFilingStatus(event.getFilingDeadline() != null
                    && reference.isAfter(event.getFilingDeadline()) ? "overdue" : "pending");
        } else {
            event.setFilingRequired(0);
            event.setFilingStatus("not_required");
        }
    }

    private void validatePlannedWindow(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null) throw new IllegalArgumentException("计划停运必须填写开始和结束时间");
        if (!end.isAfter(start)) throw new IllegalArgumentException("计划结束时间必须晚于开始时间");
        if (!start.isAfter(LocalDateTime.now())) throw new IllegalArgumentException("计划开始时间必须晚于当前时间");
    }

    private void validateSubstitute(DeviceOperationEventRequest request) {
        if (!hasText(request.getSubstituteName())) {
            throw new IllegalArgumentException("启用备用或更换仪器时必须填写仪器名称");
        }
        if (!hasText(request.getSubstituteSerial()) && !hasText(request.getSubstituteMn())) {
            throw new IllegalArgumentException("启用备用或更换仪器时必须填写序列号或MN");
        }
    }

    private String recoveryPlan(Device device) {
        return isWater(device) ? "water_restart_verification" : "air_maintenance_verification";
    }

    private String recoveryPlanName(Device device) {
        return isWater(device) ? "停运恢复质控核查" : "维护后校准与恢复确认";
    }

    private boolean isWater(Device device) {
        String mode = (String.valueOf(device.getMonitoringMode()) + " " + String.valueOf(device.getType()))
                .toLowerCase();
        return mode.contains("water") || mode.contains("水");
    }

    private boolean isSurfaceWater(Device device) {
        return "surface_water".equalsIgnoreCase(trim(device.getMonitoringMode()));
    }

    private void requireOwnerOrAdmin(DeviceOperationEvent event, Long userId, String role) {
        if (!"admin".equals(role) && !Objects.equals(event.getOperatorId(), userId)) {
            throw new IllegalArgumentException("只能由登记人或运维主管操作该运行事件");
        }
    }

    private Device requireDevice(Long id) {
        Device device = deviceMapper.selectById(id);
        if (device == null) throw new IllegalArgumentException("设备不存在");
        return device;
    }

    private DeviceOperationEvent requireEvent(Long id) {
        DeviceOperationEvent event = eventMapper.selectById(id);
        if (event == null) throw new IllegalArgumentException("设备运行事件不存在");
        return event;
    }

    private void fill(List<DeviceOperationEvent> events) {
        if (events == null || events.isEmpty()) return;
        Set<Long> stationIds = new HashSet<>();
        Set<Long> deviceIds = new HashSet<>();
        Set<Long> userIds = new HashSet<>();
        for (DeviceOperationEvent event : events) {
            if (event.getStationId() != null) stationIds.add(event.getStationId());
            if (event.getDeviceId() != null) deviceIds.add(event.getDeviceId());
            if (event.getOperatorId() != null) userIds.add(event.getOperatorId());
            if (event.getReviewerId() != null) userIds.add(event.getReviewerId());
            LocalDateTime end = event.getActualEnd() == null ? LocalDateTime.now() : event.getActualEnd();
            if (event.getActualStart() != null) {
                event.setDurationHours(Math.max(0, Duration.between(event.getActualStart(), end).toHours()));
            }
        }
        Map<Long, String> stations = new HashMap<>();
        if (!stationIds.isEmpty()) for (Station station : stationMapper.selectBatchIds(stationIds)) {
            stations.put(station.getId(), station.getName());
        }
        Map<Long, String> devices = new HashMap<>();
        if (!deviceIds.isEmpty()) for (Device device : deviceMapper.selectBatchIds(deviceIds)) {
            devices.put(device.getId(), device.getName());
        }
        Map<Long, String> users = new HashMap<>();
        if (!userIds.isEmpty()) for (SysUser user : userMapper.selectBatchIds(userIds)) {
            users.put(user.getId(), user.getRealName() == null ? user.getUsername() : user.getRealName());
        }
        for (DeviceOperationEvent event : events) {
            event.setStationName(stations.get(event.getStationId()));
            event.setDeviceName(devices.get(event.getDeviceId()));
            event.setOperatorName(users.get(event.getOperatorId()));
            event.setReviewerName(users.get(event.getReviewerId()));
        }
    }

    private boolean longerThanThreeDays(LocalDateTime start, LocalDateTime end) {
        return start != null && end != null && Duration.between(start, end).compareTo(LONG_SHUTDOWN) > 0;
    }

    private boolean requiresSubstitute(String eventType) {
        return "backup_activation".equals(eventType) || "instrument_replacement".equals(eventType);
    }

    private String trim(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
