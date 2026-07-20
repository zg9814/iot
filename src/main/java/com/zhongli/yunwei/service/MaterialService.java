package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.dto.MaterialTransactionRequest;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.MaterialItem;
import com.zhongli.yunwei.entity.MaterialTransaction;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.entity.SysUser;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.MaterialItemMapper;
import com.zhongli.yunwei.mapper.MaterialTransactionMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class MaterialService {
    private static final Set<String> CATEGORIES = Set.of(
            "standard_gas", "reference_material", "reagent", "consumable", "spare_part");
    private static final Set<String> TRANSACTION_TYPES = Set.of("in", "out", "adjust");

    @Autowired
    private MaterialItemMapper itemMapper;
    @Autowired
    private MaterialTransactionMapper transactionMapper;
    @Autowired
    private StationMapper stationMapper;
    @Autowired
    private DeviceMapper deviceMapper;
    @Autowired
    private SysUserMapper userMapper;

    public PageResult<MaterialItem> list(String keyword, String category, String status,
                                         Long stationId, Long deviceId, boolean includeDisabled,
                                         int page, int size) {
        return list(keyword, category, status, stationId, deviceId, includeDisabled,
                null, null, page, size);
    }

    public PageResult<MaterialItem> list(String keyword, String category, String status,
                                         Long stationId, Long deviceId, boolean includeDisabled,
                                         Set<Long> allowedStationIds, Set<Long> allowedDeviceIds,
                                         int page, int size) {
        LambdaQueryWrapper<MaterialItem> wrapper = new LambdaQueryWrapper<>();
        if (!includeDisabled) wrapper.eq(MaterialItem::getEnabled, true);
        if (hasText(keyword)) {
            wrapper.and(w -> w.like(MaterialItem::getName, keyword)
                    .or().like(MaterialItem::getBatchNo, keyword)
                    .or().like(MaterialItem::getCertificateNo, keyword));
        }
        if (hasText(category)) wrapper.eq(MaterialItem::getCategory, category);
        if (stationId != null) wrapper.eq(MaterialItem::getStationId, stationId);
        if (deviceId != null) wrapper.eq(MaterialItem::getDeviceId, deviceId);
        applyScope(wrapper, allowedStationIds, allowedDeviceIds);

        List<MaterialItem> items = itemMapper.selectList(wrapper);
        fillDisplayFields(items);
        if (hasText(status)) {
            items.removeIf(item -> !status.equals(item.getStockStatus())
                    && !status.equals(item.getExpiryStatus()));
        }
        items.sort(Comparator
                .comparingInt(this::riskOrder)
                .thenComparing(MaterialItem::getExpiryDate,
                        Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(MaterialItem::getUpdatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())));

        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        int from = Math.min((safePage - 1) * safeSize, items.size());
        int to = Math.min(from + safeSize, items.size());
        return new PageResult<>((long) items.size(), new ArrayList<>(items.subList(from, to)));
    }

    public MaterialItem getById(Long id) {
        MaterialItem item = requireItem(id);
        fillDisplayFields(List.of(item));
        return item;
    }

    @Transactional
    public MaterialItem create(MaterialItem item, Long operatorId) {
        validateMaster(item);
        if (item.getStockQuantity() == null) item.setStockQuantity(BigDecimal.ZERO);
        if (item.getStockQuantity().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("初始库存不能为负数");
        }
        if (item.getMinStock() == null) item.setMinStock(BigDecimal.ZERO);
        if (item.getEnabled() == null) item.setEnabled(true);
        itemMapper.insert(item);
        if (item.getStockQuantity().compareTo(BigDecimal.ZERO) > 0) {
            insertTransaction(item.getId(), "initial", item.getStockQuantity(),
                    item.getStockQuantity(), "建档初始库存", null, operatorId, LocalDateTime.now());
        }
        return getById(item.getId());
    }

    @Transactional
    public MaterialItem update(Long id, MaterialItem input) {
        MaterialItem existing = requireItem(id);
        input.setId(id);
        validateMaster(input);
        input.setStockQuantity(existing.getStockQuantity());
        input.setEnabled(existing.getEnabled());
        input.setCreatedAt(existing.getCreatedAt());
        if (input.getMinStock() == null) input.setMinStock(BigDecimal.ZERO);
        itemMapper.updateById(input);
        return getById(id);
    }

    @Transactional
    public void disable(Long id) {
        MaterialItem item = requireItem(id);
        item.setEnabled(false);
        itemMapper.updateById(item);
    }

    @Transactional
    public MaterialTransaction transact(Long id, MaterialTransactionRequest request, Long operatorId) {
        if (request == null || !TRANSACTION_TYPES.contains(request.getType())) {
            throw new IllegalArgumentException("库存操作类型必须为入库、领用或盘点调整");
        }
        if (request.getQuantity() == null || request.getQuantity().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("数量不能为空且不能为负数");
        }
        MaterialItem item = itemMapper.selectByIdForUpdate(id);
        if (item == null) throw new IllegalArgumentException("物资不存在");
        if (!Boolean.TRUE.equals(item.getEnabled())) throw new IllegalArgumentException("物资已停用");

        BigDecimal current = zeroIfNull(item.getStockQuantity());
        BigDecimal delta;
        BigDecimal balance;
        switch (request.getType()) {
            case "in" -> {
                if (request.getQuantity().compareTo(BigDecimal.ZERO) == 0) {
                    throw new IllegalArgumentException("入库数量必须大于0");
                }
                delta = request.getQuantity();
                balance = current.add(delta);
            }
            case "out" -> {
                if (request.getQuantity().compareTo(BigDecimal.ZERO) == 0) {
                    throw new IllegalArgumentException("领用数量必须大于0");
                }
                delta = request.getQuantity().negate();
                balance = current.add(delta);
                if (balance.compareTo(BigDecimal.ZERO) < 0) {
                    throw new IllegalArgumentException("库存不足，当前可用 " + current.stripTrailingZeros().toPlainString()
                            + " " + item.getUnit());
                }
            }
            default -> {
                balance = request.getQuantity();
                delta = balance.subtract(current);
            }
        }

        item.setStockQuantity(balance);
        itemMapper.updateById(item);
        return insertTransaction(id, request.getType(), delta, balance, request.getReason(),
                request.getTaskId(), operatorId,
                request.getOccurredAt() == null ? LocalDateTime.now() : request.getOccurredAt());
    }

    public List<MaterialTransaction> transactions(Long materialId) {
        requireItem(materialId);
        List<MaterialTransaction> records = transactionMapper.selectList(
                new LambdaQueryWrapper<MaterialTransaction>()
                        .eq(MaterialTransaction::getMaterialId, materialId)
                        .orderByDesc(MaterialTransaction::getOccurredAt)
                        .orderByDesc(MaterialTransaction::getId));
        Set<Long> userIds = new HashSet<>();
        records.forEach(r -> { if (r.getOperatorId() != null) userIds.add(r.getOperatorId()); });
        if (!userIds.isEmpty()) {
            Map<Long, String> names = new HashMap<>();
            for (SysUser user : userMapper.selectBatchIds(userIds)) {
                names.put(user.getId(), user.getRealName());
            }
            records.forEach(r -> r.setOperatorName(names.get(r.getOperatorId())));
        }
        return records;
    }

    public Map<String, Long> summary() {
        return summary(null, null);
    }

    public Map<String, Long> summary(Set<Long> allowedStationIds, Set<Long> allowedDeviceIds) {
        LambdaQueryWrapper<MaterialItem> wrapper = new LambdaQueryWrapper<MaterialItem>()
                .eq(MaterialItem::getEnabled, true);
        applyScope(wrapper, allowedStationIds, allowedDeviceIds);
        List<MaterialItem> items = itemMapper.selectList(
                wrapper);
        fillDisplayFields(items);
        Map<String, Long> result = new HashMap<>();
        result.put("total", (long) items.size());
        result.put("outOfStock", items.stream().filter(i -> "out_of_stock".equals(i.getStockStatus())).count());
        result.put("lowStock", items.stream().filter(i -> "low_stock".equals(i.getStockStatus())).count());
        result.put("expired", items.stream().filter(i -> "expired".equals(i.getExpiryStatus())).count());
        result.put("expiring", items.stream().filter(i -> "expiring".equals(i.getExpiryStatus())).count());
        result.put("alerts", items.stream().filter(i -> riskOrder(i) < 2).count());
        return result;
    }

    private void applyScope(LambdaQueryWrapper<MaterialItem> wrapper,
                            Set<Long> stationIds, Set<Long> deviceIds) {
        if (stationIds == null && deviceIds == null) return;
        boolean noStations = stationIds == null || stationIds.isEmpty();
        boolean noDevices = deviceIds == null || deviceIds.isEmpty();
        if (noStations && noDevices) {
            wrapper.eq(MaterialItem::getId, -1L);
            return;
        }
        wrapper.and(scope -> {
            boolean added = false;
            if (!noStations) {
                scope.in(MaterialItem::getStationId, stationIds);
                added = true;
            }
            if (!noDevices) {
                if (added) scope.or();
                scope.in(MaterialItem::getDeviceId, deviceIds);
            }
        });
    }

    private MaterialTransaction insertTransaction(Long materialId, String type, BigDecimal quantity,
                                                   BigDecimal balance, String reason, Long taskId,
                                                   Long operatorId, LocalDateTime occurredAt) {
        MaterialTransaction record = new MaterialTransaction();
        record.setMaterialId(materialId);
        record.setType(type);
        record.setQuantity(quantity);
        record.setBalanceAfter(balance);
        record.setReason(reason);
        record.setTaskId(taskId);
        record.setOperatorId(operatorId);
        record.setOccurredAt(occurredAt);
        transactionMapper.insert(record);
        return record;
    }

    private void fillDisplayFields(List<MaterialItem> items) {
        LocalDate today = LocalDate.now();
        Set<Long> stationIds = new HashSet<>();
        Set<Long> deviceIds = new HashSet<>();
        for (MaterialItem item : items) {
            if (item.getStationId() != null) stationIds.add(item.getStationId());
            if (item.getDeviceId() != null) deviceIds.add(item.getDeviceId());
        }
        Map<Long, String> stations = new HashMap<>();
        for (Station station : stationIds.isEmpty() ? List.<Station>of() : stationMapper.selectBatchIds(stationIds)) {
            stations.put(station.getId(), station.getName());
        }
        Map<Long, String> devices = new HashMap<>();
        for (Device device : deviceIds.isEmpty() ? List.<Device>of() : deviceMapper.selectBatchIds(deviceIds)) {
            devices.put(device.getId(), device.getName());
        }
        for (MaterialItem item : items) {
            item.setStationName(stations.get(item.getStationId()));
            item.setDeviceName(devices.get(item.getDeviceId()));
            BigDecimal stock = zeroIfNull(item.getStockQuantity());
            BigDecimal minimum = zeroIfNull(item.getMinStock());
            item.setStockStatus(stock.compareTo(BigDecimal.ZERO) == 0 ? "out_of_stock"
                    : stock.compareTo(minimum) <= 0 ? "low_stock" : "normal");
            if (item.getExpiryDate() == null) {
                item.setExpiryStatus("no_expiry");
                item.setExpiryDays(null);
            } else {
                long days = ChronoUnit.DAYS.between(today, item.getExpiryDate());
                item.setExpiryDays(days);
                item.setExpiryStatus(days < 0 ? "expired" : days <= 30 ? "expiring" : "normal");
            }
        }
    }

    private int riskOrder(MaterialItem item) {
        if ("expired".equals(item.getExpiryStatus()) || "out_of_stock".equals(item.getStockStatus())) return 0;
        if ("expiring".equals(item.getExpiryStatus()) || "low_stock".equals(item.getStockStatus())) return 1;
        return 2;
    }

    private MaterialItem requireItem(Long id) {
        MaterialItem item = itemMapper.selectById(id);
        if (item == null) throw new IllegalArgumentException("物资不存在");
        return item;
    }

    private void validateMaster(MaterialItem item) {
        if (item == null || !hasText(item.getName())) throw new IllegalArgumentException("物资名称不能为空");
        if (!CATEGORIES.contains(item.getCategory())) throw new IllegalArgumentException("物资类别不正确");
        if (!hasText(item.getUnit())) throw new IllegalArgumentException("计量单位不能为空");
        if (item.getMinStock() != null && item.getMinStock().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("库存下限不能为负数");
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
