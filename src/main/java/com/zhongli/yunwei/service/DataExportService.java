package com.zhongli.yunwei.service;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.write.metadata.WriteSheet;
import com.alibaba.excel.write.metadata.style.WriteCellStyle;
import com.alibaba.excel.write.metadata.style.WriteFont;
import com.alibaba.excel.write.style.HorizontalCellStyleStrategy;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.FactorMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class DataExportService {

    private static final int EXPORT_BATCH_SIZE = 1000;
    private static final DateTimeFormatter EXPORT_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private DeviceDataRtdMapper rtdMapper;
    @Autowired
    private DeviceMapper deviceMapper;
    @Autowired
    private FactorMapper factorMapper;

    public void exportDailyReport(Long deviceId, LocalDate date, HttpServletResponse response) throws IOException {
        exportDailyReport(deviceId, date, null, response);
    }

    public void exportDailyReport(Long deviceId, LocalDate date, Set<Long> allowedDeviceIds,
                                  HttpServletResponse response) throws IOException {
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = date.atTime(LocalTime.MAX);
        String title = "日报_" + date.format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        doExport(deviceId, allowedDeviceIds, start, end, title, response);
    }

    public void exportWeeklyReport(Long deviceId, LocalDate startDate, HttpServletResponse response) throws IOException {
        exportWeeklyReport(deviceId, startDate, null, response);
    }

    public void exportWeeklyReport(Long deviceId, LocalDate startDate, Set<Long> allowedDeviceIds,
                                   HttpServletResponse response) throws IOException {
        LocalDateTime start = startDate.atStartOfDay();
        LocalDateTime end = startDate.plusDays(6).atTime(LocalTime.MAX);
        String title = "周报_" + startDate.format(DateTimeFormatter.ofPattern("yyyyMMdd")) + "_" +
                startDate.plusDays(6).format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        doExport(deviceId, allowedDeviceIds, start, end, title, response);
    }

    public void exportMonthlyReport(Long deviceId, int year, int month, HttpServletResponse response) throws IOException {
        exportMonthlyReport(deviceId, year, month, null, response);
    }

    public void exportMonthlyReport(Long deviceId, int year, int month, Set<Long> allowedDeviceIds,
                                    HttpServletResponse response) throws IOException {
        LocalDate start = LocalDate.of(year, month, 1);
        LocalDate end = start.plusMonths(1).minusDays(1);
        String title = "月报_" + year + String.format("%02d", month);
        doExport(deviceId, allowedDeviceIds, start.atStartOfDay(), end.atTime(LocalTime.MAX), title, response);
    }

    private void doExport(Long deviceId, Set<Long> allowedDeviceIds,
                          LocalDateTime start, LocalDateTime end,
                          String title, HttpServletResponse response) throws IOException {
        LambdaQueryWrapper<DeviceDataRtd> wrapper = new LambdaQueryWrapper<>();
        if (deviceId != null) {
            wrapper.eq(DeviceDataRtd::getDeviceId, deviceId);
        } else if (allowedDeviceIds != null) {
            if (allowedDeviceIds.isEmpty()) wrapper.eq(DeviceDataRtd::getDeviceId, -1L);
            else wrapper.in(DeviceDataRtd::getDeviceId, allowedDeviceIds);
        }
        wrapper.ge(DeviceDataRtd::getDataTime, start)
                .le(DeviceDataRtd::getDataTime, end)
                .orderByAsc(DeviceDataRtd::getDataTime)
                .orderByAsc(DeviceDataRtd::getFactorCode);

        Map<String, String> factorNameMap = new HashMap<>();
        List<Factor> factors = factorMapper.selectList(null);
        for (Factor f : factors) {
            factorNameMap.put(f.getCode(), f.getName() + "(" + f.getUnit() + ")");
        }

        String deviceName = "全部设备";
        if (deviceId != null) {
            Device device = deviceMapper.selectById(deviceId);
            if (device != null) deviceName = device.getName();
        }

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        String fileName = URLEncoder.encode(deviceName + "_" + title, StandardCharsets.UTF_8).replaceAll("\\+", "%20");
        response.setHeader("Content-Disposition", "attachment;filename=" + fileName + ".xlsx");

        WriteCellStyle headStyle = new WriteCellStyle();
        headStyle.setHorizontalAlignment(HorizontalAlignment.CENTER);
        WriteFont headFont = new WriteFont();
        headFont.setFontHeightInPoints((short) 12);
        headFont.setBold(true);
        headStyle.setWriteFont(headFont);

        WriteCellStyle contentStyle = new WriteCellStyle();
        contentStyle.setHorizontalAlignment(HorizontalAlignment.CENTER);

        HorizontalCellStyleStrategy styleStrategy = new HorizontalCellStyleStrategy(headStyle, contentStyle);

        ExcelWriter writer = EasyExcel.write(response.getOutputStream())
                .registerWriteHandler(styleStrategy)
                .build();
        WriteSheet sheet = EasyExcel.writerSheet(title)
                .head(createHead(title, deviceName))
                .build();

        try {
            long page = 1;
            while (true) {
                Page<DeviceDataRtd> pageResult = rtdMapper.selectPage(
                        new Page<>(page, EXPORT_BATCH_SIZE, false), wrapper);
                List<DeviceDataRtd> records = pageResult.getRecords();
                if (records.isEmpty()) break;

                writer.write(toReportRows(records, factorNameMap), sheet);
                if (records.size() < EXPORT_BATCH_SIZE) break;
                page++;
            }
        } finally {
            writer.finish();
        }
    }

    private List<ReportRow> toReportRows(List<DeviceDataRtd> dataList, Map<String, String> factorNameMap) {
        List<ReportRow> rows = new ArrayList<>(dataList.size());
        for (DeviceDataRtd d : dataList) {
            ReportRow row = new ReportRow();
            row.setDataTime(d.getDataTime().format(EXPORT_TIME_FORMAT));
            row.setFactorName(factorNameMap.getOrDefault(d.getFactorCode(), d.getFactorCode()));
            row.setFactorCode(d.getFactorCode());
            row.setOriginalValue(d.getFactorValue());
            row.setValue(d.isEffectiveValid() ? d.effectiveValue() : null);
            row.setFlag(d.getFactorFlag());
            row.setReviewStatus(d.getReviewStatus());
            row.setReviewReason(d.getReviewReason());
            row.setDataType(d.getDataType());
            row.setStatType(d.getStatType());
            rows.add(row);
        }
        return rows;
    }

    private List<List<String>> createHead(String title, String deviceName) {
        List<List<String>> head = new ArrayList<>();
        head.add(List.of(title + " - " + deviceName, "数据时间"));
        head.add(List.of(title + " - " + deviceName, "因子名称"));
        head.add(List.of(title + " - " + deviceName, "因子编码"));
        head.add(List.of(title + " - " + deviceName, "原始值"));
        head.add(List.of(title + " - " + deviceName, "统计使用值"));
        head.add(List.of(title + " - " + deviceName, "标记"));
        head.add(List.of(title + " - " + deviceName, "审核状态"));
        head.add(List.of(title + " - " + deviceName, "审核原因"));
        head.add(List.of(title + " - " + deviceName, "数据类型"));
        head.add(List.of(title + " - " + deviceName, "统计类型"));
        return head;
    }

    @lombok.Data
    public static class ReportRow {
        @com.alibaba.excel.annotation.ExcelProperty(value = "数据时间", index = 0)
        private String dataTime;

        @com.alibaba.excel.annotation.ExcelProperty(value = "因子名称", index = 1)
        private String factorName;

        @com.alibaba.excel.annotation.ExcelProperty(value = "因子编码", index = 2)
        private String factorCode;

        @com.alibaba.excel.annotation.ExcelProperty(value = "原始值", index = 3)
        private Double originalValue;

        @com.alibaba.excel.annotation.ExcelProperty(value = "统计使用值", index = 4)
        private Double value;

        @com.alibaba.excel.annotation.ExcelProperty(value = "标记", index = 5)
        private String flag;

        @com.alibaba.excel.annotation.ExcelProperty(value = "审核状态", index = 6)
        private String reviewStatus;

        @com.alibaba.excel.annotation.ExcelProperty(value = "审核原因", index = 7)
        private String reviewReason;

        @com.alibaba.excel.annotation.ExcelProperty(value = "数据类型", index = 8)
        private String dataType;

        @com.alibaba.excel.annotation.ExcelProperty(value = "统计类型", index = 9)
        private String statType;
    }
}
