package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceCertificate;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.entity.SysUser;
import com.zhongli.yunwei.mapper.DeviceCertificateMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class DeviceCertificateService {
    private static final Set<String> TYPES = Set.of(
            "metrology_verification", "calibration_report", "installation_acceptance",
            "performance_test", "traceability_report");
    private static final Set<String> PERIODIC_TYPES = Set.of(
            "metrology_verification", "calibration_report", "traceability_report");
    private static final Set<String> FILE_EXTENSIONS = Set.of("pdf", "jpg", "jpeg", "png");
    private static final int DUE_DAYS = 30;

    @Autowired private DeviceCertificateMapper certificateMapper;
    @Autowired private DeviceMapper deviceMapper;
    @Autowired private StationMapper stationMapper;
    @Autowired private SysUserMapper userMapper;
    @Autowired private DeviceService deviceService;
    @Autowired private FileService fileService;

    public PageResult<DeviceCertificate> list(Long stationId, Long deviceId, String certificateType,
                                              String validityStatus, int page, int size) {
        return list(stationId, deviceId, certificateType, validityStatus, null, page, size);
    }

    public PageResult<DeviceCertificate> list(Long stationId, Long deviceId, String certificateType,
                                              String validityStatus, Set<Long> allowedDeviceIds,
                                              int page, int size) {
        LocalDate today = LocalDate.now();
        LambdaQueryWrapper<DeviceCertificate> wrapper = new LambdaQueryWrapper<>();
        if (stationId != null) wrapper.eq(DeviceCertificate::getStationId, stationId);
        if (deviceId != null) wrapper.eq(DeviceCertificate::getDeviceId, deviceId);
        applyDeviceScope(wrapper, allowedDeviceIds);
        if (hasText(certificateType)) wrapper.eq(DeviceCertificate::getCertificateType, certificateType);
        applyValidityFilter(wrapper, validityStatus, today);
        wrapper.orderByDesc(DeviceCertificate::getIssuedAt)
                .orderByDesc(DeviceCertificate::getId);
        Page<DeviceCertificate> result = certificateMapper.selectPage(
                new Page<>(Math.max(1, page), Math.min(100, Math.max(1, size))), wrapper);
        fill(result.getRecords(), today);
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    public List<DeviceCertificate> listByDevice(Long deviceId) {
        requireDevice(deviceId);
        List<DeviceCertificate> records = certificateMapper.selectList(
                new LambdaQueryWrapper<DeviceCertificate>()
                        .eq(DeviceCertificate::getDeviceId, deviceId)
                        .orderByDesc(DeviceCertificate::getIssuedAt)
                        .orderByDesc(DeviceCertificate::getId));
        fill(records, LocalDate.now());
        return records;
    }

    @Transactional
    public DeviceCertificate create(Long deviceId, DeviceCertificate certificate,
                                    MultipartFile file, Long operatorId) throws IOException {
        Device device = requireDevice(deviceId);
        validate(certificate, file);
        String storedName = fileService.upload(file);

        certificate.setId(null);
        certificate.setDeviceId(device.getId());
        certificate.setStationId(device.getStationId());
        certificate.setCertificateType(certificate.getCertificateType().trim());
        certificate.setCertificateNo(certificate.getCertificateNo().trim());
        certificate.setIssuingOrganization(certificate.getIssuingOrganization().trim());
        certificate.setResult(certificate.getResult().trim().toLowerCase());
        certificate.setStatus("pass".equals(certificate.getResult()) ? "active" : "invalid");
        certificate.setFileName(file.getOriginalFilename());
        certificate.setFilePath(storedName);
        certificate.setFileSize(file.getSize());
        certificate.setOperatorId(operatorId);
        certificate.setInvalidatedBy(null);
        certificate.setInvalidatedAt(null);
        certificate.setInvalidReason(null);

        if ("active".equals(certificate.getStatus())) {
            certificateMapper.update(null, new UpdateWrapper<DeviceCertificate>()
                    .eq("device_id", deviceId)
                    .eq("certificate_type", certificate.getCertificateType())
                    .eq("status", "active")
                    .set("status", "superseded"));
        }
        certificateMapper.insert(certificate);
        fill(List.of(certificate), LocalDate.now());
        return certificate;
    }

    @Transactional
    public DeviceCertificate invalidate(Long id, String reason, Long userId) {
        DeviceCertificate certificate = requireCertificate(id);
        if (!"active".equals(certificate.getStatus())) {
            throw new IllegalArgumentException("只有当前有效版本可以作废");
        }
        if (!hasText(reason)) throw new IllegalArgumentException("作废证书必须填写原因");
        certificate.setStatus("invalid");
        certificate.setInvalidatedBy(userId);
        certificate.setInvalidatedAt(LocalDateTime.now());
        certificate.setInvalidReason(reason.trim());
        certificateMapper.updateById(certificate);
        fill(List.of(certificate), LocalDate.now());
        return certificate;
    }

    public DeviceCertificate requireCertificate(Long id) {
        DeviceCertificate certificate = certificateMapper.selectById(id);
        if (certificate == null) throw new IllegalArgumentException("设备证书不存在");
        return certificate;
    }

    public Map<String, Long> summary() {
        return summary(null);
    }

    public Map<String, Long> summary(Set<Long> allowedDeviceIds) {
        LocalDate today = LocalDate.now();
        LocalDate dueDate = today.plusDays(DUE_DAYS);
        Map<String, Long> result = new HashMap<>();
        LambdaQueryWrapper<DeviceCertificate> expiring = new LambdaQueryWrapper<DeviceCertificate>()
                        .eq(DeviceCertificate::getStatus, "active")
                        .ge(DeviceCertificate::getExpiresAt, today)
                        .le(DeviceCertificate::getExpiresAt, dueDate);
        applyDeviceScope(expiring, allowedDeviceIds);
        result.put("expiringCertificates", certificateMapper.selectCount(expiring));
        LambdaQueryWrapper<DeviceCertificate> expired = new LambdaQueryWrapper<DeviceCertificate>()
                        .eq(DeviceCertificate::getStatus, "active")
                        .lt(DeviceCertificate::getExpiresAt, today);
        applyDeviceScope(expired, allowedDeviceIds);
        result.put("expiredCertificates", certificateMapper.selectCount(expired));

        LambdaQueryWrapper<Device> deviceWrapper = new LambdaQueryWrapper<Device>()
                .ne(Device::getAssetStatus, "retired");
        if (allowedDeviceIds != null) {
            if (allowedDeviceIds.isEmpty()) deviceWrapper.eq(Device::getId, -1L);
            else deviceWrapper.in(Device::getId, allowedDeviceIds);
        }
        List<Device> devices = deviceMapper.selectList(deviceWrapper);
        deviceService.fillArchiveCompleteness(devices);
        result.put("incompleteDeviceArchives", devices.stream()
                .filter(d -> d.getArchiveCompleteness() == null || d.getArchiveCompleteness() < 100)
                .count());

        LambdaQueryWrapper<DeviceCertificate> coveredWrapper = new LambdaQueryWrapper<DeviceCertificate>()
                                .eq(DeviceCertificate::getStatus, "active")
                                .eq(DeviceCertificate::getResult, "pass")
                                .in(DeviceCertificate::getCertificateType, PERIODIC_TYPES)
                                .and(w -> w.isNull(DeviceCertificate::getExpiresAt)
                                        .or().ge(DeviceCertificate::getExpiresAt, today));
        applyDeviceScope(coveredWrapper, allowedDeviceIds);
        Set<Long> covered = certificateMapper.selectList(coveredWrapper)
                .stream().map(DeviceCertificate::getDeviceId).collect(Collectors.toSet());
        result.put("devicesWithoutCurrentCertificate", devices.stream()
                .filter(d -> !covered.contains(d.getId())).count());
        return result;
    }

    private void applyDeviceScope(LambdaQueryWrapper<DeviceCertificate> wrapper,
                                  Set<Long> allowedDeviceIds) {
        if (allowedDeviceIds == null) return;
        if (allowedDeviceIds.isEmpty()) wrapper.eq(DeviceCertificate::getDeviceId, -1L);
        else wrapper.in(DeviceCertificate::getDeviceId, allowedDeviceIds);
    }

    private void validate(DeviceCertificate certificate, MultipartFile file) {
        if (certificate == null) throw new IllegalArgumentException("证书信息不能为空");
        if (!TYPES.contains(trim(certificate.getCertificateType()))) {
            throw new IllegalArgumentException("请选择有效的证书类型");
        }
        if (!hasText(certificate.getCertificateNo())) throw new IllegalArgumentException("证书编号不能为空");
        if (!hasText(certificate.getIssuingOrganization())) throw new IllegalArgumentException("签发机构不能为空");
        if (certificate.getIssuedAt() == null) throw new IllegalArgumentException("签发日期不能为空");
        if (!"pass".equals(certificate.getResult()) && !"fail".equals(certificate.getResult())) {
            throw new IllegalArgumentException("证书结论必须为合格或不合格");
        }
        if (certificate.getValidFrom() != null && certificate.getValidFrom().isBefore(certificate.getIssuedAt())) {
            throw new IllegalArgumentException("有效期开始日期不能早于签发日期");
        }
        LocalDate start = certificate.getValidFrom() == null
                ? certificate.getIssuedAt() : certificate.getValidFrom();
        if (PERIODIC_TYPES.contains(trim(certificate.getCertificateType())) && certificate.getExpiresAt() == null) {
            throw new IllegalArgumentException("周期检定、校准或溯源证书必须填写到期日期");
        }
        if (certificate.getExpiresAt() != null && !certificate.getExpiresAt().isAfter(start)) {
            throw new IllegalArgumentException("到期日期必须晚于有效期开始日期");
        }
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("请上传证书扫描件");
        String original = file.getOriginalFilename();
        String extension = original == null || !original.contains(".") ? ""
                : original.substring(original.lastIndexOf('.') + 1).toLowerCase();
        if (!FILE_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException("证书附件仅支持 PDF、JPG、JPEG 或 PNG");
        }
    }

    private void applyValidityFilter(LambdaQueryWrapper<DeviceCertificate> wrapper,
                                     String validity, LocalDate today) {
        if (!hasText(validity)) return;
        LocalDate dueDate = today.plusDays(DUE_DAYS);
        switch (validity) {
            case "valid" -> wrapper.eq(DeviceCertificate::getStatus, "active")
                    .gt(DeviceCertificate::getExpiresAt, dueDate);
            case "due" -> wrapper.eq(DeviceCertificate::getStatus, "active")
                    .ge(DeviceCertificate::getExpiresAt, today)
                    .le(DeviceCertificate::getExpiresAt, dueDate);
            case "expired" -> wrapper.eq(DeviceCertificate::getStatus, "active")
                    .lt(DeviceCertificate::getExpiresAt, today);
            case "no_expiry" -> wrapper.eq(DeviceCertificate::getStatus, "active")
                    .isNull(DeviceCertificate::getExpiresAt);
            case "superseded", "invalid" -> wrapper.eq(DeviceCertificate::getStatus, validity);
            default -> throw new IllegalArgumentException("不支持的证书有效状态");
        }
    }

    private void fill(List<DeviceCertificate> records, LocalDate today) {
        if (records == null || records.isEmpty()) return;
        Set<Long> deviceIds = records.stream().map(DeviceCertificate::getDeviceId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> stationIds = records.stream().map(DeviceCertificate::getStationId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> userIds = records.stream().map(DeviceCertificate::getOperatorId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> devices = new HashMap<>();
        if (!deviceIds.isEmpty()) for (Device device : deviceMapper.selectBatchIds(deviceIds)) {
            devices.put(device.getId(), device.getName());
        }
        Map<Long, String> stations = new HashMap<>();
        if (!stationIds.isEmpty()) for (Station station : stationMapper.selectBatchIds(stationIds)) {
            stations.put(station.getId(), station.getName());
        }
        Map<Long, String> users = new HashMap<>();
        if (!userIds.isEmpty()) for (SysUser user : userMapper.selectBatchIds(userIds)) {
            users.put(user.getId(), user.getRealName() == null ? user.getUsername() : user.getRealName());
        }
        for (DeviceCertificate certificate : records) {
            certificate.setDeviceName(devices.get(certificate.getDeviceId()));
            certificate.setStationName(stations.get(certificate.getStationId()));
            certificate.setOperatorName(users.get(certificate.getOperatorId()));
            applyValidity(certificate, today);
        }
    }

    private void applyValidity(DeviceCertificate certificate, LocalDate today) {
        if (!"active".equals(certificate.getStatus())) {
            certificate.setValidityStatus(certificate.getStatus());
            return;
        }
        if (!"pass".equals(certificate.getResult())) {
            certificate.setValidityStatus("invalid");
            return;
        }
        if (certificate.getExpiresAt() == null) {
            certificate.setValidityStatus("no_expiry");
            return;
        }
        long days = ChronoUnit.DAYS.between(today, certificate.getExpiresAt());
        certificate.setDaysUntilExpiry(days);
        certificate.setValidityStatus(days < 0 ? "expired" : days <= DUE_DAYS ? "due" : "valid");
    }

    private Device requireDevice(Long id) {
        Device device = id == null ? null : deviceMapper.selectById(id);
        if (device == null) throw new IllegalArgumentException("设备不存在");
        return device;
    }

    private String trim(String value) {
        return value == null ? null : value.trim();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
