package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.dto.BackupVerificationRequest;
import com.zhongli.yunwei.dto.DataBackupRequest;
import com.zhongli.yunwei.entity.DataBackupRecord;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.entity.SysUser;
import com.zhongli.yunwei.mapper.DataBackupRecordMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DataBackupService {
    private static final Set<String> BACKUP_TYPES = Set.of("monitoring_data", "operation_records", "full");
    private static final Set<String> BACKUP_STATUSES = Set.of("success", "failed");
    private static final Set<String> CHECKSUM_ALGORITHMS = Set.of("SHA-256", "SHA-512", "MD5");
    private static final Set<String> VERIFICATION_METHODS = Set.of("sample_restore", "full_restore");

    @Autowired private DataBackupRecordMapper backupMapper;
    @Autowired private StationMapper stationMapper;
    @Autowired private DeviceMapper deviceMapper;
    @Autowired private SysUserMapper userMapper;

    public PageResult<DataBackupRecord> records(Long stationId, String backupType, String status,
                                                 String verificationStatus, int page, int size) {
        return records(stationId, backupType, status, verificationStatus, null, page, size);
    }

    public PageResult<DataBackupRecord> records(Long stationId, String backupType, String status,
                                                 String verificationStatus, Set<Long> allowedStationIds,
                                                 int page, int size) {
        LambdaQueryWrapper<DataBackupRecord> wrapper = new LambdaQueryWrapper<>();
        if (stationId != null) wrapper.eq(DataBackupRecord::getStationId, stationId);
        if (hasText(backupType)) wrapper.eq(DataBackupRecord::getBackupType, backupType);
        if (hasText(status)) wrapper.eq(DataBackupRecord::getStatus, status);
        if (hasText(verificationStatus)) {
            wrapper.eq(DataBackupRecord::getVerificationStatus, verificationStatus);
        }
        if (allowedStationIds != null) {
            if (allowedStationIds.isEmpty()) wrapper.eq(DataBackupRecord::getStationId, -1L);
            else wrapper.in(DataBackupRecord::getStationId, allowedStationIds);
        }
        wrapper.orderByDesc(DataBackupRecord::getCompletedAt).orderByDesc(DataBackupRecord::getId);
        Page<DataBackupRecord> result = backupMapper.selectPage(
                new Page<>(Math.max(1, page), Math.min(100, Math.max(1, size))), wrapper);
        fill(result.getRecords());
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    @Transactional
    public DataBackupRecord create(DataBackupRequest request, Long operatorId) {
        validate(request);
        Station station = stationMapper.selectById(request.getStationId());
        if (station == null) throw new IllegalArgumentException("站点不存在");

        DataBackupRecord record = new DataBackupRecord();
        record.setStationId(request.getStationId());
        record.setBackupType(request.getBackupType());
        record.setPeriodStart(request.getPeriodStart());
        record.setPeriodEnd(request.getPeriodEnd());
        record.setBackupSetName(trim(request.getBackupSetName()));
        record.setStorageLocation(trim(request.getStorageLocation()));
        record.setFileSizeBytes(request.getFileSizeBytes());
        record.setChecksumAlgorithm(normalizeAlgorithm(request.getChecksumAlgorithm()));
        record.setChecksumValue(normalizeChecksum(request.getChecksumValue()));
        record.setStartedAt(request.getStartedAt());
        record.setCompletedAt(request.getCompletedAt());
        record.setStatus(request.getStatus());
        record.setFailureReason(trim(request.getFailureReason()));
        record.setVerificationStatus("success".equals(record.getStatus()) ? "pending" : "not_applicable");
        record.setOperatorId(operatorId);
        record.setRemark(trim(request.getRemark()));
        backupMapper.insert(record);
        fill(List.of(record));
        return record;
    }

    @Transactional
    public DataBackupRecord verify(Long id, BackupVerificationRequest request, Long verifierId) {
        DataBackupRecord record = backupMapper.selectById(id);
        if (record == null) throw new IllegalArgumentException("备份记录不存在");
        if (!"success".equals(record.getStatus())) throw new IllegalArgumentException("失败的备份不能进行恢复验证");
        if ("pass".equals(record.getVerificationStatus())) throw new IllegalArgumentException("该备份已通过恢复验证");
        if (request == null || !VERIFICATION_METHODS.contains(request.getMethod())) {
            throw new IllegalArgumentException("恢复验证方式必须为抽样恢复或全量恢复");
        }
        if (!Set.of("pass", "fail").contains(request.getResult())) {
            throw new IllegalArgumentException("恢复验证结论必须为通过或未通过");
        }
        if (request.getRestoredItemCount() == null || request.getRestoredItemCount() <= 0) {
            throw new IllegalArgumentException("恢复验证必须填写成功读取或恢复的记录/文件数量");
        }
        if ("fail".equals(request.getResult()) && !hasText(request.getRemark())) {
            throw new IllegalArgumentException("恢复验证未通过时必须填写原因");
        }
        record.setVerificationMethod(request.getMethod());
        record.setVerificationStatus(request.getResult());
        record.setRestoredItemCount(request.getRestoredItemCount());
        record.setVerifiedAt(LocalDateTime.now());
        record.setVerifierId(verifierId);
        record.setVerificationRemark(trim(request.getRemark()));
        backupMapper.updateById(record);
        fill(List.of(record));
        return record;
    }

    public Map<String, Long> summary() {
        Quarter previous = previousQuarter(LocalDate.now());
        List<Device> airDevices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getMonitoringMode, "ambient_air")
                .ne(Device::getAssetStatus, "retired"));
        Set<Long> airStationIds = airDevices.stream().map(Device::getStationId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> coveredStations = new HashSet<>();
        if (!airStationIds.isEmpty()) {
            List<DataBackupRecord> successful = backupMapper.selectList(new LambdaQueryWrapper<DataBackupRecord>()
                    .in(DataBackupRecord::getStationId, airStationIds)
                    .in(DataBackupRecord::getBackupType, "monitoring_data", "full")
                    .eq(DataBackupRecord::getStatus, "success")
                    .le(DataBackupRecord::getPeriodStart, previous.start())
                    .ge(DataBackupRecord::getPeriodEnd, previous.end()));
            coveredStations.addAll(successful.stream().map(DataBackupRecord::getStationId).collect(Collectors.toSet()));
        }
        long overdueAirStations = airStationIds.size() - coveredStations.size();
        long pendingVerification = backupMapper.selectCount(new LambdaQueryWrapper<DataBackupRecord>()
                .eq(DataBackupRecord::getStatus, "success")
                .eq(DataBackupRecord::getVerificationStatus, "pending"));
        long failedVerification = backupMapper.selectCount(new LambdaQueryWrapper<DataBackupRecord>()
                .eq(DataBackupRecord::getVerificationStatus, "fail"));
        long failedBackups = backupMapper.selectCount(new LambdaQueryWrapper<DataBackupRecord>()
                .eq(DataBackupRecord::getStatus, "failed"));
        Map<String, Long> result = new LinkedHashMap<>();
        result.put("overdueAirStationBackups", overdueAirStations);
        result.put("pendingBackupVerification", pendingVerification);
        result.put("failedBackupVerification", failedVerification);
        result.put("failedBackups", failedBackups);
        result.put("backupAlerts", overdueAirStations + pendingVerification + failedVerification + failedBackups);
        return result;
    }

    Quarter previousQuarter(LocalDate today) {
        int currentQuarter = (today.getMonthValue() - 1) / 3 + 1;
        int year = today.getYear();
        int quarter = currentQuarter - 1;
        if (quarter == 0) {
            quarter = 4;
            year--;
        }
        LocalDate start = LocalDate.of(year, (quarter - 1) * 3 + 1, 1);
        return new Quarter(start, start.plusMonths(3).minusDays(1), year + "Q" + quarter);
    }

    private void validate(DataBackupRequest request) {
        if (request == null || request.getStationId() == null) throw new IllegalArgumentException("请选择站点");
        if (!BACKUP_TYPES.contains(request.getBackupType())) throw new IllegalArgumentException("请选择有效的备份范围");
        if (request.getPeriodStart() == null || request.getPeriodEnd() == null
                || request.getPeriodEnd().isBefore(request.getPeriodStart())) {
            throw new IllegalArgumentException("备份数据周期不正确");
        }
        if (request.getStartedAt() == null || request.getCompletedAt() == null
                || request.getCompletedAt().isBefore(request.getStartedAt())) {
            throw new IllegalArgumentException("备份开始和完成时间不正确");
        }
        if (request.getCompletedAt().isAfter(LocalDateTime.now().plusMinutes(1))) {
            throw new IllegalArgumentException("备份完成时间不能晚于当前时间");
        }
        if (request.getPeriodEnd().isAfter(request.getCompletedAt().toLocalDate())) {
            throw new IllegalArgumentException("备份数据周期不能晚于备份完成日期");
        }
        if (!BACKUP_STATUSES.contains(request.getStatus())) throw new IllegalArgumentException("请选择备份结果");
        if ("failed".equals(request.getStatus())) {
            if (!hasText(request.getFailureReason())) throw new IllegalArgumentException("备份失败时必须填写失败原因");
            return;
        }
        if (!hasText(request.getBackupSetName())) throw new IllegalArgumentException("备份集名称不能为空");
        if (!hasText(request.getStorageLocation())) throw new IllegalArgumentException("备份存储位置不能为空");
        if (request.getFileSizeBytes() == null || request.getFileSizeBytes() <= 0) {
            throw new IllegalArgumentException("备份文件大小必须大于0");
        }
        String algorithm = normalizeAlgorithm(request.getChecksumAlgorithm());
        if (!CHECKSUM_ALGORITHMS.contains(algorithm)) throw new IllegalArgumentException("不支持的摘要算法");
        String checksum = normalizeChecksum(request.getChecksumValue());
        int expectedLength = "MD5".equals(algorithm) ? 32 : "SHA-256".equals(algorithm) ? 64 : 128;
        if (checksum == null || !checksum.matches("[0-9A-F]+") || checksum.length() != expectedLength) {
            throw new IllegalArgumentException(algorithm + " 校验值格式不正确");
        }
    }

    private void fill(List<DataBackupRecord> rows) {
        Set<Long> stationIds = ids(rows, DataBackupRecord::getStationId);
        Set<Long> userIds = ids(rows, DataBackupRecord::getOperatorId);
        userIds.addAll(ids(rows, DataBackupRecord::getVerifierId));
        Map<Long, String> stations = new HashMap<>();
        if (!stationIds.isEmpty()) for (Station row : stationMapper.selectBatchIds(stationIds)) stations.put(row.getId(), row.getName());
        Map<Long, String> users = new HashMap<>();
        if (!userIds.isEmpty()) for (SysUser row : userMapper.selectBatchIds(userIds)) users.put(row.getId(), row.getRealName());
        for (DataBackupRecord row : rows) {
            row.setStationName(stations.get(row.getStationId()));
            row.setOperatorName(users.get(row.getOperatorId()));
            row.setVerifierName(users.get(row.getVerifierId()));
            if (row.getPeriodStart() != null) {
                row.setQuarterLabel(row.getPeriodStart().getYear() + "Q" + ((row.getPeriodStart().getMonthValue() - 1) / 3 + 1));
            }
        }
    }

    private <T> Set<Long> ids(List<T> rows, Function<T, Long> getter) {
        return rows.stream().map(getter).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
    }

    private String normalizeAlgorithm(String value) {
        return value == null ? null : value.trim().toUpperCase();
    }

    private String normalizeChecksum(String value) {
        return value == null ? null : value.replaceAll("\\s", "").toUpperCase();
    }

    private String trim(String value) {
        return value == null ? null : value.trim();
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    record Quarter(LocalDate start, LocalDate end, String label) {}
}
