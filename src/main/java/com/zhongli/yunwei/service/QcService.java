package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.dto.QcMeasurementPoint;
import com.zhongli.yunwei.dto.QcPlan;
import com.zhongli.yunwei.dto.QcRecordRequest;
import com.zhongli.yunwei.dto.Hj212QcMeasurement;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceFactor;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.entity.QcRecord;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.entity.SysUser;
import com.zhongli.yunwei.mapper.DeviceFactorMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import com.zhongli.yunwei.mapper.QcRecordMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class QcService {
    private static final List<String> WATER_ANALYZERS = List.of("w01019", "w21003", "w21011", "w21001");
    private static final List<String> WATER_CONVENTIONAL = List.of("w01010", "w01001", "w01009", "w01014", "w01003");
    private static final List<String> AIR_GASES = List.of("a21026", "a21004", "a21005", "a21007", "a05024");
    private static final List<String> AIR_PM = List.of("a34002", "a34004");

    @Autowired private QcRecordMapper recordMapper;
    @Autowired private DeviceMapper deviceMapper;
    @Autowired private DeviceFactorMapper deviceFactorMapper;
    @Autowired private FactorMapper factorMapper;
    @Autowired private StationMapper stationMapper;
    @Autowired private SysUserMapper userMapper;
    @Autowired private ObjectMapper objectMapper;

    public List<QcPlan> plans(Long deviceId, String monitoringMode) {
        Device device = deviceId == null ? null : deviceMapper.selectById(deviceId);
        String mode = hasText(monitoringMode) ? monitoringMode : resolveMode(device);
        List<QcPlan> plans = plansFor(device, mode);
        if (device == null) return plans;
        Set<String> configured = new HashSet<>();
        for (DeviceFactor factor : deviceFactorMapper.selectList(new LambdaQueryWrapper<DeviceFactor>()
                .eq(DeviceFactor::getDeviceId, device.getId()).eq(DeviceFactor::getEnabled, 1))) {
            configured.add(factor.getFactorCode());
        }
        List<QcPlan> applicable = new ArrayList<>();
        for (QcPlan plan : plans) {
            List<String> factors = plan.getFactorCodes().stream().filter(configured::contains).toList();
            if (!factors.isEmpty()) applicable.add(copyWithFactors(plan, factors));
        }
        return applicable;
    }

    private List<QcPlan> plansFor(Device device, String mode) {
        List<QcPlan> plans = new ArrayList<>();
        if ("surface_water".equals(mode)) addWaterPlans(plans);
        if ("ambient_air".equals(mode)) addAirPlans(plans, device);
        return plans;
    }

    public PageResult<QcRecord> records(Long deviceId, String planCode, String result,
                                        LocalDateTime start, LocalDateTime end, int page, int size) {
        return records(deviceId, planCode, result, start, end, null, page, size);
    }

    public PageResult<QcRecord> records(Long deviceId, String planCode, String result,
                                        LocalDateTime start, LocalDateTime end,
                                        Set<Long> allowedDeviceIds, int page, int size) {
        LambdaQueryWrapper<QcRecord> wrapper = new LambdaQueryWrapper<>();
        if (deviceId != null) wrapper.eq(QcRecord::getDeviceId, deviceId);
        if (hasText(planCode)) wrapper.eq(QcRecord::getPlanCode, planCode);
        if (hasText(result)) wrapper.eq(QcRecord::getResult, result);
        if (start != null) wrapper.ge(QcRecord::getPerformedAt, start);
        if (end != null) wrapper.le(QcRecord::getPerformedAt, end);
        if (allowedDeviceIds != null) {
            if (allowedDeviceIds.isEmpty()) wrapper.eq(QcRecord::getDeviceId, -1L);
            else wrapper.in(QcRecord::getDeviceId, allowedDeviceIds);
        }
        wrapper.orderByDesc(QcRecord::getPerformedAt).orderByDesc(QcRecord::getId);
        Page<QcRecord> resultPage = recordMapper.selectPage(
                new Page<>(Math.max(1, page), Math.min(100, Math.max(1, size))), wrapper);
        fillNames(resultPage.getRecords());
        return new PageResult<>(resultPage.getTotal(), resultPage.getRecords());
    }

    public QcRecord getById(Long id) {
        QcRecord record = recordMapper.selectById(id);
        if (record == null) throw new IllegalArgumentException("质控记录不存在");
        fillNames(List.of(record));
        return record;
    }

    public QcRecord create(QcRecordRequest request, Long operatorId) {
        if (request == null || request.getDeviceId() == null) throw new IllegalArgumentException("请选择设备");
        Device device = deviceMapper.selectById(request.getDeviceId());
        if (device == null) throw new IllegalArgumentException("设备不存在");
        QcPlan plan = plansFor(device, resolveMode(device)).stream()
                .filter(item -> item.getCode().equals(request.getPlanCode()))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("质控项目不适用于该设备"));
        if (!hasText(request.getFactorCode()) || !plan.getFactorCodes().contains(request.getFactorCode())) {
            throw new IllegalArgumentException("请选择适用的监测因子");
        }
        long configured = deviceFactorMapper.selectCount(new LambdaQueryWrapper<DeviceFactor>()
                .eq(DeviceFactor::getDeviceId, device.getId())
                .eq(DeviceFactor::getFactorCode, request.getFactorCode())
                .eq(DeviceFactor::getEnabled, 1));
        if (configured == 0) throw new IllegalArgumentException("该因子未在设备因子配置中启用");

        QcRecord record = new QcRecord();
        record.setStationId(device.getStationId());
        record.setDeviceId(device.getId());
        record.setTaskId(request.getTaskId());
        record.setPlanCode(plan.getCode());
        record.setPlanName(plan.getName());
        record.setQcType(plan.getQcType());
        record.setFactorCode(request.getFactorCode());
        record.setStandardCode(plan.getStandardCode());
        record.setPerformedAt(request.getPerformedAt() == null ? LocalDateTime.now() : request.getPerformedAt());
        record.setExpectedValue(request.getExpectedValue());
        record.setMeasuredValue(request.getMeasuredValue());
        record.setCorrectiveAction(request.getCorrectiveAction());
        record.setRetestResult(request.getRetestResult());
        record.setOperatorId(operatorId);
        record.setRecordSource("manual");
        record.setRemark(request.getRemark());
        record.setMeasurementData(writePoints(request.getPoints()));

        Evaluation evaluation = evaluate(plan, request);
        record.setCalculatedValue(evaluation.value());
        record.setMetricUnit(evaluation.unit());
        record.setAcceptanceLower(evaluation.lower());
        record.setAcceptanceUpper(evaluation.upper());
        record.setResult(evaluation.result());
        applyDailyDrift(record, plan, request);
        if ("pending".equals(record.getResult())) {
            throw new IllegalArgumentException("该项目无法自动判定，请填写允许范围或人工判定结果");
        }
        recordMapper.insert(record);
        fillNames(List.of(record));
        return record;
    }

    @Transactional
    public int ingestHj212(Device device, Long sourceDataId, String sourceQn,
                           LocalDateTime performedAt, Integer calibrationType,
                           List<Hj212QcMeasurement> measurements) {
        if (device == null || measurements == null || measurements.isEmpty()) return 0;
        int inserted = 0;
        for (Hj212QcMeasurement measurement : measurements) {
            if (!hasText(measurement.factorCode()) || measurement.measuredValue() == null) continue;
            if (hasText(sourceQn)) {
                long duplicate = recordMapper.selectCount(new LambdaQueryWrapper<QcRecord>()
                        .eq(QcRecord::getDeviceId, device.getId())
                        .eq(QcRecord::getSourceQn, sourceQn)
                        .eq(QcRecord::getFactorCode, measurement.factorCode()));
                if (duplicate > 0) continue;
            }

            QcPlan plan = automaticPlan(device, measurement.factorCode(), calibrationType);
            QcRecord record = new QcRecord();
            record.setStationId(device.getStationId());
            record.setDeviceId(device.getId());
            record.setPlanCode(plan.getCode());
            record.setPlanName(plan.getName());
            record.setQcType(plan.getQcType());
            record.setFactorCode(measurement.factorCode());
            record.setStandardCode(plan.getStandardCode());
            record.setPerformedAt(performedAt == null ? LocalDateTime.now() : performedAt);
            record.setExpectedValue(measurement.standardValue());
            record.setMeasuredValue(measurement.measuredValue());
            applyAutomaticMetric(record, measurement);
            record.setResult(switch (measurement.resultType() == null ? -1 : measurement.resultType()) {
                case 1 -> "pass";
                case 0 -> "fail";
                default -> "pending";
            });
            record.setRecordSource("hj212");
            record.setSourceDataId(sourceDataId);
            record.setSourceQn(sourceQn);
            record.setCalibrationType(calibrationType);
            record.setRemark("HJ 212-2025 CN=2062设备自动上报");
            try {
                recordMapper.insert(record);
                inserted++;
            } catch (DuplicateKeyException ignored) {
                // A retransmitted HJ212 packet may race with the first insert.
            }
        }
        return inserted;
    }

    private QcPlan automaticPlan(Device device, String factorCode, Integer calibrationType) {
        String mode = resolveMode(device);
        String planCode = null;
        if ("surface_water".equals(mode)) {
            if (WATER_ANALYZERS.contains(factorCode)) {
                if (Integer.valueOf(0).equals(calibrationType)) planCode = "water_low_standard";
                if (Integer.valueOf(1).equals(calibrationType)) planCode = "water_high_standard";
            } else if (WATER_CONVENTIONAL.contains(factorCode)) {
                planCode = "water_conventional_check";
            }
        } else if ("ambient_air".equals(mode) && AIR_GASES.contains(factorCode)) {
            if (Integer.valueOf(0).equals(calibrationType)) planCode = "air_gas_zero";
            if (Integer.valueOf(1).equals(calibrationType)) planCode = "air_gas_span";
        }
        if (planCode != null) {
            String selectedCode = planCode;
            QcPlan matched = plansFor(device, mode).stream()
                    .filter(plan -> selectedCode.equals(plan.getCode()) && plan.getFactorCodes().contains(factorCode))
                    .findFirst().orElse(null);
            if (matched != null) return matched;
        }
        String standard = "surface_water".equals(mode) ? "HJ 915.3-2024"
                : "ambient_air".equals(mode) ? "HJ 817-2018 / HJ 818-2018" : "HJ 212-2025";
        String name = Integer.valueOf(0).equals(calibrationType)
                ? "设备自动零点核查" : Integer.valueOf(1).equals(calibrationType)
                ? "设备自动量程核查" : "设备自动标样核查";
        return plan("hj212_auto_standard_check", name, mode, standard, "auto_standard_check",
                List.of(factorCode), 0, 0, "device_result", null, null, "", "采用设备上报判定结果", "自动上报");
    }

    private void applyAutomaticMetric(QcRecord record, Hj212QcMeasurement measurement) {
        if (measurement.standardValue() == null || measurement.measuredValue() == null) return;
        double expected = measurement.standardValue();
        if (Math.abs(expected) < 1e-12) {
            record.setCalculatedValue(Math.abs(measurement.measuredValue() - expected));
            record.setMetricUnit(absoluteUnit(measurement.factorCode()));
        } else {
            record.setCalculatedValue(Math.abs(measurement.measuredValue() - expected) / Math.abs(expected) * 100.0);
            record.setMetricUnit("%");
        }
    }

    public Map<String, Object> due(int days, boolean includeOk) {
        return due(days, includeOk, null);
    }

    public Map<String, Object> due(int days, boolean includeOk, Set<Long> allowedDeviceIds) {
        LambdaQueryWrapper<Device> deviceWrapper = new LambdaQueryWrapper<>();
        if (allowedDeviceIds != null) {
            if (allowedDeviceIds.isEmpty()) deviceWrapper.eq(Device::getId, -1L);
            else deviceWrapper.in(Device::getId, allowedDeviceIds);
        }
        List<Device> devices = allowedDeviceIds == null
                ? deviceMapper.selectList(null) : deviceMapper.selectList(deviceWrapper);
        if (devices.isEmpty()) return emptyDue();
        Set<Long> deviceIds = new HashSet<>();
        devices.forEach(device -> deviceIds.add(device.getId()));

        List<DeviceFactor> configured = deviceFactorMapper.selectList(
                new LambdaQueryWrapper<DeviceFactor>().in(DeviceFactor::getDeviceId, deviceIds)
                        .eq(DeviceFactor::getEnabled, 1));
        Map<Long, Set<String>> factorsByDevice = new HashMap<>();
        for (DeviceFactor factor : configured) {
            factorsByDevice.computeIfAbsent(factor.getDeviceId(), key -> new HashSet<>()).add(factor.getFactorCode());
        }
        List<QcRecord> history = recordMapper.selectLatestForDue(LocalDateTime.now().minusDays(400));
        Map<String, QcRecord> latest = new HashMap<>();
        for (QcRecord record : history) {
            latest.putIfAbsent(key(record.getDeviceId(), record.getPlanCode(), record.getFactorCode()), record);
        }

        Map<Long, String> stationNames = stationNames(devices);
        Map<String, String> factorNames = factorNames();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime dueSoonLimit = now.plusDays(Math.max(1, days));
        List<Map<String, Object>> items = new ArrayList<>();
        long failed = 0, overdue = 0, dueSoon = 0, ok = 0;
        for (Device device : devices) {
            Set<String> configuredFactors = factorsByDevice.getOrDefault(device.getId(), Set.of());
            for (QcPlan plan : plansFor(device, resolveMode(device))) {
                if (plan.getFrequencyHours() == null || plan.getFrequencyHours() <= 0) continue;
                if (!appliesToWaterCategory(plan, device)) continue;
                for (String factorCode : plan.getFactorCodes()) {
                    if (!configuredFactors.contains(factorCode)) continue;
                    QcRecord last = latest.get(key(device.getId(), plan.getCode(), factorCode));
                    LocalDateTime nextDueAt = last == null ? null
                            : last.getPerformedAt().plusHours(plan.getFrequencyHours());
                    String status;
                    if (last != null && ("fail".equals(last.getResult()) || "pending".equals(last.getResult()))) {
                        status = "failed";
                        failed++;
                    } else if (nextDueAt == null || !nextDueAt.isAfter(now)) {
                        status = "overdue";
                        overdue++;
                    } else if (!nextDueAt.isAfter(dueSoonLimit)) {
                        status = "due_soon";
                        dueSoon++;
                    } else {
                        status = "ok";
                        ok++;
                    }
                    if (!includeOk && "ok".equals(status)) continue;
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("deviceId", device.getId());
                    item.put("deviceName", device.getName());
                    item.put("stationId", device.getStationId());
                    item.put("stationName", stationNames.get(device.getStationId()));
                    item.put("planCode", plan.getCode());
                    item.put("planName", plan.getName());
                    item.put("standardCode", plan.getStandardCode());
                    item.put("factorCode", factorCode);
                    item.put("factorName", factorNames.getOrDefault(factorCode, factorCode));
                    item.put("frequencyHours", plan.getFrequencyHours());
                    item.put("lastPerformedAt", last == null ? null : last.getPerformedAt());
                    item.put("lastResult", last == null ? null : last.getResult());
                    item.put("nextDueAt", nextDueAt);
                    item.put("status", status);
                    items.add(item);
                }
            }
        }
        items.sort(Comparator.comparingInt((Map<String, Object> item) -> dueOrder((String) item.get("status")))
                .thenComparing((Map<String, Object> item) -> (LocalDateTime) item.get("nextDueAt"),
                        Comparator.nullsFirst(Comparator.naturalOrder())));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("failed", failed);
        result.put("overdue", overdue);
        result.put("dueSoon", dueSoon);
        result.put("ok", ok);
        result.put("alerts", failed + overdue + dueSoon);
        result.put("items", items);
        return result;
    }

    private Evaluation evaluate(QcPlan plan, QcRecordRequest request) {
        String mode = resolveComparisonMode(plan, request.getFactorCode(), request.getExpectedValue());
        Double lower = request.getAcceptanceLower() == null
                ? defaultLower(plan, request.getFactorCode()) : request.getAcceptanceLower();
        Double upper = request.getAcceptanceUpper() == null
                ? defaultUpper(plan, request.getFactorCode(), request.getExpectedValue()) : request.getAcceptanceUpper();
        Double value = null;
        String unit = plan.getMetricUnit();
        if ("correlation".equals(mode)) {
            value = correlation(request.getPoints());
            unit = "r";
        } else if ("two_point".equals(mode)) {
            if (request.getPoints() == null || request.getPoints().size() < 2
                    || request.getPoints().stream().anyMatch(point -> point.getExpectedValue() == null || point.getMeasuredValue() == null)) {
                throw new IllegalArgumentException("换试剂后应填写两个不同浓度的校正点");
            }
        } else if ("direct".equals(mode)) {
            value = request.getMeasuredValue();
        } else if (request.getExpectedValue() != null && request.getMeasuredValue() != null) {
            if ("absolute_error".equals(mode)) {
                value = Math.abs(request.getMeasuredValue() - request.getExpectedValue());
                if (!hasText(unit)) unit = absoluteUnit(request.getFactorCode());
            } else if ("relative_error".equals(mode)) {
                if (Math.abs(request.getExpectedValue()) < 1e-12) {
                    throw new IllegalArgumentException("标准值为0时不能计算相对误差");
                }
                value = Math.abs(request.getMeasuredValue() - request.getExpectedValue())
                        / Math.abs(request.getExpectedValue()) * 100.0;
                unit = "%";
            }
        }

        String result;
        if (value != null && (lower != null || upper != null)) {
            boolean pass = (lower == null || value >= lower) && (upper == null || value <= upper);
            if (Set.of("water_multipoint_linearity", "water_component_change").contains(plan.getCode())) {
                pass = pass && multipointErrorsPass(request.getFactorCode(), request.getPoints());
            }
            result = pass ? "pass" : "fail";
        } else if ("pass".equals(request.getResult()) || "fail".equals(request.getResult())) {
            result = request.getResult();
        } else {
            result = "pending";
        }
        return new Evaluation(value, unit, lower, upper, result);
    }

    private void applyDailyDrift(QcRecord record, QcPlan plan, QcRecordRequest request) {
        if (!Set.of("water_low_standard", "water_high_standard").contains(plan.getCode())) return;
        if (request.getCheckUpperLimit() == null || request.getCheckUpperLimit() <= 0) {
            throw new IllegalArgumentException("每日标样核查必须填写标样核查上限值 IC");
        }
        record.setCheckUpperLimit(request.getCheckUpperLimit());
        record.setDriftLimit(5.0);
        QcRecord previous = recordMapper.selectOne(new LambdaQueryWrapper<QcRecord>()
                .eq(QcRecord::getDeviceId, record.getDeviceId())
                .eq(QcRecord::getPlanCode, record.getPlanCode())
                .eq(QcRecord::getFactorCode, record.getFactorCode())
                .lt(QcRecord::getPerformedAt, record.getPerformedAt())
                .orderByDesc(QcRecord::getPerformedAt)
                .last("LIMIT 1"));
        if (previous == null || previous.getMeasuredValue() == null || record.getMeasuredValue() == null) {
            record.setDriftResult("pending");
            return;
        }
        double drift = Math.abs(record.getMeasuredValue() - previous.getMeasuredValue())
                / request.getCheckUpperLimit() * 100.0;
        record.setDriftValue(drift);
        record.setDriftResult(drift <= 5.0 ? "pass" : "fail");
        if ("fail".equals(record.getDriftResult())) record.setResult("fail");
    }

    private boolean multipointErrorsPass(String factorCode, List<QcMeasurementPoint> points) {
        double blankLimit = Map.of("w01019", 1.0, "w21003", 0.2, "w21011", 0.02, "w21001", 0.3)
                .getOrDefault(factorCode, 0.0);
        for (QcMeasurementPoint point : points) {
            double expected = point.getExpectedValue();
            double measured = point.getMeasuredValue();
            if (Math.abs(expected) < 1e-12) {
                if (Math.abs(measured - expected) > blankLimit) return false;
            } else if (Math.abs(measured - expected) / Math.abs(expected) * 100.0 > 10.0) {
                return false;
            }
        }
        return true;
    }

    private String resolveComparisonMode(QcPlan plan, String factorCode, Double expected) {
        if ("water_conventional_check".equals(plan.getCode())) {
            if (Set.of("w01001", "w01009").contains(factorCode)) return "absolute_error";
            if ("w01014".equals(factorCode)) return expected != null && expected <= 100 ? "absolute_error" : "relative_error";
            return "relative_error";
        }
        if ("water_actual_sample".equals(plan.getCode())) {
            return Set.of("w01010", "w01001", "w01009").contains(factorCode)
                    ? "absolute_error" : "relative_error";
        }
        return plan.getComparisonMode();
    }

    private Double defaultLower(QcPlan plan, String factorCode) {
        if ("water_spike_recovery".equals(plan.getCode())) return 80.0;
        return plan.getAcceptanceLower();
    }

    private Double defaultUpper(QcPlan plan, String factorCode, Double expected) {
        if ("water_low_standard".equals(plan.getCode())) {
            return Map.of("w01019", 1.0, "w21003", 0.2, "w21011", 0.02, "w21001", 0.3).get(factorCode);
        }
        if ("water_high_standard".equals(plan.getCode())) return "w01019".equals(factorCode) ? 10.0 : 5.0;
        if ("water_conventional_check".equals(plan.getCode())) {
            if ("w01001".equals(factorCode)) return 0.15;
            if ("w01009".equals(factorCode)) return 0.3;
            if ("w01014".equals(factorCode)) return 5.0;
            if ("w01003".equals(factorCode)) {
                return expected != null && expected > 30 && expected <= 50 ? 15.0 : 10.0;
            }
        }
        if ("water_actual_sample".equals(plan.getCode())) {
            if ("w01010".equals(factorCode)) return 0.5;
            if ("w01001".equals(factorCode)) return 0.5;
            if ("w01009".equals(factorCode)) return 0.8;
            if ("w01014".equals(factorCode)) return expected != null && expected <= 100 ? 10.0 : 10.0;
            if ("w01003".equals(factorCode)) return expected != null && expected <= 50 ? 30.0 : 20.0;
        }
        if ("water_spike_recovery".equals(plan.getCode())) return 120.0;
        return plan.getAcceptanceUpper();
    }

    private Double correlation(List<QcMeasurementPoint> points) {
        if (points == null || points.size() < 4) throw new IllegalArgumentException("多点线性核查至少需要4个浓度点");
        double meanX = points.stream().map(QcMeasurementPoint::getExpectedValue)
                .filter(java.util.Objects::nonNull).mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
        double meanY = points.stream().map(QcMeasurementPoint::getMeasuredValue)
                .filter(java.util.Objects::nonNull).mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
        if (Double.isNaN(meanX) || Double.isNaN(meanY)) throw new IllegalArgumentException("多点数据不完整");
        double numerator = 0, xSquare = 0, ySquare = 0;
        for (QcMeasurementPoint point : points) {
            if (point.getExpectedValue() == null || point.getMeasuredValue() == null) {
                throw new IllegalArgumentException("多点数据不完整");
            }
            double x = point.getExpectedValue() - meanX;
            double y = point.getMeasuredValue() - meanY;
            numerator += x * y;
            xSquare += x * x;
            ySquare += y * y;
        }
        if (xSquare == 0 || ySquare == 0) throw new IllegalArgumentException("多点浓度不能全部相同");
        return numerator / Math.sqrt(xSquare * ySquare);
    }

    private void addWaterPlans(List<QcPlan> plans) {
        plans.add(plan("water_low_standard", "低浓度标样核查", "surface_water", "HJ 915.3-2024", "standard_check", WATER_ANALYZERS, 24, 0, "absolute_error", null, null, "mg/L", "按因子采用绝对误差限值", "全部水质类别"));
        plans.add(plan("water_high_standard", "高浓度标样核查", "surface_water", "HJ 915.3-2024", "standard_check", WATER_ANALYZERS, 24, 0, "relative_error", 0.0, null, "%", "CODMn ±10%，其余因子 ±5%", "全部水质类别"));
        plans.add(plan("water_conventional_check", "常规参数标样核查", "surface_water", "HJ 915.3-2024", "standard_check", WATER_CONVENTIONAL.subList(1, WATER_CONVENTIONAL.size()), 168, 96, "dynamic", 0.0, null, "", "pH、溶解氧、电导率、浊度按表2判定", "全部水质类别"));
        plans.add(plan("water_multipoint_linearity", "多点线性核查", "surface_water", "HJ 915.3-2024", "linearity", WATER_ANALYZERS, 720, 0, "correlation", 0.98, null, "r", "零、低、中、高4点，相关系数 r≥0.98", "全部水质类别"));
        plans.add(plan("water_integration_check", "集成影响检查", "surface_water", "HJ 915.3-2024", "integration", WATER_ANALYZERS, 720, 0, "relative_error", 0.0, 10.0, "%", "相对误差≤10%", "Ⅲ~劣Ⅴ类水体"));
        plans.add(plan("water_spike_recovery", "加标回收率测试", "surface_water", "HJ 915.3-2024", "recovery", WATER_ANALYZERS, 720, 0, "direct", 80.0, 120.0, "%", "加标回收率80%~120%", "Ⅲ~劣Ⅴ类水体"));
        List<String> all = new ArrayList<>(WATER_CONVENTIONAL);
        all.addAll(WATER_ANALYZERS);
        plans.add(plan("water_actual_sample", "实际水样比对", "surface_water", "HJ 915.3-2024", "comparison", all, 2160, 0, "dynamic", null, null, "", "按因子和水质类别采用表2限值", "全部水质类别"));
        plans.add(plan("water_reagent_change", "更换试剂后两点校正", "surface_water", "HJ 915.3-2024", "event_calibration", WATER_ANALYZERS, 0, 0, "two_point", null, null, "", "更换试剂后至少使用两个不同浓度校正液校正", "更换试剂时"));
        plans.add(plan("water_component_change", "关键部件更换后多点核查", "surface_water", "HJ 915.3-2024", "event_linearity", WATER_ANALYZERS, 0, 0, "correlation", 0.98, null, "r", "关键部件更换后开展多点线性核查，必要时实际水样比对", "更换关键部件时"));
        plans.add(plan("water_restart_verification", "停运恢复质控核查", "surface_water", "HJ 915.3-2024", "restart_check", all, 0, 0, "manual", null, null, "", "恢复运行前开展标样核查，水质变化较大时开展实际水样比对", "停运恢复时"));
    }

    private QcPlan copyWithFactors(QcPlan plan, List<String> factors) {
        return new QcPlan(plan.getCode(), plan.getName(), plan.getMonitoringMode(), plan.getStandardCode(),
                plan.getQcType(), factors, plan.getFrequencyHours(), plan.getMinIntervalHours(),
                plan.getComparisonMode(), plan.getAcceptanceLower(), plan.getAcceptanceUpper(),
                plan.getMetricUnit(), plan.getAcceptanceDescription(), plan.getApplicability());
    }

    private String absoluteUnit(String factorCode) {
        if ("w01010".equals(factorCode)) return "℃";
        if ("w01014".equals(factorCode)) return "μS/cm";
        if ("w01003".equals(factorCode)) return "NTU";
        if (factorCode != null && factorCode.startsWith("a")) return "mg/m³";
        if ("w01001".equals(factorCode)) return "pH";
        return "mg/L";
    }

    private void addAirPlans(List<QcPlan> plans, Device device) {
        int zeroSpanFrequency = device != null && Boolean.TRUE.equals(device.getAutoQcEnabled()) ? 24 : 168;
        plans.add(plan("air_gas_zero", "气态分析仪零点检查", "ambient_air", "HJ 818-2018", "zero_check", AIR_GASES, zeroSpanFrequency, 0, "absolute_error", 0.0, null, "", "具备自动条件每日；手工条件至少每周，限值按仪器量程", "气态污染物"));
        plans.add(plan("air_gas_span", "气态分析仪跨度检查", "ambient_air", "HJ 818-2018", "span_check", AIR_GASES, zeroSpanFrequency, 0, "relative_error", 0.0, null, "%", "标气一般取80%量程，限值按仪器量程", "气态污染物"));
        plans.add(plan("air_gas_multipoint", "气态分析仪多点校准", "ambient_air", "HJ 818-2018", "linearity", AIR_GASES, 4380, 0, "correlation", null, null, "r", "至少每半年一次，按附录要求判定", "气态污染物"));
        plans.add(plan("air_no2_converter", "NO2转换效率检查", "ambient_air", "HJ 818-2018", "converter", List.of("a21004"), 4380, 0, "direct", 96.0, null, "%", "转换效率≥96%", "化学发光法NO2"));
        plans.add(plan("air_gas_sample_flow", "气态分析仪采样流量检查", "ambient_air", "HJ 818-2018", "flow", AIR_GASES, 720, 0, "relative_error", 0.0, 10.0, "%", "流量误差≤±10%", "气态污染物"));
        plans.add(plan("air_pm_flow", "颗粒物采样流量检查", "ambient_air", "HJ 817-2018", "flow", AIR_PM, 720, 0, "relative_error", 0.0, 5.0, "%", "实测流量与设定流量误差≤±5%", "PM10/PM2.5"));
        plans.add(plan("air_pm_temperature", "颗粒物仪器气温检查", "ambient_air", "HJ 817-2018", "temperature", AIR_PM, 2160, 0, "absolute_error", 0.0, 2.0, "℃", "显示与实测误差≤±2℃", "PM10/PM2.5"));
        plans.add(plan("air_pm_pressure", "颗粒物仪器气压检查", "ambient_air", "HJ 817-2018", "pressure", AIR_PM, 2160, 0, "absolute_error", 0.0, 1.0, "kPa", "显示与实测误差≤±1 kPa", "PM10/PM2.5"));
        plans.add(plan("air_pm_k0", "振荡天平校准常数检查", "ambient_air", "HJ 817-2018", "calibration_constant", AIR_PM, 4380, 0, "relative_error", 0.0, 2.5, "%", "实测K0与出厂K0误差≤±2.5%", "振荡天平法"));
        List<String> allAir = new ArrayList<>(AIR_GASES);
        allAir.addAll(AIR_PM);
        plans.add(plan("air_maintenance_verification", "维护后校准与恢复确认", "ambient_air", "HJ 817-2018 / HJ 818-2018", "restart_check", allAir, 0, 0, "manual", null, null, "", "检修、关键参数调整或采样系统维护后确认校准和数据恢复", "维护或检修后"));
    }

    private QcPlan plan(String code, String name, String mode, String standard, String type,
                        List<String> factors, int frequency, int minimum, String comparison,
                        Double lower, Double upper, String unit, String description, String applicability) {
        return new QcPlan(code, name, mode, standard, type, factors, frequency, minimum,
                comparison, lower, upper, unit, description, applicability);
    }

    private boolean appliesToWaterCategory(QcPlan plan, Device device) {
        if (!Set.of("water_integration_check", "water_spike_recovery").contains(plan.getCode())) return true;
        String profile = device.getStandardProfile();
        return profile == null || !(profile.endsWith("_i") || profile.endsWith("_ii"));
    }

    private String resolveMode(Device device) {
        if (device == null) return null;
        if (hasText(device.getMonitoringMode())) return device.getMonitoringMode();
        return "water".equals(device.getType()) ? "surface_water"
                : "air".equals(device.getType()) ? "ambient_air" : device.getType();
    }

    private String writePoints(List<QcMeasurementPoint> points) {
        if (points == null || points.isEmpty()) return null;
        try {
            return objectMapper.writeValueAsString(points);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("质控测量点格式不正确");
        }
    }

    private void fillNames(List<QcRecord> records) {
        if (records == null || records.isEmpty()) return;
        Set<Long> stationIds = new HashSet<>(), deviceIds = new HashSet<>(), userIds = new HashSet<>();
        Set<String> factorCodes = new HashSet<>();
        for (QcRecord record : records) {
            if (record.getStationId() != null) stationIds.add(record.getStationId());
            if (record.getDeviceId() != null) deviceIds.add(record.getDeviceId());
            if (record.getOperatorId() != null) userIds.add(record.getOperatorId());
            if (record.getFactorCode() != null) factorCodes.add(record.getFactorCode());
        }
        Map<Long, String> stations = new HashMap<>(), devices = new HashMap<>(), users = new HashMap<>();
        Map<String, String> factors = new HashMap<>();
        if (!stationIds.isEmpty()) for (Station item : stationMapper.selectBatchIds(stationIds)) stations.put(item.getId(), item.getName());
        if (!deviceIds.isEmpty()) for (Device item : deviceMapper.selectBatchIds(deviceIds)) devices.put(item.getId(), item.getName());
        if (!userIds.isEmpty()) for (SysUser item : userMapper.selectBatchIds(userIds)) users.put(item.getId(), item.getRealName());
        if (!factorCodes.isEmpty()) for (Factor item : factorMapper.selectList(new LambdaQueryWrapper<Factor>().in(Factor::getCode, factorCodes))) factors.put(item.getCode(), item.getName());
        for (QcRecord record : records) {
            record.setStationName(stations.get(record.getStationId()));
            record.setDeviceName(devices.get(record.getDeviceId()));
            record.setOperatorName(users.get(record.getOperatorId()));
            record.setFactorName(factors.get(record.getFactorCode()));
        }
    }

    private Map<Long, String> stationNames(List<Device> devices) {
        Set<Long> ids = new HashSet<>();
        devices.forEach(device -> { if (device.getStationId() != null) ids.add(device.getStationId()); });
        Map<Long, String> names = new HashMap<>();
        if (!ids.isEmpty()) for (Station station : stationMapper.selectBatchIds(ids)) names.put(station.getId(), station.getName());
        return names;
    }

    private Map<String, String> factorNames() {
        Map<String, String> names = new HashMap<>();
        for (Factor factor : factorMapper.selectList(null)) names.put(factor.getCode(), factor.getName());
        return names;
    }

    private Map<String, Object> emptyDue() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("failed", 0L); result.put("overdue", 0L); result.put("dueSoon", 0L);
        result.put("ok", 0L); result.put("alerts", 0L); result.put("items", List.of());
        return result;
    }

    private int dueOrder(String status) {
        return "failed".equals(status) ? 0 : "overdue".equals(status) ? 1 : "due_soon".equals(status) ? 2 : 3;
    }

    private String key(Long deviceId, String planCode, String factorCode) {
        return deviceId + "|" + planCode + "|" + factorCode;
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private record Evaluation(Double value, String unit, Double lower, Double upper, String result) {}
}
