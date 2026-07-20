package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.entity.*;
import com.zhongli.yunwei.mapper.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import org.springframework.scheduling.annotation.Scheduled;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AlarmService {

    @Autowired
    private AlarmRecordMapper alarmRecordMapper;
    @Autowired
    private AlarmRuleMapper alarmRuleMapper;
    @Autowired
    private DeviceMapper deviceMapper;
    @Autowired
    private FactorMapper factorMapper;
    @Autowired
    private DeviceFactorMapper deviceFactorMapper;
    @Autowired
    private MonitoringStandardRuleMapper monitoringStandardRuleMapper;
    @Autowired
    private WebSocketService webSocketService;

    private final Map<CustomRuleStateKey, CustomRuleState> customRuleStates = new ConcurrentHashMap<>();

    public void checkData(Long deviceId, String factorCode, Double value, LocalDateTime dataTime) {
        Device device = deviceMapper.selectById(deviceId);
        checkData(device, List.of(new AlarmData(factorCode, value)), dataTime);
    }

    public void checkData(Device device, String factorCode, Double value, LocalDateTime dataTime) {
        checkData(device, List.of(new AlarmData(factorCode, value)), dataTime);
    }

    public void checkData(Device device, List<AlarmData> values, LocalDateTime dataTime) {
        if (device == null || values == null || values.isEmpty()) return;
        List<AlarmData> validValues = values.stream()
                .filter(AlarmData::isValidMonitoringData)
                .toList();
        Set<String> factorCodes = new HashSet<>();
        for (AlarmData value : validValues) {
            if (value.factorCode() != null && value.value() != null) factorCodes.add(value.factorCode());
        }
        if (factorCodes.isEmpty()) return;

        Map<String, Factor> factorMap = factorMapper.selectList(
                        new LambdaQueryWrapper<Factor>().in(Factor::getCode, factorCodes))
                .stream().collect(java.util.stream.Collectors.toMap(Factor::getCode, factor -> factor));
        Map<String, DeviceFactor> deviceFactorMap = deviceFactorMapper.selectList(
                        new LambdaQueryWrapper<DeviceFactor>()
                                .eq(DeviceFactor::getDeviceId, device.getId())
                                .in(DeviceFactor::getFactorCode, factorCodes))
                .stream().collect(java.util.stream.Collectors.toMap(DeviceFactor::getFactorCode, config -> config));

        LambdaQueryWrapper<AlarmRule> ruleQuery = new LambdaQueryWrapper<AlarmRule>()
                .eq(AlarmRule::getEnabled, 1)
                .in(AlarmRule::getFactorCode, factorCodes);
        ruleQuery.and(scope -> {
            scope.eq(AlarmRule::getDeviceId, device.getId());
            if (device.getStationId() != null) {
                scope.or().eq(AlarmRule::getStationId, device.getStationId());
            }
            scope.or(global -> global.isNull(AlarmRule::getDeviceId)
                    .isNull(AlarmRule::getStationId));
        });
        List<AlarmRule> rules = alarmRuleMapper.selectList(ruleQuery);
        Map<String, List<AlarmRule>> rulesByFactor = rules.stream()
                .collect(java.util.stream.Collectors.groupingBy(AlarmRule::getFactorCode));

        Map<String, List<MonitoringStandardRule>> standardRulesByFactor = Collections.emptyMap();
        if (device.getStandardProfile() != null && !device.getStandardProfile().isBlank()) {
            List<MonitoringStandardRule> standardRules = monitoringStandardRuleMapper.selectList(
                    new LambdaQueryWrapper<MonitoringStandardRule>()
                            .eq(MonitoringStandardRule::getEnabled, 1)
                            .eq(MonitoringStandardRule::getProfileCode, device.getStandardProfile())
                            .in(MonitoringStandardRule::getFactorCode, factorCodes));
            standardRulesByFactor = standardRules.stream()
                    .collect(java.util.stream.Collectors.groupingBy(MonitoringStandardRule::getFactorCode));
        }

        for (AlarmData data : validValues) {
            Factor factor = factorMap.get(data.factorCode());
            DeviceFactor deviceFactor = deviceFactorMap.get(data.factorCode());
            if (data.value() == null || isFactorDisabled(factor, deviceFactor)) continue;

            boolean hasProfile = device.getStandardProfile() != null && !device.getStandardProfile().isBlank();
            Double upper = deviceFactor != null && deviceFactor.getAlarmUpper() != null
                    ? deviceFactor.getAlarmUpper()
                    : !hasProfile && factor != null ? factor.getAlarmUpper() : null;
            Double lower = deviceFactor != null && deviceFactor.getAlarmLower() != null
                    ? deviceFactor.getAlarmLower()
                    : !hasProfile && factor != null ? factor.getAlarmLower() : null;
            String thresholdSource = deviceFactor != null &&
                    (deviceFactor.getAlarmUpper() != null || deviceFactor.getAlarmLower() != null)
                    ? "custom" : "legacy";
            checkValue(device, data, dataTime, upper, lower, thresholdSource,
                    rulesByFactor.getOrDefault(data.factorCode(), Collections.emptyList()),
                    standardRulesByFactor.getOrDefault(data.factorCode(), Collections.emptyList()));
        }
    }

    public void checkStandardData(Device device, AlarmData data, LocalDateTime dataTime) {
        if (device == null || data == null || !data.isValidMonitoringData()) return;
        if (device.getStandardProfile() == null || device.getStandardProfile().isBlank()) return;

        Factor factor = factorMapper.selectOne(new LambdaQueryWrapper<Factor>()
                .eq(Factor::getCode, data.factorCode()).last("LIMIT 1"));
        DeviceFactor deviceFactor = deviceFactorMapper.selectOne(new LambdaQueryWrapper<DeviceFactor>()
                .eq(DeviceFactor::getDeviceId, device.getId())
                .eq(DeviceFactor::getFactorCode, data.factorCode()).last("LIMIT 1"));
        if (isFactorDisabled(factor, deviceFactor)) return;

        List<MonitoringStandardRule> standardRules = monitoringStandardRuleMapper.selectList(
                new LambdaQueryWrapper<MonitoringStandardRule>()
                        .eq(MonitoringStandardRule::getEnabled, 1)
                        .eq(MonitoringStandardRule::getProfileCode, device.getStandardProfile())
                        .eq(MonitoringStandardRule::getFactorCode, data.factorCode()));
        for (MonitoringStandardRule rule : standardRules) {
            if (!matchesStandardRule(rule, data, dataTime)) continue;
            double evaluationValue = normalizeStandardEvaluationValue(rule, data.value());
            if (("upper".equals(rule.getAlarmType()) && evaluationValue > rule.getThreshold()) ||
                    ("lower".equals(rule.getAlarmType()) && evaluationValue < rule.getThreshold())) {
                createAlarmFromStandard(device, data.withValue(evaluationValue), rule, dataTime);
            }
        }
    }

    private boolean isFactorDisabled(Factor factor, DeviceFactor deviceFactor) {
        if (deviceFactor != null) {
            return Integer.valueOf(0).equals(deviceFactor.getEnabled());
        }
        return factor != null && Integer.valueOf(0).equals(factor.getEnabled());
    }

    private void checkValue(Device device, AlarmData data, LocalDateTime dataTime,
                            Double upper, Double lower, String thresholdSource,
                            List<AlarmRule> rules, List<MonitoringStandardRule> standardRules) {
        String factorCode = data.factorCode();
        Double value = data.value();
        for (MonitoringStandardRule rule : standardRules) {
            if (!matchesStandardRule(rule, data, dataTime)) continue;
            double evaluationValue = normalizeStandardEvaluationValue(rule, value);
            if (("upper".equals(rule.getAlarmType()) && evaluationValue > rule.getThreshold()) ||
                    ("lower".equals(rule.getAlarmType()) && evaluationValue < rule.getThreshold())) {
                createAlarmFromStandard(device, data.withValue(evaluationValue), rule, dataTime);
            }
        }

        if (upper != null && value > upper) {
            createAlarm(device, data, "upper", value, upper, dataTime, thresholdSource);
        }

        if (lower != null && value < lower) {
            createAlarm(device, data, "lower", value, lower, dataTime, thresholdSource);
        }

        for (AlarmRule rule : rules) {
            evaluateCustomRule(device, data, rule, value, dataTime);
        }
    }

    private void evaluateCustomRule(Device device, AlarmData data, AlarmRule rule,
                                    double value, LocalDateTime dataTime) {
        if (rule.getThreshold() == null || !matchesCustomRule(rule, data)) return;

        CustomRuleStateKey stateKey = new CustomRuleStateKey(
                rule.getId(), device.getId(), data.factorCode(), rule.getAlarmType(),
                normalizedPeriod(data.dataType()), normalizedPeriod(data.statType()));
        boolean exceeded = "upper".equals(rule.getAlarmType()) && value > rule.getThreshold()
                || "lower".equals(rule.getAlarmType()) && value < rule.getThreshold();
        if (!exceeded) {
            customRuleStates.remove(stateKey);
            return;
        }

        int durationSeconds = Math.max(0, Optional.ofNullable(rule.getDuration()).orElse(60));
        if (durationSeconds == 0) {
            createAlarmFromRule(device, data, rule, value, dataTime);
            return;
        }

        LocalDateTime observedAt = dataTime == null ? LocalDateTime.now() : dataTime;
        boolean[] shouldTrigger = {false};
        customRuleStates.compute(stateKey, (key, previous) -> {
            if (previous == null) {
                return new CustomRuleState(observedAt, observedAt, false);
            }
            if (observedAt.isBefore(previous.lastObservedAt())) return previous;
            if (Duration.between(previous.lastObservedAt(), observedAt).getSeconds()
                    > allowedObservationGapSeconds(data.dataType())) {
                return new CustomRuleState(observedAt, observedAt, false);
            }
            if (!previous.alarmed()
                    && Duration.between(previous.startedAt(), observedAt).getSeconds() >= durationSeconds) {
                shouldTrigger[0] = true;
                return new CustomRuleState(previous.startedAt(), observedAt, true);
            }
            return new CustomRuleState(previous.startedAt(), observedAt, previous.alarmed());
        });
        if (shouldTrigger[0]) {
            createAlarmFromRule(device, data, rule, value, dataTime);
        }
    }

    private boolean matchesCustomRule(AlarmRule rule, AlarmData data) {
        return matchesPeriod(rule.getDataType(), data.dataType())
                && matchesPeriod(rule.getStatType(), data.statType());
    }

    private boolean matchesPeriod(String configured, String actual) {
        if (configured == null || configured.isBlank() || "*".equals(configured)) return true;
        return actual != null && configured.equalsIgnoreCase(actual);
    }

    private String normalizedPeriod(String value) {
        return value == null || value.isBlank() ? "*" : value.toLowerCase(Locale.ROOT);
    }

    private long allowedObservationGapSeconds(String dataType) {
        if (dataType == null) return 900;
        return switch (dataType.toLowerCase(Locale.ROOT)) {
            case "minutely" -> 1800;
            case "hourly", AirQualityAggregationService.ROLLING_8H -> 7200;
            case "daily", AirQualityDailyEvaluationService.DAILY_EVALUATION -> 93600;
            default -> 900;
        };
    }

    private record CustomRuleStateKey(Long ruleId, Long deviceId, String factorCode,
                                      String alarmType, String dataType, String statType) {}

    private record CustomRuleState(LocalDateTime startedAt, LocalDateTime lastObservedAt,
                                   boolean alarmed) {}

    private boolean matchesStandardRule(MonitoringStandardRule rule, AlarmData data,
                                        LocalDateTime dataTime) {
        if (rule.getThreshold() == null || data.dataType() == null) return false;
        if (!"*".equals(rule.getDataType()) &&
                !rule.getDataType().equalsIgnoreCase(data.dataType())) return false;
        if (rule.getStatType() != null && !rule.getStatType().isBlank() &&
                (data.statType() == null || !rule.getStatType().equalsIgnoreCase(data.statType()))) return false;
        if (dataTime != null) {
            if (rule.getEffectiveFrom() != null && dataTime.toLocalDate().isBefore(rule.getEffectiveFrom())) return false;
            if (rule.getEffectiveTo() != null && dataTime.toLocalDate().isAfter(rule.getEffectiveTo())) return false;
        }
        return true;
    }

    private double normalizeStandardEvaluationValue(MonitoringStandardRule rule, double value) {
        if (!"GB 3095-2026".equalsIgnoreCase(rule.getStandardCode())) return value;
        if ("a21005".equalsIgnoreCase(rule.getFactorCode())) {
            return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_EVEN).doubleValue();
        }
        return BigDecimal.valueOf(value)
                .movePointRight(3)
                .setScale(0, RoundingMode.HALF_EVEN)
                .movePointLeft(3)
                .doubleValue();
    }

    public record AlarmData(String factorCode, Double value, String flag,
                            String dataType, String statType) {
        public AlarmData(String factorCode, Double value) {
            this(factorCode, value, "N", null, null);
        }

        public AlarmData withValue(Double evaluationValue) {
            return new AlarmData(factorCode, evaluationValue, flag, dataType, statType);
        }

        public boolean isValidMonitoringData() {
            if (flag == null || !"N".equalsIgnoreCase(flag.trim())) return false;
            if (dataType == null || dataType.isBlank() || statType == null || statType.isBlank()) return true;
            if ("realtime".equalsIgnoreCase(dataType)) {
                return "Rtd".equalsIgnoreCase(statType) || "ZsRtd".equalsIgnoreCase(statType);
            }
            if (AirQualityDailyEvaluationService.DAILY_EVALUATION.equalsIgnoreCase(dataType)) {
                return "Avg".equalsIgnoreCase(statType) || "Max8h".equalsIgnoreCase(statType);
            }
            if (Set.of("minutely", "hourly", "daily", AirQualityAggregationService.ROLLING_8H)
                    .contains(dataType.toLowerCase(Locale.ROOT))) {
                return "Avg".equalsIgnoreCase(statType) || "ZsAvg".equalsIgnoreCase(statType);
            }
            return false;
        }
    }

    private void createAlarm(Device device, AlarmData data, String alarmType,
                             Double value, Double threshold, LocalDateTime dataTime,
                             String alarmSource) {
        String factorCode = data.factorCode();
        if (isDuplicateAlarm(device.getId(), factorCode, alarmType, dataTime)) return;

        AlarmRecord alarm = new AlarmRecord();
        alarm.setDeviceId(device.getId());
        alarm.setFactorCode(factorCode);
        alarm.setAlarmType(alarmType);
        alarm.setAlarmValue(value);
        alarm.setThresholdValue(threshold);
        alarm.setAlarmSource(alarmSource);
        alarm.setDataType(data.dataType());
        alarm.setStatType(data.statType());
        alarm.setDataTime(dataTime);
        alarm.setStatus("active");
        alarmRecordMapper.insert(alarm);

        // WebSocket推送报警
        try {
            webSocketService.pushAlarm(alarm.getId(), device.getId(), device.getName(),
                    factorCode, alarmType, value, threshold, dataTime);
        } catch (Exception e) {
            // ignore push failure
        }
    }

    private void createAlarmFromStandard(Device device, AlarmData data,
                                         MonitoringStandardRule rule, LocalDateTime dataTime) {
        if (isDuplicateStandardAlarm(device.getId(), data, rule.getAlarmType(), dataTime)) return;

        AlarmRecord alarm = new AlarmRecord();
        alarm.setDeviceId(device.getId());
        alarm.setFactorCode(data.factorCode());
        alarm.setAlarmType(rule.getAlarmType());
        alarm.setAlarmValue(data.value());
        alarm.setThresholdValue(rule.getThreshold());
        alarm.setAlarmSource("standard");
        alarm.setStandardCode(rule.getStandardCode());
        alarm.setStandardLevel(rule.getStandardLevel());
        alarm.setDataType(data.dataType());
        alarm.setStatType(data.statType());
        alarm.setDataTime(dataTime);
        alarm.setStatus("active");
        alarmRecordMapper.insert(alarm);

        try {
            webSocketService.pushAlarm(alarm.getId(), device.getId(), device.getName(),
                    data.factorCode(), rule.getAlarmType(), data.value(), rule.getThreshold(), dataTime);
        } catch (Exception e) {
            // ignore push failure
        }
    }

    private void createAlarmFromRule(Device device, AlarmData data, AlarmRule rule,
                                     Double value, LocalDateTime dataTime) {
        String factorCode = data.factorCode();
        if (isDuplicateAlarm(device.getId(), factorCode, rule.getAlarmType(), dataTime)) return;

        AlarmRecord alarm = new AlarmRecord();
        alarm.setDeviceId(device.getId());
        alarm.setFactorCode(factorCode);
        alarm.setAlarmType(rule.getAlarmType());
        alarm.setAlarmValue(value);
        alarm.setThresholdValue(rule.getThreshold());
        alarm.setAlarmSource("custom");
        alarm.setDataType(data.dataType());
        alarm.setStatType(data.statType());
        alarm.setDataTime(dataTime);
        alarm.setStatus("active");
        alarmRecordMapper.insert(alarm);

        // WebSocket推送报警
        try {
            webSocketService.pushAlarm(alarm.getId(), device.getId(), device.getName(),
                    factorCode, rule.getAlarmType(), value, rule.getThreshold(), dataTime);
        } catch (Exception e) {
            // ignore push failure
        }
    }

    public boolean isDuplicateAlarm(Long deviceId, String factorCode, String alarmType, LocalDateTime dataTime) {
        LocalDateTime tenMinutesAgo = dataTime.minusMinutes(10);
        Long count = alarmRecordMapper.selectCount(
                new LambdaQueryWrapper<AlarmRecord>()
                        .eq(AlarmRecord::getDeviceId, deviceId)
                        .eq(AlarmRecord::getFactorCode, factorCode)
                        .eq(AlarmRecord::getAlarmType, alarmType)
                        .ge(AlarmRecord::getCreatedAt, tenMinutesAgo));
        return count != null && count > 0;
    }

    private boolean isDuplicateStandardAlarm(Long deviceId, AlarmData data, String alarmType,
                                              LocalDateTime dataTime) {
        if (dataTime == null) {
            return isDuplicateAlarm(deviceId, data.factorCode(), alarmType, LocalDateTime.now());
        }
        LambdaQueryWrapper<AlarmRecord> query = new LambdaQueryWrapper<AlarmRecord>()
                .eq(AlarmRecord::getDeviceId, deviceId)
                .eq(AlarmRecord::getFactorCode, data.factorCode())
                .eq(AlarmRecord::getAlarmType, alarmType)
                .eq(AlarmRecord::getAlarmSource, "standard")
                .eq(AlarmRecord::getDataTime, dataTime);
        if (data.dataType() == null) query.isNull(AlarmRecord::getDataType);
        else query.eq(AlarmRecord::getDataType, data.dataType());
        if (data.statType() == null) query.isNull(AlarmRecord::getStatType);
        else query.eq(AlarmRecord::getStatType, data.statType());
        Long count = alarmRecordMapper.selectCount(query);
        return count != null && count > 0;
    }

    @Scheduled(fixedRate = 300000)
    public void checkDeviceOffline() {
        LocalDateTime oneHourAgo = LocalDateTime.now().minusHours(1);
        List<Device> devices = deviceMapper.selectList(
                new LambdaQueryWrapper<Device>().eq(Device::getStatus, "online"));

        for (Device device : devices) {
            if (device.getLastOnlineAt() != null && device.getLastOnlineAt().isBefore(oneHourAgo)) {
                device.setStatus("offline");
                deviceMapper.updateById(device);

                // WebSocket推送设备离线
                try {
                    webSocketService.pushDeviceStatus(device.getId(), device.getName(), "offline");
                } catch (Exception e) {
                    // ignore push failure
                }

                if (!isDuplicateAlarm(device.getId(), "OFFLINE", "offline", LocalDateTime.now())) {
                    AlarmRecord alarm = new AlarmRecord();
                    alarm.setDeviceId(device.getId());
                    alarm.setFactorCode("OFFLINE");
                    alarm.setAlarmType("offline");
                    alarm.setAlarmSource("system");
                    alarm.setDataTime(LocalDateTime.now());
                    alarm.setStatus("active");
                    alarmRecordMapper.insert(alarm);

                    // WebSocket推送掉线报警
                    try {
                        webSocketService.pushAlarm(alarm.getId(), device.getId(), device.getName(),
                                "OFFLINE", "offline", null, null, LocalDateTime.now());
                    } catch (Exception e) {
                        // ignore push failure
                    }
                }
            }
        }
    }

    public PageResult<AlarmRecord> list(String alarmType, String status, Long deviceId, int page, int size) {
        return list(alarmType, status, deviceId, null, page, size);
    }

    public PageResult<AlarmRecord> list(String alarmType, String status, Long deviceId,
                                        Set<Long> allowedDeviceIds, int page, int size) {
        LambdaQueryWrapper<AlarmRecord> wrapper = new LambdaQueryWrapper<>();
        if (alarmType != null && !alarmType.isEmpty()) {
            wrapper.eq(AlarmRecord::getAlarmType, alarmType);
        }
        if (status != null && !status.isEmpty()) {
            wrapper.eq(AlarmRecord::getStatus, status);
        }
        if (deviceId != null) {
            wrapper.eq(AlarmRecord::getDeviceId, deviceId);
        }
        if (allowedDeviceIds != null) {
            if (allowedDeviceIds.isEmpty()) wrapper.eq(AlarmRecord::getDeviceId, -1L);
            else wrapper.in(AlarmRecord::getDeviceId, allowedDeviceIds);
        }
        wrapper.orderByDesc(AlarmRecord::getCreatedAt);

        Page<AlarmRecord> result = alarmRecordMapper.selectPage(new Page<>(page, size), wrapper);
        fillAlarmNames(result.getRecords());
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    public List<AlarmRecord> getLatest5() {
        return getLatest5(null);
    }

    public List<AlarmRecord> getLatest5(Set<Long> allowedDeviceIds) {
        LambdaQueryWrapper<AlarmRecord> wrapper = new LambdaQueryWrapper<AlarmRecord>()
                .orderByDesc(AlarmRecord::getCreatedAt)
                .last("LIMIT 5");
        if (allowedDeviceIds != null) {
            if (allowedDeviceIds.isEmpty()) wrapper.eq(AlarmRecord::getDeviceId, -1L);
            else wrapper.in(AlarmRecord::getDeviceId, allowedDeviceIds);
        }
        List<AlarmRecord> list = alarmRecordMapper.selectList(
                wrapper);
        fillAlarmNames(list);
        return list;
    }

    private void fillAlarmNames(List<AlarmRecord> records) {
        if (records == null || records.isEmpty()) return;

        // Collect unique device IDs and factor codes
        List<Long> deviceIds = records.stream()
                .map(AlarmRecord::getDeviceId)
                .filter(id -> id != null)
                .distinct()
                .collect(java.util.stream.Collectors.toList());
        List<String> factorCodes = records.stream()
                .map(AlarmRecord::getFactorCode)
                .filter(code -> code != null)
                .distinct()
                .collect(java.util.stream.Collectors.toList());

        // Batch query devices
        Map<Long, String> deviceNameMap = new HashMap<>();
        if (!deviceIds.isEmpty()) {
            deviceMapper.selectBatchIds(deviceIds).forEach(
                    d -> deviceNameMap.put(d.getId(), d.getName()));
        }

        // Batch query factors
        Map<String, String> factorNameMap = new HashMap<>();
        if (!factorCodes.isEmpty()) {
            factorMapper.selectList(
                    new LambdaQueryWrapper<Factor>().in(Factor::getCode, factorCodes))
                    .forEach(f -> factorNameMap.put(f.getCode(), f.getName()));
        }

        // Fill names
        for (AlarmRecord record : records) {
            if (record.getDeviceId() != null) {
                record.setDeviceName(deviceNameMap.get(record.getDeviceId()));
            }
            if (record.getFactorCode() != null) {
                record.setFactorName(factorNameMap.get(record.getFactorCode()));
            }
        }
    }

    public void handle(Long alarmId, Long handlerId, String remark) {
        AlarmRecord alarm = alarmRecordMapper.selectById(alarmId);
        if (alarm == null) throw new RuntimeException("报警记录不存在");
        alarm.setStatus("handled");
        alarm.setHandlerId(handlerId);
        alarm.setHandleTime(LocalDateTime.now());
        alarm.setHandleRemark(remark);
        alarmRecordMapper.updateById(alarm);
    }

    public AlarmRecord getById(Long alarmId) {
        return alarmRecordMapper.selectById(alarmId);
    }

    public void resolve(Long alarmId) {
        AlarmRecord alarm = alarmRecordMapper.selectById(alarmId);
        if (alarm == null) throw new RuntimeException("报警记录不存在");
        alarm.setStatus("resolved");
        alarmRecordMapper.updateById(alarm);
    }

    public void delete(Long alarmId) {
        AlarmRecord alarm = alarmRecordMapper.selectById(alarmId);
        if (alarm == null) throw new RuntimeException("报警记录不存在");
        alarmRecordMapper.deleteById(alarmId);
    }

    public long countActive() {
        return countActive(null);
    }

    public long countActive(Set<Long> allowedDeviceIds) {
        LambdaQueryWrapper<AlarmRecord> wrapper = new LambdaQueryWrapper<AlarmRecord>()
                .eq(AlarmRecord::getStatus, "active");
        if (allowedDeviceIds != null) {
            if (allowedDeviceIds.isEmpty()) wrapper.eq(AlarmRecord::getDeviceId, -1L);
            else wrapper.in(AlarmRecord::getDeviceId, allowedDeviceIds);
        }
        return alarmRecordMapper.selectCount(
                wrapper);
    }

    // Alarm Rule CRUD
    public PageResult<AlarmRule> listRules(int page, int size) {
        Page<AlarmRule> result = alarmRuleMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<AlarmRule>().orderByDesc(AlarmRule::getCreatedAt));
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    public AlarmRule getRuleById(Long id) {
        return alarmRuleMapper.selectById(id);
    }

    public void createRule(AlarmRule rule) {
        normalizeRule(rule);
        alarmRuleMapper.insert(rule);
    }

    public void updateRule(AlarmRule rule) {
        normalizeRule(rule);
        alarmRuleMapper.updateById(rule);
        customRuleStates.keySet().removeIf(key -> Objects.equals(key.ruleId(), rule.getId()));
    }

    public void deleteRule(Long id) {
        alarmRuleMapper.deleteById(id);
        customRuleStates.keySet().removeIf(key -> Objects.equals(key.ruleId(), id));
    }

    private void normalizeRule(AlarmRule rule) {
        if (rule == null) throw new IllegalArgumentException("报警规则不能为空");
        if (rule.getDataType() == null || rule.getDataType().isBlank()) rule.setDataType("*");
        if (rule.getStatType() == null || rule.getStatType().isBlank()) rule.setStatType("*");
        if (rule.getDuration() == null) rule.setDuration(60);
        if (rule.getDuration() < 0) throw new IllegalArgumentException("持续时间不能小于0秒");
    }

    public Map<String, Object> getStats() {
        return getStats(null);
    }

    public Map<String, Object> getStats(Set<Long> allowedDeviceIds) {
        Map<String, Object> stats = new HashMap<>();
        stats.put("active", countActive(allowedDeviceIds));
        LambdaQueryWrapper<AlarmRecord> wrapper = new LambdaQueryWrapper<>();
        if (allowedDeviceIds != null) {
            if (allowedDeviceIds.isEmpty()) wrapper.eq(AlarmRecord::getDeviceId, -1L);
            else wrapper.in(AlarmRecord::getDeviceId, allowedDeviceIds);
        }
        stats.put("total", alarmRecordMapper.selectCount(wrapper));
        return stats;
    }
}
