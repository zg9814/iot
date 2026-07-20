package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.entity.Project;
import com.zhongli.yunwei.service.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/project")
public class ProjectController {

    @Autowired
    private ProjectService projectService;

    @GetMapping("/list")
    public Result<PageResult<Project>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpServletRequest request) {
        return Result.ok(projectService.list(keyword, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"), page, size));
    }

    @GetMapping("/{id}")
    public Result<Project> getById(@PathVariable Long id, HttpServletRequest request) {
        return Result.ok(projectService.getById(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role")));
    }

    @PostMapping
    public Result<?> create(@RequestBody Map<String, Object> body) {
        Project project = new Project();
        project.setName((String) body.get("name"));
        project.setManager((String) body.get("manager"));
        if (body.get("startDate") != null) {
            project.setStartDate(java.time.LocalDate.parse((String) body.get("startDate")));
        }
        if (body.get("endDate") != null) {
            project.setEndDate(java.time.LocalDate.parse((String) body.get("endDate")));
        }
        project.setStatus((String) body.getOrDefault("status", "active"));
        project.setDescription((String) body.get("description"));

        @SuppressWarnings("unchecked")
        List<Long> stationIds = (List<Long>) body.get("stationIds");
        @SuppressWarnings("unchecked")
        List<Long> memberIds = (List<Long>) body.get("memberIds");

        projectService.create(project, stationIds, memberIds);
        return Result.ok();
    }

    @PutMapping("/{id}")
    public Result<?> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Project project = new Project();
        project.setId(id);
        project.setName((String) body.get("name"));
        project.setManager((String) body.get("manager"));
        if (body.get("startDate") != null) {
            project.setStartDate(java.time.LocalDate.parse((String) body.get("startDate")));
        }
        if (body.get("endDate") != null) {
            project.setEndDate(java.time.LocalDate.parse((String) body.get("endDate")));
        }
        project.setStatus((String) body.get("status"));
        project.setDescription((String) body.get("description"));

        @SuppressWarnings("unchecked")
        List<Long> stationIds = (List<Long>) body.get("stationIds");
        @SuppressWarnings("unchecked")
        List<Long> memberIds = (List<Long>) body.get("memberIds");

        projectService.update(project, stationIds, memberIds);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<?> delete(@PathVariable Long id) {
        projectService.delete(id);
        return Result.ok();
    }
}
