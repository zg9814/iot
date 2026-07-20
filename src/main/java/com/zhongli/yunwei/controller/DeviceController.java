package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.dto.DataValidityReviewRequest;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceCertificate;
import com.zhongli.yunwei.entity.DeviceFactor;
import com.zhongli.yunwei.service.DeviceDataService;
import com.zhongli.yunwei.service.DataQualityService;
import com.zhongli.yunwei.service.DataValidityReviewService;
import com.zhongli.yunwei.service.DeviceService;
import com.zhongli.yunwei.service.DeviceCertificateService;
import com.zhongli.yunwei.service.FileService;
import com.zhongli.yunwei.service.WaterQualityAssessmentService;
import com.zhongli.yunwei.service.AirQualityIndexService;
import com.zhongli.yunwei.service.AccessScopeService;
import com.zhongli.yunwei.mapper.DeviceFactorMapper;
import com.zhongli.yunwei.mapper.DeviceDataMapper;
import com.zhongli.yunwei.entity.DeviceData;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/device")
public class DeviceController {

    @Autowired
    private DeviceService deviceService;
    @Autowired
    private DeviceCertificateService certificateService;
    @Autowired
    private FileService fileService;

    @Autowired
    private DeviceDataService deviceDataService;
    @Autowired
    private DataQualityService dataQualityService;
    @Autowired
    private DataValidityReviewService dataValidityReviewService;
    @Autowired
    private WaterQualityAssessmentService waterQualityAssessmentService;
    @Autowired
    private AirQualityIndexService airQualityIndexService;
    @Autowired
    private AccessScopeService accessScopeService;
    @Autowired
    private DeviceDataMapper deviceDataMapper;

