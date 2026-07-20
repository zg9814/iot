package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.entity.DeviceData;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.entity.DeviceFactor;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.entity.SysUser;
import com.zhongli.yunwei.mapper.DeviceDataMapper;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.DeviceFactorMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class DeviceDataService {

    private static final long CONFIG_CACHE_TTL_MILLIS = 5 * 60 * 1000L;
    private final Object globalFactorCacheLock = new Object();
    private final Map<Long, TimedCache<Map<String, DeviceFactor>>> deviceFactorCache = new ConcurrentHashMap<>();
    private volatile TimedCache<Map<String, Factor>> globalFactorCache;

    @Autowired
    private DeviceDataRtdMapper rtdMapper;

    @Autowired
    private DeviceDataMapper dataMapper;

    @Autowired
    private FactorMapper factorMapper;

    @Autowired
    private DeviceFactorMapper deviceFactorMapper;
    @Autowired
    private SysUserMapper userMapper;

    private List<Map<String, Object>> buildLatestData(Long deviceId, List<DeviceDataRtd> latestRows) {
        return buildLatestData(latestRows, loadDeviceFactorMap(deviceId), loadGlobalFactorMap());
    }

    private List<Map<String, Object>> buildLatestData(List<DeviceDataRtd> latestRows,
                                                       Map<String, DeviceFactor> deviceFactorMap,
                                                       Map<String, Factor> globalFactorMap) {

        Map<String, DeviceDataRtd> latestByCode = new LinkedHashMap<>();
        for (DeviceDataRtd d : latestRows) {
            latestByCode.merge(d.getFactorCode(), d, this::preferDisplayStatistic);
        }

        // 4. 合并输出：设备因子配置优先，全局因子兜底
        List<Map<String, Object>> result = new ArrayList<>();
        Set<String> addedCodes = new HashSet<>();
        for (DeviceFactor df : deviceFactorMap.values()) {
            if (!Integer.valueOf(1).equals(df.getEnabled())) continue;
            DeviceDataRtd latest = latestByCode.get(df.getFactorCode());
            if (latest == null) continue;
            Factor global = globalFactorMap.get(df.getFactorCode());
            result.add(buildItem(df, global, latest, globalFactorMap));
            addedCodes.add(df.getFactorCode());
        }
        for (Map.Entry<String, DeviceDataRtd> entry : latestByCode.entrySet()) {
            if (addedCodes.contains(entry.getKey())) continue;
            DeviceDataRtd latest = entry.getValue();
            DeviceFactor df = deviceFactorMap.get(entry.getKey());
            Factor global = globalFactorMap.get(entry.getKey());
            result.add(buildItem(df, global, latest, globalFactorMap));
        }
        return result;
    }

    private DeviceDataRtd preferDisplayStatistic(DeviceDataRtd current, DeviceDataRtd candidate) {
        int currentPriority = displayStatisticPriority(current);
        int candidatePriority = displayStatisticPriority(candidate);
        if (candidatePriority != currentPriority) {
            return candidatePriority > currentPriority ? candidate : current;
        }
        if (current.getDataTime() == null) return candidate;
        if (candidate.getDataTime() == null) return current;
        return candidate.getDataTime().isAfter(current.getDataTime()) ? candidate : current;
    }

    private int displayStatisticPriority(DeviceDataRtd row) {
        String statType = row.getStatType();
        if (statType == null || statType.isBlank()) return 50;
        if ("realtime".equals(row.getDataType())) {
            return "Rtd".equalsIgnoreCase(statType) || "ZsRtd".equalsIgnoreCase(statType) ? 100 : 10;
        }
        return "Avg".equalsIgnoreCase(statType) || "ZsAvg".equalsIgnoreCase(statType) ? 100 : 10;
    }

    private Map<String, Factor> loadGlobalFactorMap() {
        TimedCache<Map<String, Factor>> cached = globalFactorCache;
        if (cached != null && cached.isValid()) return cached.value();

        synchronized (globalFactorCacheLock) {
            cached = globalFactorCache;
            if (cached != null && cached.isValid()) return cached.value();

            Map<String, Factor> globalFactorMap = new HashMap<>();
            for (Factor factor : factorMapper.selectList(null)) {
                globalFactorMap.put(factor.getCode(), factor);
            }
            Map<String, Factor> immutableMap = Map.copyOf(globalFactorMap);
            globalFactorCache = new TimedCache<>(immutableMap);
            return immutableMap;
        }
    }

    private Map<String, DeviceFactor> loadDeviceFactorMap(Long deviceId) {
        TimedCache<Map<String, DeviceFactor>> cached = deviceFactorCache.get(deviceId);
        if (cached != null && cached.isValid()) return cached.value();

        Map<String, DeviceFactor> factorMap = new HashMap<>();
        for (DeviceFactor factor : deviceFactorMapper.selectList(
                new LambdaQueryWrapper<DeviceFactor>().eq(DeviceFactor::getDeviceId, deviceId))) {
            factorMap.put(factor.getFactorCode(), factor);
        }
        Map<String, DeviceFactor> immutableMap = Map.copyOf(factorMap);
        deviceFactorCache.put(deviceId, new TimedCache<>(immutableMap));
        return immutableMap;
    }

    public void invalidateFactorCache() {
        globalFactorCache = null;
    }

    public void invalidateDeviceFactorCache(Long deviceId) {
        if (deviceId != null) deviceFactorCache.remove(deviceId);
    }

    private static final class TimedCache<T> {
        private final T value;
        private final long expiresAt;

        private TimedCache(T value) {
            this.value = value;
            this.expiresAt = System.currentTimeMillis() + CONFIG_CACHE_TTL_MILLIS;
        }

        private T value() {
            return value;
        }

        private boolean isValid() {
            return System.currentTimeMillis() < expiresAt;
        }
    }

    private Map<String, Object> buildItem(DeviceFactor df, Factor global, DeviceDataRtd latest,
                                          Map<String, Factor> globalFactorMap) {
        Map<String, Object> item = new HashMap<>();
        String code = latest.getFactorCode();
        item.put("factorCode", code);
        String name = global != null ? global.getName() : code;
        // N 后缀标态值：从预加载 map 中找基础因子
        if (global == null && code.endsWith("N")) {
            Factor base = globalFactorMap.get(code.substring(0, code.length() - 1));
            if (base != null) name = base.getName() + "(标态)";
        }
        item.put("factorName", name);
        item.put("unit", df != null && df.getUnit() != null ? df.getUnit() : (global != null ? global.getUnit() : ""));
        item.put("alarmUpper", df != null && df.getAlarmUpper() != null ? df.getAlarmUpper() : (global != null ? global.getAlarmUpper() : null));
        item.put("alarmLower", df != null && df.getAlarmLower() != null ? df.getAlarmLower() : (global != null ? global.getAlarmLower() : null));
        item.put("value", latest.isEffectiveValid() ? latest.effectiveValue() : null);
        item.put("originalValue", latest.getFactorValue());
        item.put("flag", latest.getFactorFlag());
        item.put("dataTime", latest.getDataTime());
        putReview(item, latest);
        return item;
    }

    public List<Map<String, Object>> getLatestData(Long deviceId) {
        DeviceData latest = dataMapper.selectLatestByDeviceId(deviceId);
        return latest == null ? Collections.emptyList()
                : buildLatestData(deviceId, rtdMapper.selectByDataId(latest.getId()));
    }

    public List<Map<String, Object>> getLatestDataByType(Long deviceId, String dataType) {
        DeviceData latest = dataMapper.selectLatestByDeviceIdAndType(deviceId, dataType);
        return latest == null ? Collections.emptyList()
                : buildLatestData(deviceId, rtdMapper.selectByDataId(latest.getId()));
    }

    public Map<Long, List<Map<String, Object>>> getLatestDataForDevices(List<Long> deviceIds) {
        if (deviceIds == null || deviceIds.isEmpty()) return Collections.emptyMap();

        List<DeviceData> latestPackets = dataMapper.selectLatestByDeviceIds(deviceIds);
        if (latestPackets.isEmpty()) return Collections.emptyMap();

        Map<Long, List<DeviceFactor>> factorsByDevice = deviceFactorMapper.selectList(
                        new LambdaQueryWrapper<DeviceFactor>().in(DeviceFactor::getDeviceId, deviceIds))
                .stream().collect(Collectors.groupingBy(DeviceFactor::getDeviceId));
        Map<Long, Map<String, DeviceFactor>> factorMapByDevice = new HashMap<>();
        for (Long deviceId : deviceIds) {
            Map<String, DeviceFactor> factorMap = new HashMap<>();
            for (DeviceFactor factor : factorsByDevice.getOrDefault(deviceId, Collections.emptyList())) {
                factorMap.put(factor.getFactorCode(), factor);
            }
            factorMapByDevice.put(deviceId, factorMap);
        }

        List<Long> dataIds = latestPackets.stream().map(DeviceData::getId).toList();
        Map<Long, List<DeviceDataRtd>> rowsByDevice = rtdMapper.selectByDataIds(dataIds).stream()
                .collect(Collectors.groupingBy(DeviceDataRtd::getDeviceId));
        Map<String, Factor> globalFactorMap = loadGlobalFactorMap();
        Map<Long, List<Map<String, Object>>> result = new HashMap<>();
        for (DeviceData packet : latestPackets) {
            result.put(packet.getDeviceId(), buildLatestData(
                    rowsByDevice.getOrDefault(packet.getDeviceId(), Collections.emptyList()),
                    factorMapByDevice.getOrDefault(packet.getDeviceId(), Collections.emptyMap()), globalFactorMap));
        }
        return result;
    }

    public List<Map<String, Object>> getTrendData(Long deviceId, String factorCode, String dataType, int hours) {
        LocalDateTime startTime = LocalDateTime.now().minusHours(hours);

        List<DeviceDataRtd> dataList = rtdMapper.selectList(
                new LambdaQueryWrapper<DeviceDataRtd>()
                        .eq(DeviceDataRtd::getDeviceId, deviceId)
                        .eq(DeviceDataRtd::getFactorCode, factorCode)
                        .eq(DeviceDataRtd::getDataType, dataType)
                        .ge(DeviceDataRtd::getDataTime, startTime)
                        .orderByAsc(DeviceDataRtd::getDataTime));

        return dataList.stream().filter(this::isPrimaryDisplayStatistic).map(d -> {
            Map<String, Object> item = new HashMap<>();
            item.put("time", d.getDataTime());
            item.put("value", d.isEffectiveValid() ? d.effectiveValue() : null);
            item.put("originalValue", d.getFactorValue());
            item.put("flag", d.getFactorFlag());
            putReview(item, d);
            return item;
        }).collect(Collectors.toList());
    }

    private boolean isPrimaryDisplayStatistic(DeviceDataRtd row) {
        String statType = row.getStatType();
        if (statType == null || statType.isBlank()) return true;
        if ("realtime".equals(row.getDataType())) {
            return "Rtd".equalsIgnoreCase(statType) || "ZsRtd".equalsIgnoreCase(statType);
        }
        return "Avg".equalsIgnoreCase(statType) || "ZsAvg".equalsIgnoreCase(statType);
    }

    public PageResult<Map<String, Object>> getHistoryData(Long deviceId, String factorCode,
            String dataType, String reviewStatus, LocalDateTime startTime,
            LocalDateTime endTime, int page, int size) {
        LambdaQueryWrapper<DeviceDataRtd> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(DeviceDataRtd::getDeviceId, deviceId);
        if (factorCode != null && !factorCode.isEmpty()) {
            wrapper.eq(DeviceDataRtd::getFactorCode, factorCode);
        }
        if (dataType != null && !dataType.isEmpty()) {
            wrapper.eq(DeviceDataRtd::getDataType, dataType);
        }
        if (reviewStatus != null && !reviewStatus.isEmpty()) {
            wrapper.eq(DeviceDataRtd::getReviewStatus, reviewStatus);
        }
        if (startTime != null) {
            wrapper.ge(DeviceDataRtd::getDataTime, startTime);
        }
        if (endTime != null) {
            wrapper.le(DeviceDataRtd::getDataTime, endTime);
        }
        wrapper.orderByDesc(DeviceDataRtd::getDataTime);

        Page<DeviceDataRtd> pageResult = rtdMapper.selectPage(new Page<>(page, size), wrapper);
        Set<Long> reviewerIds = pageResult.getRecords().stream()
                .map(DeviceDataRtd::getReviewedBy).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> reviewerNames = new HashMap<>();
        if (!reviewerIds.isEmpty()) {
            for (SysUser user : userMapper.selectBatchIds(reviewerIds)) {
                reviewerNames.put(user.getId(), user.getRealName());
            }
        }

        List<Map<String, Object>> records = pageResult.getRecords().stream().map(d -> {
            Map<String, Object> item = new HashMap<>();
            item.put("id", d.getId());
            item.put("factorCode", d.getFactorCode());
            item.put("value", d.isEffectiveValid() ? d.effectiveValue() : null);
            item.put("originalValue", d.getFactorValue());
            item.put("flag", d.getFactorFlag());
            item.put("dataType", d.getDataType());
            item.put("statType", d.getStatType());
            item.put("dataTime", d.getDataTime());
            item.put("sampleCount", d.getSampleCount());
            item.put("windowStart", d.getWindowStart());
            item.put("windowEnd", d.getWindowEnd());
            item.put("calculationBasis", d.getCalculationBasis());
            putReview(item, d);
            item.put("reviewerName", reviewerNames.get(d.getReviewedBy()));
            return item;
        }).collect(Collectors.toList());

        return new PageResult<>(pageResult.getTotal(), records);
    }

    private void putReview(Map<String, Object> item, DeviceDataRtd row) {
        item.put("reviewStatus", row.getReviewStatus() == null ? "unreviewed" : row.getReviewStatus());
        item.put("reviewedValue", row.getReviewedValue());
        item.put("reviewReasonCode", row.getReviewReasonCode());
        item.put("reviewReason", row.getReviewReason());
        item.put("reviewQcRecordId", row.getReviewQcRecordId());
        item.put("reviewedBy", row.getReviewedBy());
        item.put("reviewedAt", row.getReviewedAt());
    }
}
