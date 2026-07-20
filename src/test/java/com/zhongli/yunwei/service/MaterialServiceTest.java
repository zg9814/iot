package com.zhongli.yunwei.service;

import com.zhongli.yunwei.dto.MaterialTransactionRequest;
import com.zhongli.yunwei.entity.MaterialItem;
import com.zhongli.yunwei.entity.MaterialTransaction;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.MaterialItemMapper;
import com.zhongli.yunwei.mapper.MaterialTransactionMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MaterialServiceTest {
    @Mock private MaterialItemMapper itemMapper;
    @Mock private MaterialTransactionMapper transactionMapper;
    @Mock private StationMapper stationMapper;
    @Mock private DeviceMapper deviceMapper;
    @Mock private SysUserMapper userMapper;

    @InjectMocks
    private MaterialService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    void outboundTransactionUpdatesBalanceAndStoresSignedQuantity() {
        MaterialItem item = item("10", "2", null);
        when(itemMapper.selectByIdForUpdate(1L)).thenReturn(item);
        MaterialTransactionRequest request = request("out", "3");

        service.transact(1L, request, 8L);

        assertEquals(new BigDecimal("7"), item.getStockQuantity());
        ArgumentCaptor<MaterialTransaction> captor = ArgumentCaptor.forClass(MaterialTransaction.class);
        verify(transactionMapper).insert(captor.capture());
        assertEquals(new BigDecimal("-3"), captor.getValue().getQuantity());
        assertEquals(new BigDecimal("7"), captor.getValue().getBalanceAfter());
        assertEquals(8L, captor.getValue().getOperatorId());
    }

    @Test
    void outboundTransactionRejectsInsufficientStock() {
        MaterialItem item = item("2", "1", null);
        when(itemMapper.selectByIdForUpdate(1L)).thenReturn(item);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.transact(1L, request("out", "3"), 8L));

        assertEquals("库存不足，当前可用 2 瓶", error.getMessage());
        verify(itemMapper, never()).updateById(any());
        verify(transactionMapper, never()).insert(any());
    }

    @Test
    void stocktakeUsesEnteredQuantityAsNewBalance() {
        MaterialItem item = item("10", "2", null);
        when(itemMapper.selectByIdForUpdate(1L)).thenReturn(item);

        service.transact(1L, request("adjust", "8.5"), 8L);

        assertEquals(new BigDecimal("8.5"), item.getStockQuantity());
        ArgumentCaptor<MaterialTransaction> captor = ArgumentCaptor.forClass(MaterialTransaction.class);
        verify(transactionMapper).insert(captor.capture());
        assertEquals(new BigDecimal("-1.5"), captor.getValue().getQuantity());
        assertEquals(new BigDecimal("8.5"), captor.getValue().getBalanceAfter());
    }

    @Test
    void summarySeparatesStockAndExpiryRisks() {
        MaterialItem expired = item("0", "2", LocalDate.now().minusDays(1));
        MaterialItem expiring = item("1", "2", LocalDate.now().plusDays(10));
        MaterialItem normal = item("5", "2", null);
        when(itemMapper.selectList(any())).thenReturn(List.of(expired, expiring, normal));

        Map<String, Long> summary = service.summary();

        assertEquals(3L, summary.get("total"));
        assertEquals(1L, summary.get("outOfStock"));
        assertEquals(1L, summary.get("lowStock"));
        assertEquals(1L, summary.get("expired"));
        assertEquals(1L, summary.get("expiring"));
        assertEquals(2L, summary.get("alerts"));
    }

    private MaterialItem item(String stock, String minimum, LocalDate expiry) {
        MaterialItem item = new MaterialItem();
        item.setId(1L);
        item.setName("标准物质");
        item.setCategory("reference_material");
        item.setUnit("瓶");
        item.setEnabled(true);
        item.setStockQuantity(new BigDecimal(stock));
        item.setMinStock(new BigDecimal(minimum));
        item.setExpiryDate(expiry);
        return item;
    }

    private MaterialTransactionRequest request(String type, String quantity) {
        MaterialTransactionRequest request = new MaterialTransactionRequest();
        request.setType(type);
        request.setQuantity(new BigDecimal(quantity));
        return request;
    }
}
