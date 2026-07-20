package com.zhongli.yunwei.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhongli.yunwei.dto.InspectionChecklistSubmission;
import com.zhongli.yunwei.dto.InspectionChecklistTemplate;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.Task;
import com.zhongli.yunwei.entity.TaskExecution;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.TaskMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.Spy;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

class InspectionChecklistServiceTest {

    @Mock
    private TaskMapper taskMapper;
    @Mock
    private DeviceMapper deviceMapper;
    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks
    private InspectionChecklistService service;

    private Task task;
    private Device waterDevice;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        task = new Task();
        task.setId(1L);
        task.setType("maintenance_execution");
        task.setOperationType("inspection");
        task.setDeviceId(2L);
        task.setFrequency("每周");
        waterDevice = new Device();
        waterDevice.setId(2L);
        waterDevice.setMonitoringMode("surface_water");
        when(deviceMapper.selectById(2L)).thenReturn(waterDevice);
    }

    @Test
    void waterWeeklyTemplateContainsEveryStandardInspectionArea() {
        InspectionChecklistTemplate template = service.templateForTask(task);

        assertNotNull(template);
        assertEquals("water_weekly_station", template.getCode());
        assertEquals("HJ 915.3-2024", template.getStandardCode());
        assertEquals(10, template.getItems().size());
        assertTrue(template.getItems().stream().anyMatch(item -> "reagents".equals(item.getId())));
        assertTrue(template.getItems().stream().anyMatch(item -> "waste_liquid".equals(item.getId())));
    }

    @Test
    void subtaskInheritsFrequencyFromMaintenanceParent() {
        task.setFrequency(null);
        task.setParentId(9L);
        Task parent = new Task();
        parent.setId(9L);
        parent.setFrequency("每月");
        when(taskMapper.selectById(9L)).thenReturn(parent);

        InspectionChecklistTemplate template = service.templateForTask(task);

        assertEquals("water_monthly_maintenance", template.getCode());
        assertEquals(5, template.getItems().size());
    }

    @Test
    void completeNormalChecklistIsCanonicalizedAndCounted() throws Exception {
        InspectionChecklistTemplate template = service.templateForTask(task);
        TaskExecution execution = execution(template, "normal", true);

        service.validateAndApply(task, execution);

        assertEquals(template.getName(), execution.getChecklistName());
        assertEquals(10, execution.getChecklistTotalCount());
        assertEquals(0, execution.getChecklistAbnormalCount());
        assertEquals(0, execution.getChecklistUnresolvedCount());
        assertEquals(10, execution.getChecklistItems().size());
        assertTrue(execution.getChecklistData().contains("采水点"));
    }

    @Test
    void unresolvedAbnormalItemRequiresFollowUpAction() throws Exception {
        InspectionChecklistTemplate template = service.templateForTask(task);
        TaskExecution execution = execution(template, "normal", true);
        InspectionChecklistSubmission submission = objectMapper.readValue(
                execution.getChecklistData(), InspectionChecklistSubmission.class);
        submission.getItems().get(0).setStatus("abnormal");
        submission.getItems().get(0).setHandled(false);
        submission.getItems().get(0).setRemark("采水口被漂浮物堵塞");
        execution.setChecklistData(objectMapper.writeValueAsString(submission));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.validateAndApply(task, execution));

        assertEquals("存在未闭环异常项，请填写后续处置要求", error.getMessage());
    }

    @Test
    void unresolvedAbnormalItemIsStoredAndMarksEquipmentUnrestored() throws Exception {
        InspectionChecklistTemplate template = service.templateForTask(task);
        TaskExecution execution = execution(template, "normal", true);
        InspectionChecklistSubmission submission = objectMapper.readValue(
                execution.getChecklistData(), InspectionChecklistSubmission.class);
        submission.getItems().get(0).setStatus("abnormal");
        submission.getItems().get(0).setHandled(false);
        submission.getItems().get(0).setRemark("采水泵异常");
        execution.setChecklistData(objectMapper.writeValueAsString(submission));
        execution.setNextAction("更换采水泵后复查");
        execution.setRestored(1);

        service.validateAndApply(task, execution);

        assertEquals(1, execution.getChecklistAbnormalCount());
        assertEquals(1, execution.getChecklistUnresolvedCount());
        assertEquals(0, execution.getRestored());
    }

    @Test
    void incompleteChecklistIsRejected() throws Exception {
        InspectionChecklistTemplate template = service.templateForTask(task);
        TaskExecution execution = execution(template, "normal", true);
        InspectionChecklistSubmission submission = objectMapper.readValue(
                execution.getChecklistData(), InspectionChecklistSubmission.class);
        submission.getItems().remove(0);
        execution.setChecklistData(objectMapper.writeValueAsString(submission));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.validateAndApply(task, execution));

        assertEquals("请完成全部标准巡检项目", error.getMessage());
    }

    @Test
    void standardInspectionTaskCannotBeSubmittedWithoutChecklist() {
        TaskExecution execution = new TaskExecution();

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.validateAndApply(task, execution));

        assertEquals("请完成该任务的标准巡检清单", error.getMessage());
    }

    @Test
    void genericRepairKeepsExistingExecutionFlowWithoutChecklist() {
        task.setType("repair");
        task.setOperationType("repair");
        TaskExecution execution = new TaskExecution();

        service.validateAndApply(task, execution);

        assertNull(execution.getChecklistCode());
        assertNull(service.templateForTask(task));
    }

    @Test
    void recurringCalibrationTaskKeepsUsingQcFlowInsteadOfMaintenanceChecklist() {
        task.setOperationType("calibration");
        TaskExecution execution = new TaskExecution();

        service.validateAndApply(task, execution);

        assertNull(service.templateForTask(task));
        assertNull(execution.getChecklistCode());
    }

    private TaskExecution execution(InspectionChecklistTemplate template, String status,
                                    boolean handled) throws Exception {
        InspectionChecklistSubmission submission = new InspectionChecklistSubmission();
        submission.setTemplateCode(template.getCode());
        submission.setItems(new ArrayList<>());
        for (InspectionChecklistTemplate.Item definition : template.getItems()) {
            InspectionChecklistSubmission.ItemResult result = new InspectionChecklistSubmission.ItemResult();
            result.setItemId(definition.getId());
            result.setStatus(status);
            result.setHandled(handled);
            submission.getItems().add(result);
        }
        TaskExecution execution = new TaskExecution();
        execution.setChecklistCode(template.getCode());
        execution.setChecklistData(objectMapper.writeValueAsString(submission));
        return execution;
    }
}
