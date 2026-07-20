package com.zhongli.yunwei.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhongli.yunwei.dto.InspectionChecklistSubmission;
import com.zhongli.yunwei.dto.InspectionChecklistTemplate;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.Task;
import com.zhongli.yunwei.entity.TaskExecution;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.TaskMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class InspectionChecklistService {

    private static final Set<String> VALID_STATUSES = Set.of("normal", "abnormal", "not_applicable");
    private static final Map<String, InspectionChecklistTemplate> TEMPLATES = buildTemplates();

    @Autowired
    private TaskMapper taskMapper;
    @Autowired
    private DeviceMapper deviceMapper;
    @Autowired
    private ObjectMapper objectMapper;

    public InspectionChecklistTemplate templateForTask(Long taskId) {
        Task task = taskMapper.selectById(taskId);
        if (task == null) throw new IllegalArgumentException("任务不存在");
        return templateForTask(task);
    }

    InspectionChecklistTemplate templateForTask(Task task) {
        if (task == null || task.getDeviceId() == null || !supportsChecklist(task)) return null;
        Device device = deviceMapper.selectById(task.getDeviceId());
        if (device == null) return null;
        String frequency = resolveFrequency(task);
        String mode = resolveMode(device);
        return TEMPLATES.get(mode + "|" + frequency);
    }

    public void validateAndApply(Task task, TaskExecution execution) {
        boolean hasCode = hasText(execution.getChecklistCode());
        boolean hasData = hasText(execution.getChecklistData());
        InspectionChecklistTemplate template = templateForTask(task);
        if (!hasCode && !hasData) {
            if (template != null) throw new IllegalArgumentException("请完成该任务的标准巡检清单");
            return;
        }
        if (!hasCode || !hasData) throw new IllegalArgumentException("巡检模板和巡检结果必须同时提交");
        if (template == null) throw new IllegalArgumentException("该任务没有适用的标准巡检模板");
        if (!template.getCode().equals(execution.getChecklistCode())) {
            throw new IllegalArgumentException("巡检模板与当前任务不匹配");
        }

        InspectionChecklistSubmission submission = readSubmission(execution.getChecklistData());
        if (!template.getCode().equals(submission.getTemplateCode())) {
            throw new IllegalArgumentException("巡检结果中的模板编码不一致");
        }
        Map<String, InspectionChecklistTemplate.Item> expected = new LinkedHashMap<>();
        template.getItems().forEach(item -> expected.put(item.getId(), item));
        Map<String, InspectionChecklistSubmission.ItemResult> submitted = new HashMap<>();
        for (InspectionChecklistSubmission.ItemResult item : submission.getItems()) {
            if (!hasText(item.getItemId()) || !expected.containsKey(item.getItemId())) {
                throw new IllegalArgumentException("巡检结果包含未知检查项");
            }
            if (submitted.put(item.getItemId(), item) != null) {
                throw new IllegalArgumentException("巡检结果存在重复检查项");
            }
        }
        if (submitted.size() != expected.size()) throw new IllegalArgumentException("请完成全部标准巡检项目");

        int abnormal = 0;
        int unresolved = 0;
        List<InspectionChecklistSubmission.ItemResult> canonical = new ArrayList<>();
        for (InspectionChecklistTemplate.Item definition : template.getItems()) {
            InspectionChecklistSubmission.ItemResult item = submitted.get(definition.getId());
            String status = normalize(item.getStatus());
            if (!VALID_STATUSES.contains(status)) throw new IllegalArgumentException("请选择每个巡检项目的状态");
            if (("abnormal".equals(status) || "not_applicable".equals(status)) && !hasText(item.getRemark())) {
                throw new IllegalArgumentException("异常或不适用项目必须填写说明");
            }
            InspectionChecklistSubmission.ItemResult stored = new InspectionChecklistSubmission.ItemResult();
            stored.setItemId(definition.getId());
            stored.setCategory(definition.getCategory());
            stored.setRequirement(definition.getRequirement());
            stored.setStatus(status);
            stored.setValue(trimToNull(item.getValue()));
            stored.setUnit(definition.getUnit());
            stored.setRemark(trimToNull(item.getRemark()));
            stored.setHandled(Boolean.TRUE.equals(item.getHandled()));
            if ("abnormal".equals(status)) {
                abnormal++;
                if (!stored.getHandled()) unresolved++;
            }
            canonical.add(stored);
        }
        if (unresolved > 0 && !hasText(execution.getNextAction())) {
            throw new IllegalArgumentException("存在未闭环异常项，请填写后续处置要求");
        }

        InspectionChecklistSubmission storedSubmission = new InspectionChecklistSubmission();
        storedSubmission.setTemplateCode(template.getCode());
        storedSubmission.setItems(canonical);
        execution.setChecklistCode(template.getCode());
        execution.setChecklistName(template.getName());
        execution.setChecklistData(writeSubmission(storedSubmission));
        execution.setChecklistItems(canonical);
        execution.setChecklistTotalCount(canonical.size());
        execution.setChecklistAbnormalCount(abnormal);
        execution.setChecklistUnresolvedCount(unresolved);
        if (unresolved > 0) execution.setRestored(0);
    }

    public void enrich(TaskExecution execution) {
        if (execution == null || !hasText(execution.getChecklistData())) return;
        execution.setChecklistItems(readSubmission(execution.getChecklistData()).getItems());
    }

    private String resolveFrequency(Task task) {
        if (hasText(task.getFrequency())) return normalizeFrequency(task.getFrequency());
        if (task.getParentId() != null) {
            Task parent = taskMapper.selectById(task.getParentId());
            if (parent != null && hasText(parent.getFrequency())) return normalizeFrequency(parent.getFrequency());
        }
        return "";
    }

    private boolean supportsChecklist(Task task) {
        if ("maintenance_execution".equals(task.getType())) {
            return Set.of("maintenance", "inspection").contains(normalize(task.getOperationType()));
        }
        return "repair".equals(task.getType()) && "inspection".equals(task.getOperationType());
    }

    private String resolveMode(Device device) {
        if (hasText(device.getMonitoringMode())) return device.getMonitoringMode().trim().toLowerCase(Locale.ROOT);
        if ("air".equalsIgnoreCase(device.getType())) return "ambient_air";
        if ("water".equalsIgnoreCase(device.getType())) return "surface_water";
        return "";
    }

    private String normalizeFrequency(String value) {
        String frequency = value == null ? "" : value.trim();
        return switch (frequency) {
            case "每天", "每日" -> "每日";
            case "每星期", "每周" -> "每周";
            case "每个月", "每月" -> "每月";
            case "每季度", "每季" -> "每季度";
            case "每年" -> "每年";
            default -> frequency;
        };
    }

    private InspectionChecklistSubmission readSubmission(String json) {
        try {
            InspectionChecklistSubmission result = objectMapper.readValue(json, InspectionChecklistSubmission.class);
            if (result == null || result.getItems() == null) throw new IllegalArgumentException("巡检结果格式不正确");
            return result;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("巡检结果格式不正确");
        }
    }

    private String writeSubmission(InspectionChecklistSubmission submission) {
        try {
            return objectMapper.writeValueAsString(submission);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("巡检结果无法保存");
        }
    }

    private static Map<String, InspectionChecklistTemplate> buildTemplates() {
        Map<String, InspectionChecklistTemplate> templates = new LinkedHashMap<>();
        add(templates, template("air_daily_remote", "空气站每日远程巡检", "ambient_air",
                "HJ 817-2018 / HJ 818-2018", "每日",
                check("instrument_status", "仪器状态", "远程查看各监测仪器工作状态量和报警信息", "运行正常，无未处置报警"),
                check("data_transmission", "数据传输", "检查数据采集、传输和网络通讯", "数据与状态信息连续传输"),
                check("clock_status", "系统时钟", "检查子站计算机时钟和日历", "时间准确且同步"),
                check("auto_qc", "自动质控", "查看最近一次自动零点/跨度检查结果", "结果在控制限内；不具备自动条件可标记不适用")));
        add(templates, template("air_weekly_station", "空气站每周现场巡检", "ambient_air",
                "HJ 817-2018 / HJ 818-2018", "每周",
                number("room_temperature", "站房环境", "记录站房温度", "20~30", "℃"),
                number("room_humidity", "站房环境", "记录站房相对湿度", "≤80", "%"),
                check("sampling_main", "采样系统", "检查采样总管进气、排气和采样口", "进排气正常、采样口无堵塞"),
                check("sampling_branch", "采样系统", "检查采样支管及颗粒物采样管路", "无冷凝水、漏气或明显污染"),
                check("ventilation", "站房设施", "检查排风排气装置", "运行正常"),
                check("standard_gas", "标准物质", "检查标气钢瓶固定、阀门泄漏和余量", "固定可靠、无泄漏、余量充足"),
                check("network", "数据传输", "检查数据采集、传输与网络通讯", "运行正常"),
                check("tools_spares", "物资备件", "检查工具、耗材和备件", "完好齐全、库存满足要求"),
                check("hvac_power", "站房设施", "检查空调、电源、稳压和过滤网", "运行正常、过滤网清洁"),
                check("fire_safety", "安全设施", "检查消防、防护和有毒气体报警设施", "完好有效"),
                check("surroundings", "站房环境", "检查周边积水、杂草及影响采样的障碍物", "无影响正常监测的情况"),
                check("lightning_roof", "站房设施", "检查避雷、屋面漏雨和气象杆", "设施完好"),
                check("desiccant_filter", "仪器维护", "检查干燥剂和采样过滤装置", "状态正常，必要时已更换")));
        add(templates, template("air_monthly_maintenance", "空气站每月维护", "ambient_air",
                "HJ 817-2018 / HJ 818-2018", "每月",
                check("gas_tightness", "采样系统", "检查采样支管和仪器气路气密性", "检漏合格"),
                check("pm_inlet", "颗粒物仪器", "清洁并检查切割器、采样入口和采样管", "无堵塞、无明显积尘"),
                check("pm_consumables", "颗粒物仪器", "检查滤膜/滤带、干燥装置和耗材余量", "状态正常、余量充足"),
                check("maintenance_records", "运行记录", "核对本月维护、故障和质控记录", "记录完整且异常均有处置")));
        add(templates, template("air_quarterly_system", "空气站季度系统检查", "ambient_air",
                "HJ 817-2018 / HJ 818-2018", "每季度",
                check("data_backup", "数据管理", "备份监测数据和运行记录", "备份成功并可验证恢复"),
                check("qa_materials", "质量保证", "检查标准物质有效期和校准设备状态", "均在有效期且状态正常"),
                check("spare_analyzers", "系统支持", "检查备用监测仪器和维修设备", "可正常投入使用"),
                check("plans_records", "系统支持", "检查维护保养、检修记录和后续计划", "记录与计划完整")));
        add(templates, template("air_annual_sampling", "空气站年度全面维护", "ambient_air",
                "HJ 817-2018 / HJ 818-2018", "每年",
                check("main_manifold_clean", "采样系统", "清洁采样总管", "已完成清洁"),
                check("main_manifold_leak", "采样系统", "采样总管清洁后进行检漏测试", "15 min内真空度无变化"),
                check("station_overhaul", "站房设施", "开展站房、仪器和辅助设施全面养护", "功能正常、隐患已处置"),
                check("metrology_archive", "质量保证", "核对计量检定、校准证书和年度计划", "证书有效、计划完整")));

        add(templates, template("water_daily_remote", "水站每日远程维护", "surface_water",
                "HJ 915.3-2024", "每日",
                check("data_log_integrity", "数据与日志", "检查数据采集、传输和运行日志完整性", "数据与日志完整"),
                check("previous_day_review", "数据审核", "审核前一日数据并标记异常数据", "审核完成，异常已标记"),
                check("qc_reliability", "运行判断", "结合质控结果和运行日志判断数据可靠性", "运行与数据质量受控"),
                check("remote_maintenance", "远程维护", "检查是否需要校时、复位、水样/标样测试或校准", "无需处置或已完成处置"),
                check("camera_water_level", "视频与采水", "远程查看采水设施、水位和站房内外情况", "无异常"),
                check("major_change", "异常识别", "判断是否存在水质重大变化或仪器设备故障", "无重大异常或已报告处置")));
        add(templates, template("water_weekly_station", "水站每周例行维护", "surface_water",
                "HJ 915.3-2024", "每周",
                check("sampling_environment", "采水点", "检查水体颜色、嗅味、水位、漂浮物及采水口位置", "采水环境正常、采水口位置适宜"),
                check("video_review", "视频监控", "回看视频确认采水设施和站房状态", "无异常"),
                check("room_environment", "站房环境", "检查温湿度、卫生和外部安防", "满足要求、环境整洁、安防正常"),
                check("water_distribution", "采配水单元", "检查浮筒、各类泵阀及采排水管路", "固定可靠、运行正常、无漏液堵塞"),
                check("analyzers_auxiliary", "仪器设备", "检查监测仪器、空压机、UPS、除藻和纯水设备", "运行正常、耗材充足"),
                check("autosampler", "采样设备", "启动水质自动采样器并检查状态", "工作正常"),
                check("data_consistency", "数据与日志", "核对仪器、控制单元和平台数据及日志", "三方一致"),
                check("reagents", "试剂耗材", "检查试剂余量、状态和使用时间", "余量充足且使用时间不超过90 d"),
                check("waste_liquid", "废液管理", "检查废液收集容器、余量和泄漏", "无泄漏、容量满足要求"),
                check("station_surroundings", "站房环境", "检查周边杂草积水、漏水、损坏和水淹风险", "无影响运行的隐患")));
        add(templates, template("water_monthly_maintenance", "水站每月维护", "surface_water",
                "HJ 915.3-2024", "每月",
                check("sampling_clean", "采配水单元", "清洗采水、配水与预处理单元", "清洗完成、运行正常"),
                check("data_backup", "数据管理", "备份和存储监测数据", "备份成功，保存策略不少于3年"),
                check("ups_output", "供电保障", "检查稳压电源和UPS输出", "输出符合设备要求"),
                check("video_function", "视频监控", "检查视频设备功能", "图像、回放和通讯正常"),
                check("compressor_pump", "辅助设备", "检查空气压缩机和清水增压泵", "工作正常")));
        add(templates, template("water_quarterly_maintenance", "水站季度维护", "surface_water",
                "HJ 915.3-2024", "每季度",
                check("pump_valve_cycle", "采配水单元", "逐一启停各泵、阀并检查工作状态", "动作正常、无泄漏堵塞"),
                check("control_unit", "控制单元", "检查控制单元软硬件运行状态", "软硬件运行正常")));
        add(templates, template("water_annual_maintenance", "水站年度全面维护", "surface_water",
                "HJ 915.3-2024", "每年",
                check("station_overhaul", "全面养护", "对站房及仪器设备开展全面养护", "养护完成、设备状态正常"),
                check("fire_protection", "安全设施", "按要求检查或更换消防装置", "消防装置完好有效"),
                check("lightning_protection", "防雷设施", "由有资质机构检测维护防雷设施并留存报告", "检测合格且报告已归档")));
        return Map.copyOf(templates);
    }

    private static void add(Map<String, InspectionChecklistTemplate> target,
                            InspectionChecklistTemplate template) {
        target.put(template.getMonitoringMode() + "|" + template.getFrequency(), template);
    }

    private static InspectionChecklistTemplate template(
            String code, String name, String mode, String standard, String frequency,
            InspectionChecklistTemplate.Item... items) {
        return new InspectionChecklistTemplate(code, name, mode, standard, frequency, List.of(items));
    }

    private static InspectionChecklistTemplate.Item check(
            String id, String category, String requirement, String expected) {
        return new InspectionChecklistTemplate.Item(id, category, requirement, expected, "check", null);
    }

    private static InspectionChecklistTemplate.Item number(
            String id, String category, String requirement, String expected, String unit) {
        return new InspectionChecklistTemplate.Item(id, category, requirement, expected, "number", unit);
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private String trimToNull(String value) {
        return hasText(value) ? value.trim() : null;
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
