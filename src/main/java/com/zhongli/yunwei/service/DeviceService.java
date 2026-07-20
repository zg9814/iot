package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceMember;
import com.zhongli.yunwei.entity.MonitoringStandardProfile;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.DeviceMemberMapper;
import com.zhongli.yunwei.mapper.MonitoringStandardProfileMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class DeviceService {

    private static final Set<String> WATER_BODY_TYPES =
            Set.of("river", "lake", "reservoir", "river_reservoir");
    private static final Set<String> ASSET_STATUSES =
            Set.of("in_service", "standby", "maintenance", "retired");

    @Autowired
    private DeviceMapper deviceMapper;
    @Autowired
    private DeviceMemberMapper deviceMemberMapper;

    @Autowired
    private StationMapper stationMapper;
    @Autowired
    private MonitoringStandardProfileMapper standardProfileMapper;
    @Autowired
    private AccessScopeService accessScopeService;
    @Autowired
    private ResponsibilityService responsibilityService;

    public PageResult<Device> list(String keyword, String type, Long stationId,
                                   Long userId, String role, int page, int size) {
        LambdaQueryWrapper<Device> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isEmpty()) {
            wrapper.like(Device::getName, keyword).or().like(Device::getMn, keyword);
        }
        if (type != null && !type.isEmpty()) {
            wrapper.eq(Device::getType, type);
        }
        if (stationId != null) {
            wrapper.eq(Device::getStationId, stationId);
        }
        Set<Long> deviceIds = accessScopeService.deviceIds(userId, role);
        if (deviceIds != null) {
            if (deviceIds.isEmpty()) wrapper.eq(Device::getId, -1L);
            else wrapper.in(Device::getId, deviceIds);
        }
        wrapper.orderByDesc(Device::getCreatedAt);

        Page<Device> pageResult = deviceMapper.selectPage(new Page<>(page, size), wrapper);
        List<Device> records = pageResult.getRecords();
        fillStationNames(records);
        fillArchiveCompleteness(records);
        fillEngineers(records);
        return new PageResult<>(pageResult.getTotal(), records);
    }

    public PageResult<Device> list(String keyword, String type, Long stationId, int page, int size) {
        return list(keyword, type, stationId, null, "admin", page, size);
    }

    public Device getById(Long id, Long userId, String role) {
        accessScopeService.requireDevice(id, userId, role);
        Device device = deviceMapper.selectById(id);
        if (device != null) {
            fillStationNames(Collections.singletonList(device));
            fillArchiveCompleteness(Collections.singletonList(device));
            fillEngineers(Collections.singletonList(device));
        }
        return device;
    }

    public Device getById(Long id) {
        return getById(id, null, "admin");
    }

    @Transactional
    public Device create(Device device) {
        Device existing = deviceMapper.selectOne(
                new LambdaQueryWrapper<Device>().eq(Device::getMn, device.getMn()));
        if (existing != null) {
            throw new IllegalArgumentException("MN编号已存在");
        }
        validateStandardProfile(device);
        responsibilityService.validateOwners(device.getEngineerIds(), device.getPrimaryEngineerId());
        deviceMapper.insert(device);
        saveEngineers(device);
        return device;
    }

    @Transactional
    public void update(Device device) {
        validateStandardProfile(device);
        responsibilityService.validateOwners(device.getEngineerIds(), device.getPrimaryEngineerId());
        deviceMapper.updateById(device);
        deviceMemberMapper.delete(new LambdaQueryWrapper<DeviceMember>()
                .eq(DeviceMember::getDeviceId, device.getId()));
        saveEngineers(device);
    }

    private void validateStandardProfile(Device device) {
        validateTechnicalArchive(device);
        normalizeWaterBodyType(device);
        if (device.getStandardProfile() == null || device.getStandardProfile().isBlank()) return;
        var profile = standardProfileMapper.selectOne(
                new LambdaQueryWrapper<MonitoringStandardProfile>()
                        .eq(MonitoringStandardProfile::getCode, device.getStandardProfile())
                        .eq(MonitoringStandardProfile::getEnabled, 1));
        if (profile == null) {
            throw new IllegalArgumentException("监测标准档案不存在或已停用");
        }
        if (device.getMonitoringMode() == null ||
                !profile.getMonitoringMode().equals(device.getMonitoringMode())) {
            throw new IllegalArgumentException("监测标准档案与设备监测场景不匹配");
        }
        if ("surface_water".equals(device.getMonitoringMode())) {
            boolean lakeProfile = profile.getCode().startsWith("surface_water_lake_reservoir_");
            boolean lakeBody = Set.of("lake", "reservoir").contains(device.getWaterBodyType());
            if (lakeProfile != lakeBody && profile.getCode().startsWith("surface_water_")) {
                throw new IllegalArgumentException("监测标准档案与水体类型不匹配");
            }
        }
    }

    private void validateTechnicalArchive(Device device) {
        if (device.getAssetStatus() == null || device.getAssetStatus().isBlank()) {
            device.setAssetStatus("in_service");
        } else {
            device.setAssetStatus(device.getAssetStatus().trim().toLowerCase(Locale.ROOT));
        }
        if (!ASSET_STATUSES.contains(device.getAssetStatus())) {
            throw new IllegalArgumentException("不支持的设备资产状态");
        }
        if ("retired".equals(device.getAssetStatus()) && device.getRetiredAt() == null) {
            throw new IllegalArgumentException("设备报废时必须填写报废日期");
        }
        if (device.getInstalledAt() != null && device.getCommissionedAt() != null
                && device.getCommissionedAt().isBefore(device.getInstalledAt())) {
            throw new IllegalArgumentException("投运日期不能早于安装日期");
        }
        if (device.getInstalledAt() != null && device.getAcceptedAt() != null
                && device.getAcceptedAt().isBefore(device.getInstalledAt())) {
            throw new IllegalArgumentException("验收日期不能早于安装日期");
        }
        LocalDate baseline = device.getCommissionedAt() != null
                ? device.getCommissionedAt() : device.getInstalledAt();
        if (baseline != null && device.getRetiredAt() != null
                && device.getRetiredAt().isBefore(baseline)) {
            throw new IllegalArgumentException("报废日期不能早于安装或投运日期");
        }
    }

    private void normalizeWaterBodyType(Device device) {
        if (!"surface_water".equals(device.getMonitoringMode())) {
            device.setWaterBodyType(null);
            return;
        }
        String value = device.getWaterBodyType();
        if (value == null || value.isBlank()) value = "river";
        value = value.trim().toLowerCase(Locale.ROOT);
        if (!WATER_BODY_TYPES.contains(value)) {
            throw new IllegalArgumentException("不支持的水体类型");
        }
        device.setWaterBodyType(value);
    }

    public void delete(Long id) {
        deviceMemberMapper.delete(new LambdaQueryWrapper<DeviceMember>()
                .eq(DeviceMember::getDeviceId, id));
        deviceMapper.deleteById(id);
    }

    public Device getByMn(String mn) {
        return deviceMapper.selectOne(
                new LambdaQueryWrapper<Device>().eq(Device::getMn, mn));
    }

    public List<Device> listAll(Long userId, String role) {
        LambdaQueryWrapper<Device> wrapper = new LambdaQueryWrapper<Device>().orderByAsc(Device::getName);
        Set<Long> deviceIds = accessScopeService.deviceIds(userId, role);
        if (deviceIds != null) {
            if (deviceIds.isEmpty()) wrapper.eq(Device::getId, -1L);
            else wrapper.in(Device::getId, deviceIds);
        }
        List<Device> devices = deviceMapper.selectList(wrapper);
        fillStationNames(devices);
        fillArchiveCompleteness(devices);
        fillEngineers(devices);
        return devices;
    }

    public List<Device> listAll() {
        return listAll(null, "admin");
    }

    private void saveEngineers(Device device) {
        if (device.getEngineerIds() == null) return;
        for (Long memberId : new LinkedHashSet<>(device.getEngineerIds())) {
            DeviceMember link = new DeviceMember();
            link.setDeviceId(device.getId());
            link.setMemberId(memberId);
            link.setIsPrimary(Objects.equals(memberId, device.getPrimaryEngineerId()));
            deviceMemberMapper.insert(link);
        }
    }

    private void fillEngineers(List<Device> devices) {
        if (devices == null || devices.isEmpty()) return;
        Set<Long> deviceIds = devices.stream().map(Device::getId).collect(Collectors.toSet());
        Map<Long, List<DeviceMember>> links = deviceMemberMapper.selectList(
                        new LambdaQueryWrapper<DeviceMember>().in(DeviceMember::getDeviceId, deviceIds))
                .stream().collect(Collectors.groupingBy(DeviceMember::getDeviceId));
        for (Device device : devices) {
            List<DeviceMember> owners = links.getOrDefault(device.getId(), List.of());
            device.setEngineerIds(owners.stream().map(DeviceMember::getMemberId).toList());
            owners.stream().filter(owner -> Boolean.TRUE.equals(owner.getIsPrimary())).findFirst()
                    .ifPresent(owner -> device.setPrimaryEngineerId(owner.getMemberId()));
        }
    }

    private void fillStationNames(List<Device> devices) {
        if (devices == null || devices.isEmpty()) return;
        Set<Long> stationIds = devices.stream()
                .map(Device::getStationId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (stationIds.isEmpty()) return;

        Map<Long, String> nameMap = new HashMap<>();
        stationMapper.selectBatchIds(stationIds)
                .forEach(s -> nameMap.put(s.getId(), s.getName()));

        for (Device device : devices) {
            if (device.getStationId() != null) {
                device.setStationName(nameMap.get(device.getStationId()));
            }
        }
    }

    public void fillArchiveCompleteness(List<Device> devices) {
        if (devices == null) return;
        for (Device device : devices) {
            List<String> missing = new ArrayList<>();
            if (!hasText(device.getManufacturer())) missing.add("制造商");
            if (!hasText(device.getModel())) missing.add("型号");
            if (!hasText(device.getSerialNumber()) && !hasText(device.getAssetCode())) {
                missing.add("设备编号/序列号");
            }
            if (!hasText(device.getMeasurementPrinciple())) missing.add("测量原理");
            if (!hasText(device.getAnalysisMethod())) missing.add("分析方法");
            if (!hasText(device.getMeasurementRange())) missing.add("测量范围");
            if (device.getInstalledAt() == null) missing.add("安装日期");
            if (device.getCommissionedAt() == null) missing.add("投运日期");
            if (device.getAcceptedAt() == null) missing.add("验收日期");
            device.setArchiveMissingItems(missing);
            device.setArchiveCompleteness((int) Math.round((9 - missing.size()) * 100.0 / 9));
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    public long countOnline() {
        return countOnline(null);
    }

    public long countOnline(Set<Long> allowedDeviceIds) {
        LambdaQueryWrapper<Device> wrapper = new LambdaQueryWrapper<Device>()
                .eq(Device::getStatus, "online");
        if (allowedDeviceIds != null) {
            if (allowedDeviceIds.isEmpty()) wrapper.eq(Device::getId, -1L);
            else wrapper.in(Device::getId, allowedDeviceIds);
        }
        return deviceMapper.selectCount(
                wrapper);
    }

    public long countTotal() {
        return countTotal(null);
    }

    public long countTotal(Set<Long> allowedDeviceIds) {
        LambdaQueryWrapper<Device> wrapper = new LambdaQueryWrapper<>();
        if (allowedDeviceIds != null) {
            if (allowedDeviceIds.isEmpty()) wrapper.eq(Device::getId, -1L);
            else wrapper.in(Device::getId, allowedDeviceIds);
        }
        return deviceMapper.selectCount(wrapper);
    }
}
