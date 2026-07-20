package com.zhongli.yunwei.service;

import com.zhongli.yunwei.dto.ParameterChangeRequest;
import com.zhongli.yunwei.dto.ParameterReviewRequest;
import com.zhongli.yunwei.dto.WasteLiquidRequest;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.ParameterChangeLog;
import com.zhongli.yunwei.entity.QcRecord;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.entity.StationAccessLog;
import com.zhongli.yunwei.entity.WasteLiquidInventory;
import com.zhongli.yunwei.entity.WasteLiquidLog;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import com.zhongli.yunwei.mapper.ParameterChangeLogMapper;
import com.zhongli.yunwei.mapper.QcRecordMapper;
import com.zhongli.yunwei.mapper.StationAccessLogMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import com.zhongli.yunwei.mapper.WasteLiquidInventoryMapper;
import com.zhongli.yunwei.mapper.WasteLiquidLogMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LedgerServiceTest {
    @Mock private StationAccessLogMapper accessMapper;
    @Mock private ParameterChangeLogMapper parameterMapper;
    @Mock private WasteLiquidLogMapper wasteMapper;
    @Mock private WasteLiquidInventoryMapper inventoryMapper;
    @Mock private StationMapper stationMapper;
    @Mock private DeviceMapper deviceMapper;
    @Mock private FactorMapper factorMapper;
    @Mock private SysUserMapper userMapper;
    @Mock private QcRecordMapper qcRecordMapper;

    @InjectMocks private LedgerService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(stationMapper.selectBatchIds(any())).thenReturn(List.of());
        when(deviceMapper.selectBatchIds(any())).thenReturn(List.of());
        when(userMapper.selectBatchIds(any())).thenReturn(List.of());
    }

    @Test
    void wasteCollectionUpdatesLockedInventoryAndMatchingLedgerBalance() {
        Station station = station();
        WasteLiquidInventory inventory = inventory("2");
        when(stationMapper.selectById(1L)).thenReturn(station);
        when(inventoryMapper.selectForUpdate(1L, "分析废液", "L")).thenReturn(inventory);

        WasteLiquidLog saved = service.recordWaste(wasteRequest("collect", "3"), 8L);

        assertEquals(new BigDecimal("5"), inventory.getQuantity());
        assertEquals(new BigDecimal("3"), saved.getQuantity());
        assertEquals(new BigDecimal("5"), saved.getBalanceAfter());
        verify(inventoryMapper).updateById(inventory);
        verify(wasteMapper).insert(saved);
    }

    @Test
    void wasteTransferCannotExceedStoredQuantity() {
        when(stationMapper.selectById(1L)).thenReturn(station());
        when(inventoryMapper.selectForUpdate(1L, "分析废液", "L")).thenReturn(inventory("2"));
        WasteLiquidRequest request = wasteRequest("transfer", "3");
        request.setDestination("有资质处置单位");
        request.setReceiver("接收人");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.recordWaste(request, 8L));

        assertEquals("废液结存不足，当前结存 2 L", error.getMessage());
        verify(inventoryMapper, never()).updateById(any());
        verify(wasteMapper, never()).insert(any());
    }

    @Test
    void parameterChangeStartsAsPendingApprovalWithoutApplicationOrQc() {
        Device device = device();
        when(deviceMapper.selectById(2L)).thenReturn(device);
        ParameterChangeRequest request = parameterRequest();

        ParameterChangeLog log = service.changeParameter(request, 8L);

        assertEquals("pending", log.getApprovalStatus());
        assertEquals("pending", log.getVerificationResult());
        assertEquals(null, log.getAppliedAt());
        assertEquals(null, log.getQcRecordId());
        assertEquals(1L, log.getStationId());
        verify(parameterMapper).insert(log);
    }

    @Test
    void requestCannotAttachQcBeforeApprovalAndApplication() {
        Device device = device();
        when(deviceMapper.selectById(2L)).thenReturn(device);
        ParameterChangeRequest request = parameterRequest();
        request.setQcRecordId(7L);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.changeParameter(request, 8L));

        assertEquals("参数变更申请审批并实施后才能关联质控记录", error.getMessage());
        verify(parameterMapper, never()).insert(any());
    }

    @Test
    void supervisorApprovalRecordsReviewerAndDecision() {
        ParameterChangeLog log = pendingParameter(8L);
        when(parameterMapper.selectById(5L)).thenReturn(log);
        ParameterReviewRequest request = new ParameterReviewRequest();
        request.setAction("approved");
        request.setRemark("同意实施");

        ParameterChangeLog reviewed = service.reviewParameter(5L, request, 9L);

        assertEquals("approved", reviewed.getApprovalStatus());
        assertEquals(9L, reviewed.getReviewerId());
        assertEquals("同意实施", reviewed.getReviewRemark());
        verify(parameterMapper).updateById(log);
    }

    @Test
    void rejectionRequiresReason() {
        ParameterChangeLog log = pendingParameter(8L);
        when(parameterMapper.selectById(5L)).thenReturn(log);
        ParameterReviewRequest request = new ParameterReviewRequest();
        request.setAction("rejected");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.reviewParameter(5L, request, 9L));

        assertEquals("驳回参数变更申请必须填写原因", error.getMessage());
        verify(parameterMapper, never()).updateById(any());
    }

    @Test
    void onlyApplicantOrSupervisorCanConfirmApplication() {
        ParameterChangeLog log = pendingParameter(8L);
        log.setApprovalStatus("approved");
        when(parameterMapper.selectById(5L)).thenReturn(log);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.applyParameter(5L, 7L, "user"));

        assertEquals("只能由申请人或运维主管确认参数变更实施", error.getMessage());
        verify(parameterMapper, never()).updateById(any());
    }

    @Test
    void qcVerificationMustFollowActualApplication() {
        ParameterChangeLog log = pendingParameter(8L);
        log.setApprovalStatus("approved");
        log.setAppliedAt(LocalDateTime.of(2026, 7, 1, 10, 0));
        QcRecord qc = new QcRecord();
        qc.setId(7L);
        qc.setDeviceId(2L);
        qc.setPerformedAt(LocalDateTime.of(2026, 7, 1, 9, 0));
        qc.setResult("pass");
        when(parameterMapper.selectById(5L)).thenReturn(log);
        when(qcRecordMapper.selectById(7L)).thenReturn(qc);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.verifyParameter(5L, 7L));

        assertEquals("验证质控时间不能早于参数实际实施时间", error.getMessage());
        verify(parameterMapper, never()).updateById(any());
    }

    @Test
    void validPostApplicationQcClosesVerification() {
        ParameterChangeLog log = pendingParameter(8L);
        log.setApprovalStatus("approved");
        log.setAppliedAt(LocalDateTime.of(2026, 7, 1, 10, 0));
        QcRecord qc = new QcRecord();
        qc.setId(7L);
        qc.setDeviceId(2L);
        qc.setPerformedAt(LocalDateTime.of(2026, 7, 1, 11, 0));
        qc.setResult("pass");
        when(parameterMapper.selectById(5L)).thenReturn(log);
        when(qcRecordMapper.selectById(7L)).thenReturn(qc);

        ParameterChangeLog verified = service.verifyParameter(5L, 7L);

        assertEquals(7L, verified.getQcRecordId());
        assertEquals("pass", verified.getVerificationResult());
        verify(parameterMapper).updateById(log);
    }

    @Test
    void nonOwnerCannotCheckoutAccessLog() {
        StationAccessLog log = new StationAccessLog();
        log.setId(5L);
        log.setOperatorId(8L);
        log.setEntryAt(LocalDateTime.now().minusHours(1));
        when(accessMapper.selectById(5L)).thenReturn(log);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.checkout(5L, null, 9L, "user"));

        assertEquals("只能签退本人登记的进站记录", error.getMessage());
        verify(accessMapper, never()).updateById(any());
    }

    @Test
    void ownerCheckoutPersistsExitAfterEntry() {
        StationAccessLog log = new StationAccessLog();
        log.setId(5L);
        log.setStationId(1L);
        log.setOperatorId(8L);
        log.setEntryAt(LocalDateTime.now().minusHours(1));
        when(accessMapper.selectById(5L)).thenReturn(log);

        StationAccessLog checkedOut = service.checkout(5L, null, 8L, "user");

        verify(accessMapper).updateById(log);
        assertEquals("closed", checkedOut.getAccessStatus());
    }

    @Test
    void wasteCapacityCannotBeSetBelowCurrentBalance() {
        WasteLiquidInventory inventory = inventory("5");
        when(inventoryMapper.selectById(3L)).thenReturn(inventory);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.setWasteCapacity(3L, new BigDecimal("4")));

        assertEquals("暂存容量不能小于当前结存", error.getMessage());
        verify(inventoryMapper, never()).updateById(any());
    }

    private WasteLiquidRequest wasteRequest(String action, String quantity) {
        WasteLiquidRequest request = new WasteLiquidRequest();
        request.setStationId(1L);
        request.setAction(action);
        request.setWasteType("分析废液");
        request.setQuantity(new BigDecimal(quantity));
        request.setUnit("L");
        request.setContainerNo("W-01");
        return request;
    }

    private ParameterChangeRequest parameterRequest() {
        ParameterChangeRequest request = new ParameterChangeRequest();
        request.setDeviceId(2L);
        request.setParameterName("测量量程");
        request.setBeforeValue("0-1");
        request.setAfterValue("0-2");
        request.setReason("水质浓度范围变化");
        return request;
    }

    private WasteLiquidInventory inventory(String quantity) {
        WasteLiquidInventory inventory = new WasteLiquidInventory();
        inventory.setId(3L);
        inventory.setStationId(1L);
        inventory.setWasteType("分析废液");
        inventory.setUnit("L");
        inventory.setQuantity(new BigDecimal(quantity));
        return inventory;
    }

    private Station station() {
        Station station = new Station();
        station.setId(1L);
        return station;
    }

    private Device device() {
        Device device = new Device();
        device.setId(2L);
        device.setStationId(1L);
        return device;
    }

    private ParameterChangeLog pendingParameter(Long operatorId) {
        ParameterChangeLog log = new ParameterChangeLog();
        log.setId(5L);
        log.setStationId(1L);
        log.setDeviceId(2L);
        log.setOperatorId(operatorId);
        log.setApprovalStatus("pending");
        log.setVerificationResult("pending");
        return log;
    }
}
