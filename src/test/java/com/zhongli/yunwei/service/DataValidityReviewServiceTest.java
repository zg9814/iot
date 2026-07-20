package com.zhongli.yunwei.service;

import com.zhongli.yunwei.dto.DataValidityReviewRequest;
import com.zhongli.yunwei.entity.DataValidityReview;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.entity.QcRecord;
import com.zhongli.yunwei.mapper.DataValidityReviewMapper;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.QcRecordMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DataValidityReviewServiceTest {
    @Mock private DeviceDataRtdMapper rtdMapper;
    @Mock private DataValidityReviewMapper reviewMapper;
    @Mock private DeviceMapper deviceMapper;
    @Mock private QcRecordMapper qcRecordMapper;
    @Mock private SysUserMapper userMapper;
    @Mock private AirQualityAggregationService airAggregationService;
    @InjectMocks private DataValidityReviewService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    void invalidDecisionKeepsOriginalAndCreatesAppendOnlySnapshot() {
        DeviceDataRtd row = row(0.12, "N", "a21026");
        when(rtdMapper.selectById(10L)).thenReturn(row);
        when(deviceMapper.selectById(2L)).thenReturn(airDevice());
        DataValidityReviewRequest request = request("invalid");
        request.setReasonCode("maintenance");
        request.setReason("仪器维护期间数据");

        DeviceDataRtd reviewed = service.review(10L, request, 8L);

        assertEquals(0.12, reviewed.getFactorValue());
        assertEquals("invalid", reviewed.getReviewStatus());
        assertFalse(reviewed.isEffectiveValid());
        ArgumentCaptor<DataValidityReview> captor = ArgumentCaptor.forClass(DataValidityReview.class);
        verify(reviewMapper).insert(captor.capture());
        assertEquals(0.12, captor.getValue().getOriginalValue());
        assertEquals("unreviewed", captor.getValue().getPreviousReviewStatus());
        verify(rtdMapper).updateById(row);
        verify(airAggregationService).rebuildAfterDataReview(any(), any());
    }

    @Test
    void abnormalDeviceFlagCannotBeConfirmedValid() {
        DeviceDataRtd row = row(0.12, "D", "a21026");
        when(rtdMapper.selectById(10L)).thenReturn(row);
        when(deviceMapper.selectById(2L)).thenReturn(airDevice());

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.review(10L, request("valid"), 8L));

        assertEquals("设备标志异常的数据不能直接确认为有效", error.getMessage());
        verify(rtdMapper, never()).updateById(any());
        verify(reviewMapper, never()).insert(any());
    }

    @Test
    void controlledAirZeroUsesStandardCorrectionAndPreservesNegativeOriginal() {
        DeviceDataRtd row = row(-0.001, "N", "a21026");
        QcRecord qc = zeroQc("a21026", "pass");
        when(rtdMapper.selectById(10L)).thenReturn(row);
        when(deviceMapper.selectById(2L)).thenReturn(airDevice());
        when(qcRecordMapper.selectById(7L)).thenReturn(qc);
        DataValidityReviewRequest request = request("corrected");
        request.setQcRecordId(7L);

        DeviceDataRtd reviewed = service.review(10L, request, 8L);

        assertEquals(-0.001, reviewed.getFactorValue());
        assertEquals(0.003, reviewed.getReviewedValue());
        assertEquals(0.003, reviewed.effectiveValue());
        assertTrue(reviewed.isEffectiveValid());
        assertEquals("controlled_zero_correction", reviewed.getReviewReasonCode());
    }

    @Test
    void zeroCorrectionRejectsFailedQcEvidence() {
        DeviceDataRtd row = row(0.0, "N", "a21004");
        when(rtdMapper.selectById(10L)).thenReturn(row);
        when(deviceMapper.selectById(2L)).thenReturn(airDevice());
        when(qcRecordMapper.selectById(7L)).thenReturn(zeroQc("a21004", "fail"));
        DataValidityReviewRequest request = request("corrected");
        request.setQcRecordId(7L);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.review(10L, request, 8L));

        assertEquals("关联质控记录必须是通过的气态分析仪零点检查", error.getMessage());
        verify(rtdMapper, never()).updateById(any());
    }

    @Test
    void invalidDecisionRequiresSpecificReason() {
        DeviceDataRtd row = row(1.2, "N", "w21003");
        when(rtdMapper.selectById(10L)).thenReturn(row);
        when(deviceMapper.selectById(2L)).thenReturn(waterDevice());

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.review(10L, request("invalid"), 8L));

        assertEquals("请选择无效数据原因类别", error.getMessage());
        verify(reviewMapper, never()).insert(any());
    }

    private DataValidityReviewRequest request(String decision) {
        DataValidityReviewRequest request = new DataValidityReviewRequest();
        request.setDecision(decision);
        return request;
    }

    private DeviceDataRtd row(double value, String flag, String code) {
        DeviceDataRtd row = new DeviceDataRtd();
        row.setId(10L);
        row.setDataId(20L);
        row.setDeviceId(2L);
        row.setFactorCode(code);
        row.setFactorValue(value);
        row.setFactorFlag(flag);
        row.setDataType("hourly");
        row.setStatType("Avg");
        row.setDataTime(LocalDateTime.of(2026, 7, 17, 8, 0));
        return row;
    }

    private QcRecord zeroQc(String factorCode, String result) {
        QcRecord qc = new QcRecord();
        qc.setId(7L);
        qc.setDeviceId(2L);
        qc.setFactorCode(factorCode);
        qc.setPlanCode("air_gas_zero");
        qc.setResult(result);
        qc.setPerformedAt(LocalDateTime.of(2026, 7, 17, 9, 0));
        return qc;
    }

    private Device airDevice() {
        Device device = new Device();
        device.setId(2L);
        device.setMonitoringMode("ambient_air");
        return device;
    }

    private Device waterDevice() {
        Device device = new Device();
        device.setId(2L);
        device.setMonitoringMode("surface_water");
        return device;
    }
}
