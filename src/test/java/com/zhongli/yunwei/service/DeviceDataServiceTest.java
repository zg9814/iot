package com.zhongli.yunwei.service;

import com.zhongli.yunwei.entity.DeviceData;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.mapper.DeviceDataMapper;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.DeviceFactorMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class DeviceDataServiceTest {
    @Mock
    private DeviceDataRtdMapper rtdMapper;
    @Mock
    private DeviceDataMapper dataMapper;
    @Mock
    private FactorMapper factorMapper;
    @Mock
    private DeviceFactorMapper deviceFactorMapper;
    @InjectMocks
    private DeviceDataService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        DeviceData packet = new DeviceData();
        packet.setId(10L);
        when(dataMapper.selectLatestByDeviceIdAndType(1L, "realtime")).thenReturn(packet);
        when(deviceFactorMapper.selectList(any())).thenReturn(List.of());
        Factor factor = new Factor();
        factor.setCode("a21026");
        factor.setName("二氧化硫");
        when(factorMapper.selectList(null)).thenReturn(List.of(factor));
    }

    @Test
    void realtimeDisplayUsesRtdInsteadOfAuxiliaryRawOrWorkingConditionValue() {
        LocalDateTime time = LocalDateTime.now();
        when(rtdMapper.selectByDataId(10L)).thenReturn(List.of(
                row("a21026", "Rtd", 12.1, time),
                row("a21026", "WcRtd", 22.2, time),
                row("a21026", "RawRtd", 3.3, time)));

        List<Map<String, Object>> result = service.getLatestDataByType(1L, "realtime");

        assertEquals(1, result.size());
        assertEquals(12.1, result.get(0).get("value"));
        assertEquals("二氧化硫", result.get(0).get("factorName"));
    }

    @Test
    void trendContainsOnlyPrimaryStatisticValues() {
        LocalDateTime time = LocalDateTime.now();
        when(rtdMapper.selectList(any())).thenReturn(List.of(
                row("a21026", "Rtd", 12.1, time),
                row("a21026", "WcRtd", 22.2, time),
                row("a21026", "RawRtd", 3.3, time)));

        List<Map<String, Object>> result = service.getTrendData(1L, "a21026", "realtime", 24);

        assertEquals(1, result.size());
        assertEquals(12.1, result.get(0).get("value"));
    }

    private DeviceDataRtd row(String code, String statType, double value, LocalDateTime time) {
        DeviceDataRtd row = new DeviceDataRtd();
        row.setDeviceId(1L);
        row.setFactorCode(code);
        row.setFactorValue(value);
        row.setFactorFlag("N");
        row.setDataType("realtime");
        row.setStatType(statType);
        row.setDataTime(time);
        return row;
    }
}
