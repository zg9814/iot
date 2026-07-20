package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhongli.yunwei.entity.Task;
import com.zhongli.yunwei.mapper.TaskMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
public class TaskScheduler {

    private static final Logger log = LoggerFactory.getLogger(TaskScheduler.class);

    @Autowired
    private TaskMapper taskMapper;

    @Scheduled(cron = "0 0 * * * ?")
    public void generateSubtasks() {
        log.info("检查到期维保任务...");
        var parents = taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getType, "maintenance")
                .eq(Task::getStatus, "active")
                .le(Task::getNextExecuteAt, LocalDateTime.now()));

        for (Task parent : parents) {
            try {
                generateSubTaskForParent(parent);
            } catch (Exception e) {
                log.error("生成子任务失败 parentId={}: {}", parent.getId(), e.getMessage());
            }
        }
        if (!parents.isEmpty()) {
            log.info("已为 {} 个维保任务生成子任务", parents.size());
        }
    }

    void generateSubTaskForParent(Task parent) {
        LocalDateTime scheduledAt = parent.getNextExecuteAt() != null
                ? parent.getNextExecuteAt() : LocalDateTime.now();
        Task sub = new Task();
        sub.setParentId(parent.getId());
        sub.setType("maintenance_execution");
        sub.setTitle(parent.getTitle() + " - " +
                java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(scheduledAt));
        sub.setStationId(parent.getStationId());
        sub.setDeviceId(parent.getDeviceId());
        sub.setEquipment(parent.getEquipment());
        sub.setOperationType(parent.getOperationType());
        sub.setSourceType(parent.getSourceType());
        sub.setSourceId(parent.getSourceId());
        sub.setAssigneeId(parent.getAssigneeId());
        sub.setCreatorId(parent.getCreatorId());
        sub.setContent(parent.getContent());
        sub.setStatus("pending");
        sub.setDueAt(TaskService.calculateDueAt(parent.getOperationType(), scheduledAt));
        taskMapper.insert(sub);

        parent.setNextExecuteAt(TaskService.calculateNextExecution(parent.getFrequency(), scheduledAt));
        taskMapper.updateById(parent);
    }
}
