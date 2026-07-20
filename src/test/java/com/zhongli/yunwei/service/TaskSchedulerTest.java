package com.zhongli.yunwei.service;

import com.zhongli.yunwei.entity.Task;
import com.zhongli.yunwei.mapper.TaskMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;

class TaskSchedulerTest {
    @Mock
    private TaskMapper taskMapper;
    @InjectMocks
    private TaskScheduler scheduler;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    void recurringPlanAdvancesFromScheduledTimeWithoutRuntimeDrift() {
        LocalDateTime scheduledAt = LocalDateTime.of(2026, 7, 16, 8, 0);
        Task parent = new Task();
        parent.setId(10L);
        parent.setTitle("SO2分析仪校准");
        parent.setFrequency("每周");
        parent.setOperationType("calibration");
        parent.setNextExecuteAt(scheduledAt);

        scheduler.generateSubTaskForParent(parent);

        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).insert(captor.capture());
        Task subtask = captor.getValue();
        assertEquals(scheduledAt.plusDays(1), subtask.getDueAt());
        assertEquals(scheduledAt.plusWeeks(1), parent.getNextExecuteAt());
        verify(taskMapper).updateById(parent);
    }
}
