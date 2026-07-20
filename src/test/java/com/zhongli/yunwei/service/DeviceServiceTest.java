package com.zhongli.yunwei.service;

import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.MonitoringStandardProfile;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.DeviceMemberMapper;
import com.zhongli.yunwei.mapper.MonitoringStandardProfileMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeviceServiceTest {

    @Mock
    private DeviceMapper deviceMapper;
    @Mock
    private StationMapper stationMapper;
    @Mock
    private MonitoringStandardProfileMapper standardProfileMapper;
    @Mock
    private DeviceMemberMapper deviceMemberMapper;
    @Mock
    private ResponsibilityService responsibilityService;
    @Mock
    private AccessScopeService accessScopeService;
    @InjectMocks
    private DeviceService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    void newSurfaceWaterDeviceDefaultsToRiverAndReturnsInsertedDevice() {
        Device device = device("surface_water", null, null);
        when(deviceMapper.selectOne(any())).thenReturn(null);

        Device created = service.create(device);

        assertSame(device, created);
        assertEquals("river", device.getWaterBodyType());
        verify(deviceMapper).insert(device);
    }

    @Test
    void lakeCannotUseRiverStandardProfile() {
        Device device = device("surface_water", "lake", "surface_water_river_iii");
        when(standardProfileMapper.selectOne(any()))
                .thenReturn(profile("surface_water_river_iii", "surface_water"));

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class, () -> service.update(device));

        assertEquals("监测标准档案与水体类型不匹配", error.getMessage());
    }

    @Test
    void riverReservoirUsesRiverProfile() {
        Device device = device("surface_water", "river_reservoir", "surface_water_river_iii");
        when(standardProfileMapper.selectOne(any()))
                .thenReturn(profile("surface_water_river_iii", "surface_water"));

        service.update(device);

        verify(deviceMapper).updateById(device);
    }

    @Test
    void nonSurfaceWaterDeviceDoesNotRetainWaterBodyType() {
        Device device = device("ambient_air", "lake", null);

        service.update(device);

        assertNull(device.getWaterBodyType());
        verify(deviceMapper).updateById(device);
    }

    @Test
    void technicalArchiveReportsMissingItemsWithoutBlockingExistingDevice() {
        Device device = device("ambient_air", null, null);
        device.setManufacturer("某仪器公司");
        device.setModel("AQ-100");
        device.setSerialNumber("SN-001");

        service.fillArchiveCompleteness(List.of(device));

        assertEquals(33, device.getArchiveCompleteness());
        assertEquals(List.of("测量原理", "分析方法", "测量范围", "安装日期", "投运日期", "验收日期"),
                device.getArchiveMissingItems());
    }

    @Test
    void commissioningDateCannotPrecedeInstallationDate() {
        Device device = device("ambient_air", null, null);
        device.setInstalledAt(LocalDate.of(2026, 7, 10));
        device.setCommissionedAt(LocalDate.of(2026, 7, 9));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.update(device));

        assertEquals("投运日期不能早于安装日期", error.getMessage());
    }

    @Test
    void retiredDeviceRequiresRetirementDate() {
        Device device = device("ambient_air", null, null);
        device.setAssetStatus("retired");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.update(device));

        assertEquals("设备报废时必须填写报废日期", error.getMessage());
    }

    private Device device(String monitoringMode, String waterBodyType, String profile) {
        Device device = new Device();
        device.setId(1L);
        device.setName("测试设备");
        device.setMn("test-mn");
        device.setType("surface_water".equals(monitoringMode) ? "water" : "air");
        device.setMonitoringMode(monitoringMode);
        device.setWaterBodyType(waterBodyType);
        device.setStandardProfile(profile);
        return device;
    }

    private MonitoringStandardProfile profile(String code, String monitoringMode) {
        MonitoringStandardProfile profile = new MonitoringStandardProfile();
        profile.setCode(code);
        profile.setMonitoringMode(monitoringMode);
        profile.setEnabled(1);
        return profile;
    }
}