    @GetMapping("/list")
    public Result<PageResult<Device>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Long stationId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            jakarta.servlet.http.HttpServletRequest request) {
        return Result.ok(deviceService.list(keyword, type, stationId,
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role"), page, size));
    }

    @GetMapping("/all")
    public Result<List<Device>> listAll(jakarta.servlet.http.HttpServletRequest request) {
        return Result.ok(deviceService.listAll((Long) request.getAttribute("userId"),
                (String) request.getAttribute("role")));
    }

    @GetMapping("/certificates")
    public Result<PageResult<DeviceCertificate>> certificates(
            @RequestParam(required = false) Long stationId,
            @RequestParam(required = false) Long deviceId,
            @RequestParam(required = false) String certificateType,
            @RequestParam(required = false) String validityStatus,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            jakarta.servlet.http.HttpServletRequest request) {
        return Result.ok(certificateService.list(
                stationId, deviceId, certificateType, validityStatus,
                accessScopeService.deviceIds((Long) request.getAttribute("userId"),
                        (String) request.getAttribute("role")), page, size));
    }

    @GetMapping("/certificates/summary")
    public Result<Map<String, Long>> certificateSummary(
            jakarta.servlet.http.HttpServletRequest request) {
        return Result.ok(certificateService.summary(accessScopeService.deviceIds(
                (Long) request.getAttribute("userId"), (String) request.getAttribute("role"))));
    }

    @GetMapping("/{id}/certificates")
    public Result<List<DeviceCertificate>> deviceCertificates(@PathVariable Long id,
                                                               jakarta.servlet.http.HttpServletRequest request) {
        requireDevice(id, request);
        return Result.ok(certificateService.listByDevice(id));
    }

    @PostMapping(value = "/{id}/certificate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<DeviceCertificate> createCertificate(
            @PathVariable Long id,
            @ModelAttribute DeviceCertificate certificate,
            @RequestParam("file") MultipartFile file,
            jakarta.servlet.http.HttpServletRequest request) throws IOException {
        if (!"admin".equals(request.getAttribute("role"))) {
            return Result.error(403, "仅运维主管可上传设备证书");
        }
        return Result.ok(certificateService.create(
                id, certificate, file, (Long) request.getAttribute("userId")));
    }

    @PostMapping("/certificate/{id}/invalidate")
    public Result<DeviceCertificate> invalidateCertificate(
            @PathVariable Long id,
            @RequestBody Map<String, String> body,
            jakarta.servlet.http.HttpServletRequest request) {
        if (!"admin".equals(request.getAttribute("role"))) {
            return Result.error(403, "仅运维主管可作废设备证书");
        }
        return Result.ok(certificateService.invalidate(
                id, body == null ? null : body.get("reason"),
                (Long) request.getAttribute("userId")));
    }

    @GetMapping("/certificate/{id}/download")
    public ResponseEntity<Resource> downloadCertificate(@PathVariable Long id,
                                                        jakarta.servlet.http.HttpServletRequest request) {
        DeviceCertificate certificate = certificateService.requireCertificate(id);
        requireDevice(certificate.getDeviceId(), request);
        File file = fileService.getFile(certificate.getFilePath());
        if (!file.exists() || !file.isFile()) return ResponseEntity.notFound().build();
        String encoded = URLEncoder.encode(certificate.getFileName(), StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename*=UTF-8''" + encoded)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(file.length())
                .body(new FileSystemResource(file));
    }

    @GetMapping("/{id}")
    public Result<Device> getById(@PathVariable Long id,
                                  jakarta.servlet.http.HttpServletRequest request) {
        return Result.ok(deviceService.getById(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role")));
    }

    @PostMapping
    public Result<?> create(@RequestBody Device device) {
        return Result.ok(deviceService.create(device));
    }

    @PutMapping("/{id}")
    public Result<?> update(@PathVariable Long id, @RequestBody Device device) {
        device.setId(id);
        deviceService.update(device);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<?> delete(@PathVariable Long id) {
        deviceService.delete(id);
        return Result.ok();
    }

    @GetMapping("/{id}/data")
    public Result<List<Map<String, Object>>> getLatestData(@PathVariable Long id,
                                                           jakarta.servlet.http.HttpServletRequest request) {
        requireDevice(id, request);
        return Result.ok(deviceDataService.getLatestData(id));
    }

    @GetMapping("/{id}/data/{dataType}")
    public Result<List<Map<String, Object>>> getLatestDataByType(
            @PathVariable Long id, @PathVariable String dataType,
            jakarta.servlet.http.HttpServletRequest request) {
        requireDevice(id, request);
        return Result.ok(deviceDataService.getLatestDataByType(id, dataType));
    }

    @GetMapping("/{id}/trend")
    public Result<List<Map<String, Object>>> getTrend(
            @PathVariable Long id,
            @RequestParam String factorCode,
            @RequestParam(defaultValue = "minutely") String dataType,
            @RequestParam(defaultValue = "24") int hours,
            jakarta.servlet.http.HttpServletRequest request) {
        requireDevice(id, request);
        return Result.ok(deviceDataService.getTrendData(id, factorCode, dataType, hours));
    }

    @GetMapping("/{id}/quality")
    public Result<?> getDataQuality(
            @PathVariable Long id,
            @RequestParam(defaultValue = "hourly") String dataType,
            @RequestParam(defaultValue = "24") int hours,
            jakarta.servlet.http.HttpServletRequest request) {
        requireDevice(id, request);
        return Result.ok(dataQualityService.summarize(id, dataType, hours));
    }

    @GetMapping("/{id}/water-quality")
    public Result<?> getWaterQualityAssessment(@PathVariable Long id,
                                               jakarta.servlet.http.HttpServletRequest request) {
        requireDevice(id, request);
        return Result.ok(waterQualityAssessmentService.assess(id));
    }

    @GetMapping("/{id}/air-quality-index")
    public Result<?> getAirQualityIndex(
            @PathVariable Long id,
            @RequestParam(defaultValue = "realtime") String reportType,
            @RequestParam(required = false) LocalDate date,
            jakarta.servlet.http.HttpServletRequest request) {
        requireDevice(id, request);
        return Result.ok(airQualityIndexService.assess(id, reportType, date));
    }

    @GetMapping("/{id}/history")
    public Result<PageResult<Map<String, Object>>> getHistory(
            @PathVariable Long id,
            @RequestParam(required = false) String factorCode,
            @RequestParam(required = false) String dataType,
            @RequestParam(required = false) String reviewStatus,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            jakarta.servlet.http.HttpServletRequest request) {
        requireDevice(id, request);
        java.time.LocalDateTime start = (startTime != null && !startTime.isEmpty())
                ? java.time.LocalDateTime.parse(startTime) : null;
        java.time.LocalDateTime end = (endTime != null && !endTime.isEmpty())
                ? java.time.LocalDateTime.parse(endTime) : null;
        return Result.ok(deviceDataService.getHistoryData(
                id, factorCode, dataType, reviewStatus, start, end, page, size));
    }

    @PostMapping("/data/{dataId}/review")
    public Result<?> reviewData(@PathVariable Long dataId,
                                @RequestBody DataValidityReviewRequest body,
                                jakarta.servlet.http.HttpServletRequest request) {
        if (!"admin".equals(request.getAttribute("role"))) {
            return Result.error(403, "仅运维主管可审核监测数据有效性");
        }
        return Result.ok(dataValidityReviewService.review(
                dataId, body, (Long) request.getAttribute("userId")));
    }

    @GetMapping("/data/{dataId}/reviews")
    public Result<?> dataReviews(@PathVariable Long dataId,
                                 jakarta.servlet.http.HttpServletRequest request) {
        DeviceData data = deviceDataMapper.selectById(dataId);
        if (data == null) throw new IllegalArgumentException("监测数据不存在");
        requireDevice(data.getDeviceId(), request);
        return Result.ok(dataValidityReviewService.reviews(dataId));
    }

    @Autowired
    private DeviceFactorMapper deviceFactorMapper;

    @GetMapping("/{id}/factors")
    public Result<List<DeviceFactor>> getDeviceFactors(@PathVariable Long id,
                                                       jakarta.servlet.http.HttpServletRequest request) {
        requireDevice(id, request);
        return Result.ok(deviceFactorMapper.selectList(
                new LambdaQueryWrapper<DeviceFactor>().eq(DeviceFactor::getDeviceId, id)));
    }

    @PostMapping("/{id}/factors")
    public Result<?> saveDeviceFactors(@PathVariable Long id, @RequestBody List<DeviceFactor> factors) {
        deviceFactorMapper.delete(new LambdaQueryWrapper<DeviceFactor>().eq(DeviceFactor::getDeviceId, id));
        for (DeviceFactor f : factors) {
            f.setId(null);
            f.setDeviceId(id);
            deviceFactorMapper.insert(f);
        }
        deviceDataService.invalidateDeviceFactorCache(id);
        return Result.ok();
    }

    @GetMapping("/map")
    public Result<List<Map<String, Object>>> getMapData(jakarta.servlet.http.HttpServletRequest request) {
        List<Device> devices = deviceService.listAll((Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
        List<Device> mapDevices = new ArrayList<>();
        for (Device device : devices) {
            if (device.getLatitude() != null && device.getLongitude() != null) {
                mapDevices.add(device);
            }
        }
        List<Long> deviceIds = mapDevices.stream().map(Device::getId).toList();
        Map<Long, List<Map<String, Object>>> latestDataByDevice =
                deviceDataService.getLatestDataForDevices(deviceIds);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Device device : mapDevices) {
            Map<String, Object> item = new HashMap<>();
            item.put("id", device.getId());
            item.put("name", device.getName());
            item.put("mn", device.getMn());
            item.put("type", device.getType());
            item.put("status", device.getStatus());
            item.put("latitude", device.getLatitude());
            item.put("longitude", device.getLongitude());
            item.put("stationName", device.getStationName());
            item.put("latestData", latestDataByDevice.getOrDefault(device.getId(), List.of()));
            result.add(item);
        }
        return Result.ok(result);
    }

    private void requireDevice(Long deviceId, jakarta.servlet.http.HttpServletRequest request) {
        accessScopeService.requireDevice(deviceId, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"));
    }
}
