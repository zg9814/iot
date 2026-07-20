package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhongli.yunwei.dto.DataValidityReviewRequest;
import com.zhongli.yunwei.entity.DataValidityReview;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.entity.QcRecord;
import com.zhongli.yunwei.entity.SysUser;
import com.zhongli.yunwei.mapper.DataValidityReviewMapper;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.QcRecordMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class DataValidityReviewService {
    private static final Set<String> INVALID_REASON_CODES = Set.of(
            "maintenance", "calibration", "fault", "warmup", "drift_exceeded",
            "power_failure", "sample_failure", "qc_failed", "other");
    private static final Map<String, Double> AIR_ZERO_CORRECTIONS = Map.of(
            "a21026", 0.003,
            "a21004", 0.002,
            "a21005", 0.3,
            "a21007", 0.002,
            "a05024", 0.002);

    @Autowired private DeviceDataRtdMapper rtdMapper;
    @Autowired private DataValidityReviewMapper reviewMapper;
    @Autowired private DeviceMapper deviceMapper;
    @Autowired private QcRecordMapper qcRecordMapper;
    @Autowired private SysUserMapper userMapper;
    @Autowired private AirQualityAggregationService airAggregationService;

    @Transactional
    public DeviceDataRtd review(Long rtdId, DataValidityReviewRequest request, Long reviewerId) {
        DeviceDataRtd row = rtdMapper.selectById(rtdId);
        if (row == null) throw new IllegalArgumentException("监测数据不存在");
        String decision = request == null ? null : request.getDecision();
        if (!"valid".equals(decision) && !"invalid".equals(decision) && !"corrected".equals(decision)) {
            throw new IllegalArgumentException("审核结论必须为有效、无效或规范修正");
        }
        Device device = deviceMapper.selectById(row.getDeviceId());
        if (device == null) throw new IllegalArgumentException("数据关联设备不存在");

        Double reviewedValue = null;
        String reasonCode = trim(request.getReasonCode());
        String reason = trim(request.getReason());
        Long qcRecordId = null;
        if ("valid".equals(decision)) {
            requireNormalOriginal(row, "设备标志异常的数据不能直接确认为有效");
            if (AIR_ZERO_CORRECTIONS.containsKey(row.getFactorCode()) && row.getFactorValue() <= 0) {
                throw new IllegalArgumentException("气态污染物零值或负值应判无效，或关联零点质控后按规范修正");
            }
            reasonCode = null;
        } else if ("invalid".equals(decision)) {
            if (reasonCode == null || !INVALID_REASON_CODES.contains(reasonCode)) {
                throw new IllegalArgumentException("请选择无效数据原因类别");
            }
            if (!hasText(reason)) throw new IllegalArgumentException("判定无效必须填写具体原因");
        } else {
            reviewedValue = validateAirZeroCorrection(device, row, request.getQcRecordId());
            reasonCode = "controlled_zero_correction";
            reason = hasText(reason) ? reason : "零值或负值且零点漂移在控制限内，按HJ 818-2018修正";
            qcRecordId = request.getQcRecordId();
        }

        DataValidityReview log = snapshot(row);
        log.setPreviousReviewStatus(normalizeReviewStatus(row.getReviewStatus()));
        log.setReviewStatus(decision);
        log.setReviewedValue(reviewedValue);
        log.setReasonCode(reasonCode);
        log.setReason(reason);
        log.setQcRecordId(qcRecordId);
        log.setReviewerId(reviewerId);

        row.setReviewStatus(decision);
        row.setReviewedValue(reviewedValue);
        row.setReviewReasonCode(reasonCode);
        row.setReviewReason(reason);
        row.setReviewQcRecordId(qcRecordId);
        row.setReviewedBy(reviewerId);
        row.setReviewedAt(LocalDateTime.now());
        rtdMapper.updateById(row);
        reviewMapper.insert(log);

        airAggregationService.rebuildAfterDataReview(device, row);
        return row;
    }

    public List<DataValidityReview> reviews(Long rtdId) {
        if (rtdMapper.selectById(rtdId) == null) throw new IllegalArgumentException("监测数据不存在");
        List<DataValidityReview> rows = reviewMapper.selectList(
                new LambdaQueryWrapper<DataValidityReview>()
                        .eq(DataValidityReview::getRtdId, rtdId)
                        .orderByDesc(DataValidityReview::getCreatedAt)
                        .orderByDesc(DataValidityReview::getId));
        Map<Long, String> names = new HashMap<>();
        Set<Long> ids = rows.stream().map(DataValidityReview::getReviewerId)
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        if (!ids.isEmpty()) {
            for (SysUser user : userMapper.selectBatchIds(ids)) {
                names.put(user.getId(), user.getRealName());
            }
        }
        rows.forEach(row -> row.setReviewerName(names.get(row.getReviewerId())));
        return rows;
    }

    private Double validateAirZeroCorrection(Device device, DeviceDataRtd row, Long qcRecordId) {
        if (!isAmbientAir(device)) throw new IllegalArgumentException("规范零值修正仅适用于环境空气气态污染物");
        Double correction = AIR_ZERO_CORRECTIONS.get(row.getFactorCode());
        if (correction == null) throw new IllegalArgumentException("该监测因子没有HJ 818零值修正规则");
        requireNormalOriginal(row, "仅正常运行且原值为零或负值的数据可按规范修正");
        if (row.getFactorValue() > 0) throw new IllegalArgumentException("仅零值或负值可按规范修正");
        if (Set.of("rolling_8h", "daily_eval").contains(row.getDataType())) {
            throw new IllegalArgumentException("派生评价数据不能直接修正，应审核其源数据");
        }
        if (qcRecordId == null) throw new IllegalArgumentException("规范修正必须关联零点检查质控记录");
        QcRecord qc = qcRecordMapper.selectById(qcRecordId);
        if (qc == null) throw new IllegalArgumentException("质控记录不存在");
        if (!row.getDeviceId().equals(qc.getDeviceId())
                || !row.getFactorCode().equals(qc.getFactorCode())) {
            throw new IllegalArgumentException("零点检查记录不属于该设备和监测因子");
        }
        if (!"air_gas_zero".equals(qc.getPlanCode()) || !"pass".equals(qc.getResult())) {
            throw new IllegalArgumentException("关联质控记录必须是通过的气态分析仪零点检查");
        }
        if (qc.getPerformedAt() == null || row.getDataTime() == null
                || Duration.between(row.getDataTime(), qc.getPerformedAt()).abs().toHours() > 24) {
            throw new IllegalArgumentException("零点检查时间应在监测数据前后24小时内");
        }
        return correction;
    }

    private void requireNormalOriginal(DeviceDataRtd row, String message) {
        if (row.getFactorValue() == null || !Double.isFinite(row.getFactorValue())
                || !"N".equalsIgnoreCase(row.getFactorFlag() == null ? "" : row.getFactorFlag().trim())) {
            throw new IllegalArgumentException(message);
        }
    }

    private DataValidityReview snapshot(DeviceDataRtd row) {
        DataValidityReview log = new DataValidityReview();
        log.setRtdId(row.getId());
        log.setDataId(row.getDataId());
        log.setDeviceId(row.getDeviceId());
        log.setFactorCode(row.getFactorCode());
        log.setDataType(row.getDataType());
        log.setStatType(row.getStatType());
        log.setDataTime(row.getDataTime());
        log.setOriginalValue(row.getFactorValue());
        log.setOriginalFlag(row.getFactorFlag());
        return log;
    }

    private boolean isAmbientAir(Device device) {
        return "ambient_air".equalsIgnoreCase(device.getMonitoringMode())
                || (device.getStandardProfile() != null
                && device.getStandardProfile().toLowerCase().startsWith("ambient_air_"))
                || (device.getMonitoringMode() == null && "air".equalsIgnoreCase(device.getType()));
    }

    private String normalizeReviewStatus(String status) {
        return hasText(status) ? status : "unreviewed";
    }

    private String trim(String value) {
        return value == null ? null : value.trim();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
