package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.dto.ParameterChangeRequest;
import com.zhongli.yunwei.dto.ParameterReviewRequest;
import com.zhongli.yunwei.dto.StationAccessRequest;
import com.zhongli.yunwei.dto.WasteLiquidRequest;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.entity.ParameterChangeLog;
import com.zhongli.yunwei.entity.QcRecord;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.entity.StationAccessLog;
import com.zhongli.yunwei.entity.SysUser;
import com.zhongli.yunwei.entity.WasteLiquidInventory;
import com.zhongli.yunwei.entity.WasteLiquidLog;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import com.zhongli.yunwei.mapper.ParameterChangeLogMapper;
import com.zhongli.yunwei.mapper.QcRecordMapper;
import com.zhongli.yunwei.mapper.StationAccessLogMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import com.zhongli.yunwei.mapper.WasteLiquidInventoryMapper;
import com.zhongli.yunwei.mapper.WasteLiquidLogMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class LedgerService {
    @Autowired private StationAccessLogMapper accessMapper;
    @Autowired private ParameterChangeLogMapper parameterMapper;
    @Autowired private WasteLiquidLogMapper wasteMapper;
    @Autowired private WasteLiquidInventoryMapper inventoryMapper;
    @Autowired private StationMapper stationMapper;
    @Autowired private DeviceMapper deviceMapper;
    @Autowired private FactorMapper factorMapper;
    @Autowired private SysUserMapper userMapper;
    @Autowired private QcRecordMapper qcRecordMapper;

    public PageResult<StationAccessLog> accessLogs(Long stationId, boolean openOnly,
                                                   LocalDateTime start, LocalDateTime end,
                                                   int page, int size) {
        return accessLogs(stationId, openOnly, start, end, null, page, size);
    }

    public PageResult<StationAccessLog> accessLogs(Long stationId, boolean openOnly,
                                                   LocalDateTime start, LocalDateTime end,
                                                   Set<Long> allowedStationIds, int page, int size) {
        LambdaQueryWrapper<StationAccessLog> wrapper = new LambdaQueryWrapper<>();
        if (stationId != null) wrapper.eq(StationAccessLog::getStationId, stationId);
        if (openOnly) wrapper.isNull(StationAccessLog::getExitAt);
        if (start != null) wrapper.ge(StationAccessLog::getEntryAt, start);
        if (end != null) wrapper.le(StationAccessLog::getEntryAt, end);
        applyStationScope(wrapper, allowedStationIds);
        wrapper.orderByDesc(StationAccessLog::getEntryAt).orderByDesc(StationAccessLog::getId);
        Page<StationAccessLog> result = accessMapper.selectPage(page(page, size), wrapper);
        fillAccess(result.getRecords());
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    @Transactional
    public StationAccessLog enter(StationAccessRequest request, Long operatorId) {
        if (request == null || request.getStationId() == null) throw new IllegalArgumentException("请选择站点");
        requireStation(request.getStationId());
        if (!hasText(request.getVisitorName())) throw new IllegalArgumentException("进站人员不能为空");
        if (!hasText(request.getReason())) throw new IllegalArgumentException("进站事由不能为空");
        StationAccessLog log = new StationAccessLog();
        log.setStationId(request.getStationId());
        log.setTaskId(request.getTaskId());
        log.setVisitorName(request.getVisitorName().trim());
        log.setOrganization(request.getOrganization());
        log.setContact(request.getContact());
        log.setEntryAt(request.getEntryAt() == null ? LocalDateTime.now() : request.getEntryAt());
        log.setReason(request.getReason());
        log.setEscortName(request.getEscortName());
        log.setOperatorId(operatorId);
        log.setRemark(request.getRemark());
        accessMapper.insert(log);
        fillAccess(List.of(log));
        return log;
    }

    @Transactional
    public StationAccessLog checkout(Long id, LocalDateTime exitAt, Long userId, String role) {
        StationAccessLog log = accessMapper.selectById(id);
        if (log == null) throw new IllegalArgumentException("进出站记录不存在");
        if (log.getExitAt() != null) throw new IllegalArgumentException("该记录已经签退");
        if (!"admin".equals(role) && !java.util.Objects.equals(log.getOperatorId(), userId)) {
            throw new IllegalArgumentException("只能签退本人登记的进站记录");
        }
        LocalDateTime actualExit = exitAt == null ? LocalDateTime.now() : exitAt;
        if (actualExit.isBefore(log.getEntryAt())) throw new IllegalArgumentException("离站时间不能早于进站时间");
        log.setExitAt(actualExit);
        accessMapper.updateById(log);
        fillAccess(List.of(log));
        return log;
    }

    public PageResult<ParameterChangeLog> parameterLogs(Long stationId, Long deviceId,
                                                        String approvalStatus, String applicationStatus,
                                                        String verificationResult,
                                                        int page, int size) {
        return parameterLogs(stationId, deviceId, approvalStatus, applicationStatus,
                verificationResult, null, null, page, size);
    }

    public PageResult<ParameterChangeLog> parameterLogs(Long stationId, Long deviceId,
                                                        String approvalStatus, String applicationStatus,
                                                        String verificationResult,
                                                        Set<Long> allowedStationIds, Set<Long> allowedDeviceIds,
                                                        int page, int size) {
        LambdaQueryWrapper<ParameterChangeLog> wrapper = new LambdaQueryWrapper<>();
        if (stationId != null) wrapper.eq(ParameterChangeLog::getStationId, stationId);
        if (deviceId != null) wrapper.eq(ParameterChangeLog::getDeviceId, deviceId);
        if (hasText(approvalStatus)) wrapper.eq(ParameterChangeLog::getApprovalStatus, approvalStatus);
        if ("pending".equals(applicationStatus)) wrapper.isNull(ParameterChangeLog::getAppliedAt);
        if ("applied".equals(applicationStatus)) wrapper.isNotNull(ParameterChangeLog::getAppliedAt);
        if (hasText(verificationResult)) wrapper.eq(ParameterChangeLog::getVerificationResult, verificationResult);
        applyParameterScope(wrapper, allowedStationIds, allowedDeviceIds);
        wrapper.orderByDesc(ParameterChangeLog::getChangedAt).orderByDesc(ParameterChangeLog::getId);
        Page<ParameterChangeLog> result = parameterMapper.selectPage(page(page, size), wrapper);
        fillParameters(result.getRecords());
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    @Transactional
    public ParameterChangeLog changeParameter(ParameterChangeRequest request, Long operatorId) {
        if (request == null || request.getDeviceId() == null) throw new IllegalArgumentException("请选择设备");
        Device device = requireDevice(request.getDeviceId());
        if (!hasText(request.getParameterName())) throw new IllegalArgumentException("参数名称不能为空");
        if (!hasText(request.getBeforeValue()) || !hasText(request.getAfterValue())) {
            throw new IllegalArgumentException("变更前后参数值不能为空");
        }
        if (!hasText(request.getReason())) throw new IllegalArgumentException("参数变更原因不能为空");
        if (request.getQcRecordId() != null) {
            throw new IllegalArgumentException("参数变更申请审批并实施后才能关联质控记录");
        }
        ParameterChangeLog log = new ParameterChangeLog();
        log.setStationId(device.getStationId());
        log.setDeviceId(device.getId());
        log.setTaskId(request.getTaskId());
        log.setFactorCode(request.getFactorCode());
        log.setParameterName(request.getParameterName());
        log.setParameterUnit(request.getParameterUnit());
        log.setBeforeValue(request.getBeforeValue());
        log.setAfterValue(request.getAfterValue());
        log.setReason(request.getReason());
        log.setChangedAt(request.getChangedAt() == null ? LocalDateTime.now() : request.getChangedAt());
        log.setApprovalStatus("pending");
        log.setVerificationResult("pending");
        log.setOperatorId(operatorId);
        log.setRemark(request.getRemark());
        parameterMapper.insert(log);
        fillParameters(List.of(log));
        return log;
    }

    @Transactional
    public ParameterChangeLog reviewParameter(Long id, ParameterReviewRequest request, Long reviewerId) {
        ParameterChangeLog log = requireParameter(id);
        if (!"pending".equals(log.getApprovalStatus())) {
            throw new IllegalArgumentException("该参数变更申请已经审批");
        }
        String action = request == null ? null : request.getAction();
        if (!"approved".equals(action) && !"rejected".equals(action)) {
            throw new IllegalArgumentException("审批结果必须为通过或驳回");
        }
        if ("rejected".equals(action) && !hasText(request.getRemark())) {
            throw new IllegalArgumentException("驳回参数变更申请必须填写原因");
        }
        log.setApprovalStatus(action);
        log.setReviewerId(reviewerId);
        log.setReviewedAt(LocalDateTime.now());
        log.setReviewRemark(request.getRemark());
        parameterMapper.updateById(log);
        fillParameters(List.of(log));
        return log;
    }

    @Transactional
    public ParameterChangeLog applyParameter(Long id, Long userId, String role) {
        ParameterChangeLog log = requireParameter(id);
        if (!"approved".equals(log.getApprovalStatus())) {
            throw new IllegalArgumentException("参数变更申请审批通过后才能实施");
        }
        if (log.getAppliedAt() != null) throw new IllegalArgumentException("该参数变更已经实施");
        if (!"admin".equals(role) && !java.util.Objects.equals(log.getOperatorId(), userId)) {
            throw new IllegalArgumentException("只能由申请人或运维主管确认参数变更实施");
        }
        log.setAppliedAt(LocalDateTime.now());
        parameterMapper.updateById(log);
        fillParameters(List.of(log));
        return log;
    }

    @Transactional
    public ParameterChangeLog verifyParameter(Long id, Long qcRecordId) {
        ParameterChangeLog log = requireParameter(id);
        if (!"approved".equals(log.getApprovalStatus()) || log.getAppliedAt() == null) {
            throw new IllegalArgumentException("参数变更审批并实施后才能进行质控验证");
        }
        applyQcVerification(log, qcRecordId);
        parameterMapper.updateById(log);
        fillParameters(List.of(log));
        return log;
    }

    public PageResult<WasteLiquidLog> wasteLogs(Long stationId, Long deviceId, String action,
                                                int page, int size) {
        return wasteLogs(stationId, deviceId, action, null, null, page, size);
    }

    public PageResult<WasteLiquidLog> wasteLogs(Long stationId, Long deviceId, String action,
                                                Set<Long> allowedStationIds, Set<Long> allowedDeviceIds,
                                                int page, int size) {
        LambdaQueryWrapper<WasteLiquidLog> wrapper = new LambdaQueryWrapper<>();
        if (stationId != null) wrapper.eq(WasteLiquidLog::getStationId, stationId);
        if (deviceId != null) wrapper.eq(WasteLiquidLog::getDeviceId, deviceId);
        if (hasText(action)) wrapper.eq(WasteLiquidLog::getAction, action);
        applyWasteScope(wrapper, allowedStationIds, allowedDeviceIds);
        wrapper.orderByDesc(WasteLiquidLog::getOccurredAt).orderByDesc(WasteLiquidLog::getId);
        Page<WasteLiquidLog> result = wasteMapper.selectPage(page(page, size), wrapper);
        fillWaste(result.getRecords());
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    @Transactional
    public WasteLiquidLog recordWaste(WasteLiquidRequest request, Long operatorId) {
        validateWaste(request);
        Device device = request.getDeviceId() == null ? null : requireDevice(request.getDeviceId());
        Long stationId = request.getStationId() != null ? request.getStationId()
                : device == null ? null : device.getStationId();
        if (stationId == null) throw new IllegalArgumentException("请选择站点");
        requireStation(stationId);
        if (device != null && device.getStationId() != null && !device.getStationId().equals(stationId)) {
            throw new IllegalArgumentException("设备不属于所选站点");
        }
        if ("collect".equals(request.getAction()) && !hasText(request.getContainerNo())) {
            throw new IllegalArgumentException("收集废液时必须填写容器编号");
        }
        if ("transfer".equals(request.getAction())
                && (!hasText(request.getDestination()) || !hasText(request.getReceiver()))) {
            throw new IllegalArgumentException("转运废液时必须填写去向和接收人");
        }

        inventoryMapper.ensureRow(stationId, request.getWasteType(), request.getUnit());
        WasteLiquidInventory inventory = inventoryMapper.selectForUpdate(
                stationId, request.getWasteType(), request.getUnit());
        BigDecimal current = inventory.getQuantity() == null ? BigDecimal.ZERO : inventory.getQuantity();
        BigDecimal delta = "collect".equals(request.getAction())
                ? request.getQuantity() : request.getQuantity().negate();
        BigDecimal balance = current.add(delta);
        if (balance.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("废液结存不足，当前结存 " + current.stripTrailingZeros().toPlainString()
                    + " " + request.getUnit());
        }
        if (inventory.getStorageCapacity() != null
                && balance.compareTo(inventory.getStorageCapacity()) > 0) {
            throw new IllegalArgumentException("登记后将超过废液暂存容量");
        }
        inventory.setQuantity(balance);
        inventoryMapper.updateById(inventory);

        WasteLiquidLog log = new WasteLiquidLog();
        log.setStationId(stationId);
        log.setDeviceId(request.getDeviceId());
        log.setTaskId(request.getTaskId());
        log.setAction(request.getAction());
        log.setWasteType(request.getWasteType());
        log.setQuantity(delta);
        log.setUnit(request.getUnit());
        log.setBalanceAfter(balance);
        log.setContainerNo(request.getContainerNo());
        log.setDestination(request.getDestination());
        log.setManifestNo(request.getManifestNo());
        log.setReceiver(request.getReceiver());
        log.setOccurredAt(request.getOccurredAt() == null ? LocalDateTime.now() : request.getOccurredAt());
        log.setOperatorId(operatorId);
        log.setRemark(request.getRemark());
        wasteMapper.insert(log);
        fillWaste(List.of(log));
        return log;
    }

    public List<WasteLiquidInventory> wasteInventory(Long stationId) {
        return wasteInventory(stationId, null);
    }

    public List<WasteLiquidInventory> wasteInventory(Long stationId, Set<Long> allowedStationIds) {
        LambdaQueryWrapper<WasteLiquidInventory> wrapper = new LambdaQueryWrapper<>();
        if (stationId != null) wrapper.eq(WasteLiquidInventory::getStationId, stationId);
        if (allowedStationIds != null) {
            if (allowedStationIds.isEmpty()) wrapper.eq(WasteLiquidInventory::getStationId, -1L);
            else wrapper.in(WasteLiquidInventory::getStationId, allowedStationIds);
        }
        wrapper.orderByAsc(WasteLiquidInventory::getStationId).orderByAsc(WasteLiquidInventory::getWasteType);
        List<WasteLiquidInventory> rows = inventoryMapper.selectList(wrapper);
        Map<Long, String> stations = stationNames(rows.stream().map(WasteLiquidInventory::getStationId).collect(java.util.stream.Collectors.toSet()));
        for (WasteLiquidInventory row : rows) {
            row.setStationName(stations.get(row.getStationId()));
            if (row.getStorageCapacity() != null && row.getStorageCapacity().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal ratio = row.getQuantity().divide(row.getStorageCapacity(), 4, java.math.RoundingMode.HALF_UP);
                row.setInventoryStatus(ratio.compareTo(BigDecimal.ONE) >= 0 ? "full"
                        : ratio.compareTo(new BigDecimal("0.8")) >= 0 ? "near_capacity" : "normal");
            } else {
                row.setInventoryStatus(row.getQuantity().compareTo(BigDecimal.ZERO) > 0 ? "stored" : "empty");
            }
        }
        return rows;
    }

    @Transactional
    public WasteLiquidInventory setWasteCapacity(Long id, BigDecimal capacity) {
        if (capacity == null || capacity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("暂存容量必须大于0");
        }
        WasteLiquidInventory inventory = inventoryMapper.selectById(id);
        if (inventory == null) throw new IllegalArgumentException("废液库存记录不存在");
        if (inventory.getQuantity() != null && capacity.compareTo(inventory.getQuantity()) < 0) {
            throw new IllegalArgumentException("暂存容量不能小于当前结存");
        }
        inventory.setStorageCapacity(capacity);
        inventoryMapper.updateById(inventory);
        return inventory;
    }

    private void applyStationScope(LambdaQueryWrapper<StationAccessLog> wrapper, Set<Long> stationIds) {
        if (stationIds == null) return;
        if (stationIds.isEmpty()) wrapper.eq(StationAccessLog::getStationId, -1L);
        else wrapper.in(StationAccessLog::getStationId, stationIds);
    }

    private void applyParameterScope(LambdaQueryWrapper<ParameterChangeLog> wrapper,
                                     Set<Long> stationIds, Set<Long> deviceIds) {
        if (stationIds == null && deviceIds == null) return;
        if ((stationIds == null || stationIds.isEmpty()) && (deviceIds == null || deviceIds.isEmpty())) {
            wrapper.eq(ParameterChangeLog::getId, -1L);
            return;
        }
        wrapper.and(scope -> {
            boolean hasStation = stationIds != null && !stationIds.isEmpty();
            if (hasStation) scope.in(ParameterChangeLog::getStationId, stationIds);
            if (deviceIds != null && !deviceIds.isEmpty()) {
                if (hasStation) scope.or();
                scope.in(ParameterChangeLog::getDeviceId, deviceIds);
            }
        });
    }

    private void applyWasteScope(LambdaQueryWrapper<WasteLiquidLog> wrapper,
                                 Set<Long> stationIds, Set<Long> deviceIds) {
        if (stationIds == null && deviceIds == null) return;
        if ((stationIds == null || stationIds.isEmpty()) && (deviceIds == null || deviceIds.isEmpty())) {
            wrapper.eq(WasteLiquidLog::getId, -1L);
            return;
        }
        wrapper.and(scope -> {
            boolean hasStation = stationIds != null && !stationIds.isEmpty();
            if (hasStation) scope.in(WasteLiquidLog::getStationId, stationIds);
            if (deviceIds != null && !deviceIds.isEmpty()) {
                if (hasStation) scope.or();
                scope.in(WasteLiquidLog::getDeviceId, deviceIds);
            }
        });
    }

    public Map<String, Long> summary() {
        LocalDateTime overdueBefore = LocalDateTime.now().minusHours(12);
        long openAccess = accessMapper.selectCount(new LambdaQueryWrapper<StationAccessLog>().isNull(StationAccessLog::getExitAt));
        long overdueAccess = accessMapper.selectCount(new LambdaQueryWrapper<StationAccessLog>()
                .isNull(StationAccessLog::getExitAt).lt(StationAccessLog::getEntryAt, overdueBefore));
        long pendingApprovals = parameterMapper.selectCount(new LambdaQueryWrapper<ParameterChangeLog>()
                .eq(ParameterChangeLog::getApprovalStatus, "pending"));
        long pendingImplementation = parameterMapper.selectCount(new LambdaQueryWrapper<ParameterChangeLog>()
                .eq(ParameterChangeLog::getApprovalStatus, "approved")
                .isNull(ParameterChangeLog::getAppliedAt));
        long pendingParameters = parameterMapper.selectCount(new LambdaQueryWrapper<ParameterChangeLog>()
                .eq(ParameterChangeLog::getApprovalStatus, "approved")
                .isNotNull(ParameterChangeLog::getAppliedAt)
                .eq(ParameterChangeLog::getVerificationResult, "pending"));
        long failedParameters = parameterMapper.selectCount(new LambdaQueryWrapper<ParameterChangeLog>()
                .eq(ParameterChangeLog::getApprovalStatus, "approved")
                .eq(ParameterChangeLog::getVerificationResult, "fail"));
        List<WasteLiquidInventory> inventories = inventoryMapper.selectList(
                new LambdaQueryWrapper<WasteLiquidInventory>().gt(WasteLiquidInventory::getQuantity, BigDecimal.ZERO));
        long nearCapacity = inventories.stream().filter(row -> row.getStorageCapacity() != null
                && row.getStorageCapacity().compareTo(BigDecimal.ZERO) > 0
                && row.getQuantity().divide(row.getStorageCapacity(), 4, java.math.RoundingMode.HALF_UP)
                .compareTo(new BigDecimal("0.8")) >= 0).count();
        Map<String, Long> result = new LinkedHashMap<>();
        result.put("openAccess", openAccess);
        result.put("overdueAccess", overdueAccess);
        result.put("pendingApprovals", pendingApprovals);
        result.put("pendingImplementation", pendingImplementation);
        result.put("pendingParameters", pendingParameters);
        result.put("failedParameters", failedParameters);
        result.put("storedWasteTypes", (long) inventories.size());
        result.put("nearCapacity", nearCapacity);
        result.put("alerts", overdueAccess + pendingApprovals + pendingImplementation
                + pendingParameters + failedParameters + nearCapacity);
        return result;
    }

    private void applyQcVerification(ParameterChangeLog log, Long qcRecordId) {
        if (qcRecordId == null) throw new IllegalArgumentException("请选择质控记录");
        QcRecord qc = qcRecordMapper.selectById(qcRecordId);
        if (qc == null) throw new IllegalArgumentException("质控记录不存在");
        if (!qc.getDeviceId().equals(log.getDeviceId())) throw new IllegalArgumentException("质控记录不属于该设备");
        if (qc.getPerformedAt() == null || qc.getPerformedAt().isBefore(log.getAppliedAt())) {
            throw new IllegalArgumentException("验证质控时间不能早于参数实际实施时间");
        }
        if (!Set.of("pass", "fail").contains(qc.getResult())) {
            throw new IllegalArgumentException("质控记录尚无有效验证结论");
        }
        log.setQcRecordId(qcRecordId);
        log.setVerificationResult(qc.getResult());
    }

    private void validateWaste(WasteLiquidRequest request) {
        if (request == null || !Set.of("collect", "transfer").contains(request.getAction())) {
            throw new IllegalArgumentException("废液操作必须为收集或转运");
        }
        if (!hasText(request.getWasteType())) throw new IllegalArgumentException("废液类型不能为空");
        if (!hasText(request.getUnit())) throw new IllegalArgumentException("计量单位不能为空");
        if (request.getQuantity() == null || request.getQuantity().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("废液数量必须大于0");
        }
    }

    private void fillAccess(List<StationAccessLog> rows) {
        Map<Long, String> stations = stationNames(ids(rows, StationAccessLog::getStationId));
        Map<Long, String> users = userNames(ids(rows, StationAccessLog::getOperatorId));
        LocalDateTime now = LocalDateTime.now();
        for (StationAccessLog row : rows) {
            row.setStationName(stations.get(row.getStationId()));
            row.setOperatorName(users.get(row.getOperatorId()));
            LocalDateTime end = row.getExitAt() == null ? now : row.getExitAt();
            row.setDurationMinutes(Math.max(0, Duration.between(row.getEntryAt(), end).toMinutes()));
            row.setAccessStatus(row.getExitAt() != null ? "closed"
                    : row.getEntryAt().isBefore(now.minusHours(12)) ? "overdue" : "open");
        }
    }

    private void fillParameters(List<ParameterChangeLog> rows) {
        Map<Long, String> stations = stationNames(ids(rows, ParameterChangeLog::getStationId));
        Map<Long, String> devices = deviceNames(ids(rows, ParameterChangeLog::getDeviceId));
        Set<Long> userIds = ids(rows, ParameterChangeLog::getOperatorId);
        userIds.addAll(ids(rows, ParameterChangeLog::getReviewerId));
        Map<Long, String> users = userNames(userIds);
        Set<String> codes = new HashSet<>();
        rows.forEach(row -> { if (row.getFactorCode() != null) codes.add(row.getFactorCode()); });
        Map<String, String> factors = new HashMap<>();
        if (!codes.isEmpty()) for (Factor factor : factorMapper.selectList(new LambdaQueryWrapper<Factor>().in(Factor::getCode, codes))) factors.put(factor.getCode(), factor.getName());
        for (ParameterChangeLog row : rows) {
            row.setStationName(stations.get(row.getStationId()));
            row.setDeviceName(devices.get(row.getDeviceId()));
            row.setOperatorName(users.get(row.getOperatorId()));
            row.setReviewerName(users.get(row.getReviewerId()));
            row.setFactorName(factors.get(row.getFactorCode()));
        }
    }

    private void fillWaste(List<WasteLiquidLog> rows) {
        Map<Long, String> stations = stationNames(ids(rows, WasteLiquidLog::getStationId));
        Map<Long, String> devices = deviceNames(ids(rows, WasteLiquidLog::getDeviceId));
        Map<Long, String> users = userNames(ids(rows, WasteLiquidLog::getOperatorId));
        for (WasteLiquidLog row : rows) {
            row.setStationName(stations.get(row.getStationId()));
            row.setDeviceName(devices.get(row.getDeviceId()));
            row.setOperatorName(users.get(row.getOperatorId()));
        }
    }

    private <T> Set<Long> ids(List<T> rows, java.util.function.Function<T, Long> getter) {
        Set<Long> ids = new HashSet<>();
        rows.forEach(row -> { Long id = getter.apply(row); if (id != null) ids.add(id); });
        return ids;
    }

    private Map<Long, String> stationNames(Set<Long> ids) {
        Map<Long, String> names = new HashMap<>();
        if (!ids.isEmpty()) for (Station row : stationMapper.selectBatchIds(ids)) names.put(row.getId(), row.getName());
        return names;
    }

    private Map<Long, String> deviceNames(Set<Long> ids) {
        Map<Long, String> names = new HashMap<>();
        if (!ids.isEmpty()) for (Device row : deviceMapper.selectBatchIds(ids)) names.put(row.getId(), row.getName());
        return names;
    }

    private Map<Long, String> userNames(Set<Long> ids) {
        Map<Long, String> names = new HashMap<>();
        if (!ids.isEmpty()) for (SysUser row : userMapper.selectBatchIds(ids)) names.put(row.getId(), row.getRealName());
        return names;
    }

    private Station requireStation(Long id) {
        Station station = stationMapper.selectById(id);
        if (station == null) throw new IllegalArgumentException("站点不存在");
        return station;
    }

    private Device requireDevice(Long id) {
        Device device = deviceMapper.selectById(id);
        if (device == null) throw new IllegalArgumentException("设备不存在");
        return device;
    }

    private ParameterChangeLog requireParameter(Long id) {
        ParameterChangeLog log = parameterMapper.selectById(id);
        if (log == null) throw new IllegalArgumentException("参数变更记录不存在");
        return log;
    }

    private <T> Page<T> page(int page, int size) {
        return new Page<>(Math.max(1, page), Math.min(100, Math.max(1, size)));
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
