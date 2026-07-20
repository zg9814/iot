package com.zhongli.yunwei.service;

import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceData;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.mapper.DeviceDataMapper;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.nio.charset.Charset;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HJ212ServiceTest {
    private static final Charset GBK = Charset.forName("GBK");

    @Mock
    private DeviceMapper deviceMapper;
    @Mock
    private DeviceDataMapper deviceDataMapper;
    @Mock
    private DeviceDataRtdMapper rtdMapper;
    @Mock
    private AlarmService alarmService;
    @Mock
    private WebSocketService webSocketService;
    @Mock
    private QcService qcService;
    @Mock
    private AirQualityAggregationService airQualityAggregationService;
    @InjectMocks
    private HJ212Service service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        Device device = new Device();
        device.setId(1L);
        device.setMn("a123");
        device.setName("水站设备");
        device.setStatus("online");
        when(deviceMapper.selectOne(any())).thenReturn(device);
        doAnswer(invocation -> {
            DeviceData data = invocation.getArgument(0);
            data.setId(100L);
            return 1;
        }).when(deviceDataMapper).insert(any(DeviceData.class));
    }

    @Test
    void parsesStandardNormalWorkingConditionRawAndConvertedValues() {
        String body = "ST=21;CN=2011;MN=a123;Flag=8;CP=&&DataTime=20260716120000;"
                + "a21026-Rtd=12.1,a21026-WcRtd=12.2,a21026-RawRtd=1.3,"
                + "a21026-ZsRtd=13.4,a21026-Flag=D&&";

        HJ212Service.ParsedMessage parsed = service.parseCP(body);

        assertEquals(LocalDateTime.of(2026, 7, 16, 12, 0), parsed.dataTime);
        assertEquals(4, parsed.factors.size());
        assertFactor(parsed.factors, "a21026", "Rtd", 12.1, "D");
        assertFactor(parsed.factors, "a21026", "WcRtd", 12.2, "D");
        assertFactor(parsed.factors, "a21026", "RawRtd", 1.3, "D");
        assertFactor(parsed.factors, "a21026N", "ZsRtd", 13.4, "D");
    }

    @Test
    void validRealtimePacketIsStoredAndAcknowledgedWhenRequested() {
        String body = "QN=20260716120000123;ST=21;CN=2011;PW=123456;MN=a123;Flag=9;"
                + "CP=&&DataTime=20260716120000;w01001-Rtd=7.12,w01001-Flag=N&&";

        String response = service.processMessage(packet(body));

        ArgumentCaptor<DeviceData> rawCaptor = ArgumentCaptor.forClass(DeviceData.class);
        verify(deviceDataMapper).insert(rawCaptor.capture());
        assertEquals("2011", rawCaptor.getValue().getCnCode());
        assertEquals("realtime", rawCaptor.getValue().getDataType());

        ArgumentCaptor<DeviceDataRtd> factorCaptor = ArgumentCaptor.forClass(DeviceDataRtd.class);
        verify(rtdMapper).insert(factorCaptor.capture());
        assertEquals("w01001", factorCaptor.getValue().getFactorCode());
        assertEquals("Rtd", factorCaptor.getValue().getStatType());
        assertEquals(7.12, factorCaptor.getValue().getFactorValue());

        assertTrue(response.contains("CN=9014"));
        assertTrue(response.endsWith("\r\n"));
        assertPacketCrc(response);
    }

    @Test
    void hourlyOzonePacketStartsEightHourStandardEvaluation() {
        String body = "QN=20260716120000123;ST=21;CN=2061;PW=123456;MN=a123;Flag=8;"
                + "CP=&&DataTime=20260716120000;a21007-Avg=0.17,a21007-Flag=N&&";

        service.processMessage(packet(body));

        verify(airQualityAggregationService).processHourlyData(
                any(Device.class), eq(LocalDateTime.of(2026, 7, 16, 12, 0)),
                argThat(values -> values.size() == 1
                        && "a21007".equals(values.get(0).factorCode())
                        && "hourly".equals(values.get(0).dataType())));
    }

    @Test
    void crcMismatchIsRejectedBeforeDeviceOrDataChanges() {
        String body = "ST=21;CN=2011;MN=a123;Flag=8;CP=&&DataTime=20260716120000;w01001-Rtd=7.1&&";
        String packet = packet(body);
        packet = packet.substring(0, packet.length() - 6) + "0000\r\n";

        assertNull(service.processMessage(packet));

        verify(deviceMapper, never()).selectOne(any());
        verify(deviceDataMapper, never()).insert(any());
        verify(rtdMapper, never()).insert(any());
    }

    @Test
    void deviceInformationPacketMarksDeviceOnlineButDoesNotStoreMonitoringData() {
        String body = "QN=20260716120000123;ST=21;CN=3020;PW=123456;MN=a123;Flag=8;"
                + "CP=&&DataTime=20260716120000;PolId=w21003,i12001-Info=0&&";

        assertNull(service.processMessage(packet(body)));

        verify(deviceMapper).updateById(any(Device.class));
        verify(deviceDataMapper, never()).insert(any());
        verify(rtdMapper, never()).insert(any());
    }

    @Test
    void crcMatchesCapturedDevicePacket() {
        String body = "QN=20260616110505120;ST=21;CN=3003;PW=123456;MN=a123;Flag=9;"
                + "CP=&&DataTime=20260616110500;Lng=119.313805,Lat=32.834412&&";

        assertEquals("D1C1", String.format("%04X", HJ212Service.calcCRC16(body.getBytes(GBK))));
    }

    @Test
    void parsesAndArchivesAutomaticCalibrationPacket() {
        String body = "QN=20260716120000123;ST=21;CN=2062;PW=123456;MN=a123;Flag=9;"
                + "CP=&&DataTime=20260716120000;CalibrationType=1;"
                + "w21003-StandardValue=1.00,w21003-SampleRd=1.04,w21003-ResultType=1&&";

        HJ212Service.ParsedQcData parsed = service.parseQcData(body);
        assertEquals(1, parsed.calibrationType);
        assertEquals(1, parsed.measurements.size());
        assertEquals("w21003", parsed.measurements.get(0).factorCode());
        assertEquals(1.00, parsed.measurements.get(0).standardValue());
        assertEquals(1.04, parsed.measurements.get(0).measuredValue());
        assertEquals(1, parsed.measurements.get(0).resultType());

        String response = service.processMessage(packet(body));

        ArgumentCaptor<DeviceData> rawCaptor = ArgumentCaptor.forClass(DeviceData.class);
        verify(deviceDataMapper).insert(rawCaptor.capture());
        assertEquals("2062", rawCaptor.getValue().getCnCode());
        assertEquals("qc", rawCaptor.getValue().getDataType());
        verify(qcService).ingestHj212(any(Device.class), eq(100L), eq("20260716120000123"),
                eq(LocalDateTime.of(2026, 7, 16, 12, 0)), eq(1),
                argThat(items -> items.size() == 1 && "w21003".equals(items.get(0).factorCode())));
        verify(rtdMapper, never()).insert(any());
        assertTrue(response.contains("CN=9014"));
    }

    private void assertFactor(List<HJ212Service.FactorEntry> factors, String code, String statType,
                              double value, String flag) {
        HJ212Service.FactorEntry factor = factors.stream()
                .filter(item -> code.equals(item.factorCode) && statType.equals(item.statType))
                .findFirst().orElseThrow();
        assertEquals(value, factor.value);
        assertEquals(flag, factor.flag);
    }

    private String packet(String body) {
        byte[] bytes = body.getBytes(GBK);
        return "##" + String.format("%04d", bytes.length) + body
                + String.format("%04X", HJ212Service.calcCRC16(bytes)) + "\r\n";
    }

    private void assertPacketCrc(String packet) {
        String clean = packet.substring(0, packet.length() - 2);
        int bodyLength = Integer.parseInt(clean.substring(2, 6));
        String body = clean.substring(6, 6 + bodyLength);
        String crc = clean.substring(6 + bodyLength);
        assertEquals(String.format("%04X", HJ212Service.calcCRC16(body.getBytes(GBK))), crc);
    }
}
