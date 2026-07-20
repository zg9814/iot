package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceCertificate;
import com.zhongli.yunwei.mapper.DeviceCertificateMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeviceCertificateServiceTest {
    @Mock private DeviceCertificateMapper certificateMapper;
    @Mock private DeviceMapper deviceMapper;
    @Mock private StationMapper stationMapper;
    @Mock private SysUserMapper userMapper;
    @Mock private DeviceService deviceService;
    @Mock private FileService fileService;
    @Mock private MultipartFile file;

    @InjectMocks private DeviceCertificateService service;

    @BeforeEach
    void setUp() throws IOException {
        MockitoAnnotations.openMocks(this);
        when(deviceMapper.selectById(2L)).thenReturn(device());
        when(deviceMapper.selectBatchIds(any())).thenReturn(List.of());
        when(stationMapper.selectBatchIds(any())).thenReturn(List.of());
        when(userMapper.selectBatchIds(any())).thenReturn(List.of());
        when(file.isEmpty()).thenReturn(false);
        when(file.getOriginalFilename()).thenReturn("certificate.pdf");
        when(file.getSize()).thenReturn(2048L);
        when(fileService.upload(file)).thenReturn("stored-certificate.pdf");
    }

    @Test
    void periodicCertificateRequiresExpiryDate() throws IOException {
        DeviceCertificate certificate = certificate("metrology_verification", "pass");
        certificate.setExpiresAt(null);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.create(2L, certificate, file, 8L));

        assertEquals("周期检定、校准或溯源证书必须填写到期日期", error.getMessage());
        verify(fileService, never()).upload(any());
    }

    @Test
    void passingCertificateSupersedesPreviousVersionAndStoresEvidence() throws IOException {
        DeviceCertificate certificate = certificate("calibration_report", "pass");

        DeviceCertificate saved = service.create(2L, certificate, file, 8L);

        assertEquals("active", saved.getStatus());
        assertEquals("stored-certificate.pdf", saved.getFilePath());
        assertEquals("certificate.pdf", saved.getFileName());
        assertEquals(8L, saved.getOperatorId());
        assertEquals("valid", saved.getValidityStatus());
        verify(certificateMapper).update(isNull(), any(UpdateWrapper.class));
        verify(certificateMapper).insert(saved);
    }

    @Test
    void failedReportIsRetainedButDoesNotSupersedeValidCertificate() throws IOException {
        DeviceCertificate certificate = certificate("performance_test", "fail");
        certificate.setExpiresAt(null);

        DeviceCertificate saved = service.create(2L, certificate, file, 8L);

        assertEquals("invalid", saved.getStatus());
        assertEquals("invalid", saved.getValidityStatus());
        verify(certificateMapper, never()).update(isNull(), any(UpdateWrapper.class));
        verify(certificateMapper).insert(saved);
    }

    @Test
    void certificateExpiringWithinThirtyDaysIsDue() throws IOException {
        DeviceCertificate certificate = certificate("traceability_report", "pass");
        certificate.setExpiresAt(LocalDate.now().plusDays(20));

        DeviceCertificate saved = service.create(2L, certificate, file, 8L);

        assertEquals("due", saved.getValidityStatus());
        assertEquals(20L, saved.getDaysUntilExpiry());
    }

    @Test
    void invalidationRequiresReasonAndPreservesAuditFields() {
        DeviceCertificate certificate = certificate("calibration_report", "pass");
        certificate.setId(5L);
        certificate.setDeviceId(2L);
        certificate.setStationId(1L);
        certificate.setStatus("active");
        when(certificateMapper.selectById(5L)).thenReturn(certificate);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.invalidate(5L, "", 9L));
        assertEquals("作废证书必须填写原因", error.getMessage());

        DeviceCertificate invalidated = service.invalidate(5L, "签发机构更正编号", 9L);
        assertEquals("invalid", invalidated.getStatus());
        assertEquals(9L, invalidated.getInvalidatedBy());
        assertEquals("签发机构更正编号", invalidated.getInvalidReason());
        assertNotNull(invalidated.getInvalidatedAt());
        verify(certificateMapper).updateById(certificate);
    }

    @Test
    void unsupportedAttachmentTypeIsRejected() {
        when(file.getOriginalFilename()).thenReturn("certificate.exe");
        DeviceCertificate certificate = certificate("calibration_report", "pass");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.create(2L, certificate, file, 8L));

        assertEquals("证书附件仅支持 PDF、JPG、JPEG 或 PNG", error.getMessage());
        verify(certificateMapper, never()).insert(any());
    }

    private DeviceCertificate certificate(String type, String result) {
        DeviceCertificate certificate = new DeviceCertificate();
        certificate.setCertificateType(type);
        certificate.setCertificateNo("CERT-2026-001");
        certificate.setIssuingOrganization("法定计量技术机构");
        certificate.setIssuedAt(LocalDate.now().minusDays(10));
        certificate.setValidFrom(LocalDate.now().minusDays(10));
        certificate.setExpiresAt(LocalDate.now().plusDays(180));
        certificate.setResult(result);
        return certificate;
    }

    private Device device() {
        Device device = new Device();
        device.setId(2L);
        device.setStationId(1L);
        return device;
    }
}
