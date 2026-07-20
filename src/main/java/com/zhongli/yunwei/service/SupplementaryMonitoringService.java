package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhongli.yunwei.dto.SupplementaryMonitoringRequest;
import com.zhongli.yunwei.dto.SupplementaryMonitoringReviewRequest;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceFactor;
import com.zhongli.yunwei.entity.DeviceOperationEvent;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.entity.SupplementaryMonitoringRecord;
import com.zhongli.yunwei.entity.SysUser;
import com.zhongli.yunwei.mapper.DeviceFactorMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.DeviceOperationEventMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SupplementaryMonitoringRecordMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class SupplementaryMonitoringService {
    private static final Set<String> FILE_EXTENSIONS = Set.of("pdf", "jpg", "jpeg", "png");

    @Autowired private SupplementaryMonitoringRecordMapper recordMapper;
    @Autowired private DeviceOperationEventMapper eventMapper;
    @Autowired private DeviceMapper deviceMapper;
    @Autowired private DeviceFactorMapper deviceFactorMapper;
    @Autowired private FactorMapper factorMapper;
    @Autowired private StationMapper stationMapper;
    @Autowired private SysUserMapper userMapper;
    @Autowired private FileService fileService;
    @Autowired private ObjectMapper objectMapper;

    public List<SupplementaryMonitoringRecord> records(Long eventId) {
        requireEvent(eventId);
        List<SupplementaryMonitoringRecord> rows = recordMapper.selectList(
                new LambdaQueryWrapper<SupplementaryMonitoringRecord>()
                        .eq(SupplementaryMonitoringRecord::getOperationEventId, eventId)
                        .orderByDesc(SupplementaryMonitoringRecord::getSampledAt)
                        .orderByDesc(SupplementaryMonitoringRecord::getId));
        fill(rows);
        return rows;
    }

    public List<Map<String, String>> expectedFactorOptions(Long eventId) {
        DeviceOperationEvent event = requireEvent(eventId);
        LinkedHashSet<String> codes = expectedFactors(event.getStationId());
        if (codes.isEmpty()) return List.of();
        Map<String, Factor> factors = factorMapper.selectList(new LambdaQueryWrapper<Factor>()
                        .in(Factor::getCode, codes)).stream()
                .collect(Collectors.toMap(Factor::getCode, factor -> factor, (left, right) -> left));
        List<Map<String, String>> options = new ArrayList<>();
        for (String code : codes) {
            Factor factor = factors.get(code);
            Map<String, String> option = new HashMap<>();
            option.put("factorCode", code);
            option.put("factorName", factor == null || !hasText(factor.getName()) ? code : factor.getName());
            option.put("unit", factor == null ? "" : trim(factor.getUnit()));
            options.add(option);
        }
        return options;
    }

    @Transactional
    public SupplementaryMonitoringRecord create(Long eventId, SupplementaryMonitoringRequest request,
                                                  MultipartFile file, Long operatorId) throws IOException {
        DeviceOperationEvent event = requireEvent(eventId);
        if (!"pending".equals(event.getSupplementalMonitoringStatus())) {
            throw new IllegalArgumentException("该运行事件无需补充监测或已完成补充监测");
        }
        if (!"active".equals(event.getStatus()) || event.getActualStart() == null) {
            throw new IllegalArgumentException("整站停运实际开始后才能登记人工补充监测");
        }
        validateRequest(event, request, file);
        LinkedHashSet<String> expected = expectedFactors(event.getStationId());
        if (expected.isEmpty()) {
            throw new IllegalArgumentException("站点未配置启用的地表水监测因子，请先完善设备因子配置");
        }
        Map<String, SupplementaryMonitoringRequest.Item> submitted = new HashMap<>();
        for (SupplementaryMonitoringRequest.Item item : request.getItems()) {
            String code = trim(item.getFactorCode());
            if (submitted.put(code, item) != null) throw new IllegalArgumentException("补充监测因子不能重复：" + code);
            if (!hasText(item.getResultValue())) throw new IllegalArgumentException(code + " 未填写监测结果");
            if (!hasText(item.getUnit())) throw new IllegalArgumentException(code + " 未填写结果单位");
            if (!hasText(item.getAnalysisMethod())) throw new IllegalArgumentException(code + " 未填写分析方法");
        }
        List<String> missing = expected.stream().filter(code -> !submitted.containsKey(code)).toList();

        SupplementaryMonitoringRecord record = new SupplementaryMonitoringRecord();
        record.setOperationEventId(event.getId());
        record.setStationId(event.getStationId());
        record.setTaskId(event.getTaskId());
        record.setSampledAt(request.getSampledAt());
        record.setSamplingLocation(trim(request.getSamplingLocation()));
        record.setLaboratory(trim(request.getLaboratory()));
        record.setReportNo(trim(request.getReportNo()));
        record.setItemsJson(writeItems(request.getItems()));
        record.setExpectedFactorCount(expected.size());
        record.setCoveredFactorCount((int) expected.stream().filter(submitted::containsKey).count());
        record.setCoverageStatus(missing.isEmpty() ? "complete" : "incomplete");
        record.setMissingFactorCodes(String.join(",", missing));
        record.setReviewStatus(missing.isEmpty() ? "pending" : "incomplete");
        record.setFileName(file.getOriginalFilename());
        record.setFileSize(file.getSize());
        record.setFilePath(fileService.upload(file));
        record.setOperatorId(operatorId);
        record.setRemark(trim(request.getRemark()));
        recordMapper.insert(record);
        record.setExpectedFactorCodes(new ArrayList<>(expected));
        fill(List.of(record));
        return record;
    }

    @Transactional
    public SupplementaryMonitoringRecord review(Long id, SupplementaryMonitoringReviewRequest request,
                                                  Long reviewerId) {
        SupplementaryMonitoringRecord record = requireRecord(id);
        if (!"pending".equals(record.getReviewStatus())) {
            throw new IllegalArgumentException("该补充监测记录不在待审核状态");
        }
        String action = request == null ? null : trim(request.getAction());
        if (!Set.of("approved", "rejected").contains(action)) {
            throw new IllegalArgumentException("审核结果必须为通过或驳回");
        }
        if ("rejected".equals(action) && !hasText(request.getRemark())) {
            throw new IllegalArgumentException("驳回补充监测记录必须填写原因");
        }
        if (!"complete".equals(record.getCoverageStatus()) && "approved".equals(action)) {
            throw new IllegalArgumentException("未覆盖全部监测项目的记录不能审核通过");
        }
        record.setReviewStatus(action);
        record.setReviewerId(reviewerId);
        record.setReviewedAt(LocalDateTime.now());
        record.setReviewRemark(trim(request.getRemark()));
        recordMapper.updateById(record);
        if ("approved".equals(action)) {
            DeviceOperationEvent event = requireEvent(record.getOperationEventId());
            if ("pending".equals(event.getSupplementalMonitoringStatus())) {
                event.setSupplementalMonitoringStatus("completed");
                eventMapper.updateById(event);
            }
        }
        fill(List.of(record));
        return record;
    }

    public SupplementaryMonitoringRecord requireRecord(Long id) {
        SupplementaryMonitoringRecord record = recordMapper.selectById(id);
        if (record == null) throw new IllegalArgumentException("补充监测记录不存在");
        return record;
    }

    private void validateRequest(DeviceOperationEvent event, SupplementaryMonitoringRequest request,
                                 MultipartFile file) {
        if (request == null || request.getSampledAt() == null) throw new IllegalArgumentException("请选择人工采样时间");
        if (request.getSampledAt().isAfter(LocalDateTime.now().plusMinutes(1))) {
            throw new IllegalArgumentException("人工采样时间不能晚于当前时间");
        }
        if (event.getActualStart() != null && request.getSampledAt().isBefore(event.getActualStart())) {
            throw new IllegalArgumentException("人工采样时间不能早于整站停运开始时间");
        }
        if (!hasText(request.getSamplingLocation())) throw new IllegalArgumentException("人工采样位置不能为空");
        if (!hasText(request.getLaboratory())) throw new IllegalArgumentException("检测实验室不能为空");
        if (!hasText(request.getReportNo())) throw new IllegalArgumentException("检测报告编号不能为空");
        if (request.getItems() == null || request.getItems().isEmpty()) throw new IllegalArgumentException("请填写补充监测项目结果");
        validateFile(file);
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("请上传人工监测报告");
        String name = file.getOriginalFilename();
        int dot = name == null ? -1 : name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot + 1).toLowerCase();
        if (!FILE_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException("人工监测报告仅支持 PDF、JPG、JPEG 或 PNG");
        }
    }

    private LinkedHashSet<String> expectedFactors(Long stationId) {
        List<Device> devices = deviceMapper.selectList(new LambdaQueryWrapper<Device>()
                .eq(Device::getStationId, stationId)
                .eq(Device::getMonitoringMode, "surface_water")
                .ne(Device::getAssetStatus, "retired"));
        if (devices.isEmpty()) return new LinkedHashSet<>();
        List<Long> ids = devices.stream().map(Device::getId).toList();
        return deviceFactorMapper.selectList(new LambdaQueryWrapper<DeviceFactor>()
                        .in(DeviceFactor::getDeviceId, ids)
                        .eq(DeviceFactor::getEnabled, 1)
                        .orderByAsc(DeviceFactor::getId)).stream()
                .map(DeviceFactor::getFactorCode).filter(this::hasText)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private String writeItems(List<SupplementaryMonitoringRequest.Item> items) {
        try {
            return objectMapper.writeValueAsString(items);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("补充监测结果格式不正确", e);
        }
    }

    private DeviceOperationEvent requireEvent(Long id) {
        DeviceOperationEvent event = eventMapper.selectById(id);
        if (event == null) throw new IllegalArgumentException("设备运行事件不存在");
        return event;
    }

    private void fill(List<SupplementaryMonitoringRecord> rows) {
        Set<Long> stationIds = rows.stream().map(SupplementaryMonitoringRecord::getStationId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> userIds = new HashSet<>();
        rows.forEach(row -> { if (row.getOperatorId() != null) userIds.add(row.getOperatorId()); if (row.getReviewerId() != null) userIds.add(row.getReviewerId()); });
        Map<Long, String> stations = new HashMap<>();
        if (!stationIds.isEmpty()) for (Station station : stationMapper.selectBatchIds(stationIds)) stations.put(station.getId(), station.getName());
        Map<Long, String> users = new HashMap<>();
        if (!userIds.isEmpty()) for (SysUser user : userMapper.selectBatchIds(userIds)) users.put(user.getId(), user.getRealName());
        for (SupplementaryMonitoringRecord row : rows) {
            row.setStationName(stations.get(row.getStationId()));
            row.setOperatorName(users.get(row.getOperatorId()));
            row.setReviewerName(users.get(row.getReviewerId()));
        }
    }

    private String trim(String value) { return value == null ? null : value.trim(); }
    private boolean hasText(String value) { return value != null && !value.trim().isEmpty(); }
}
