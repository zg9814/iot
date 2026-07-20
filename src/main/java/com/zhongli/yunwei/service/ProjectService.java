package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.entity.*;
import com.zhongli.yunwei.mapper.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class ProjectService {

    @Autowired
    private ProjectMapper projectMapper;
    @Autowired
    private StationMapper stationMapper;
    @Autowired
    private ProjectMemberMapper projectMemberMapper;
    @Autowired
    private MemberMapper memberMapper;
    @Autowired
    private AccessScopeService accessScopeService;

    public PageResult<Project> list(String keyword, Long userId, String role, int page, int size) {
        LambdaQueryWrapper<Project> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isEmpty()) {
            wrapper.like(Project::getName, keyword);
        }
        Set<Long> projectIds = accessScopeService.projectIds(userId, role);
        if (projectIds != null) {
            if (projectIds.isEmpty()) wrapper.eq(Project::getId, -1L);
            else wrapper.in(Project::getId, projectIds);
        }
        wrapper.orderByDesc(Project::getCreatedAt);
        Page<Project> result = projectMapper.selectPage(new Page<>(page, size), wrapper);
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    public PageResult<Project> list(String keyword, int page, int size) {
        return list(keyword, null, "admin", page, size);
    }

    public Project getById(Long id, Long userId, String role) {
        accessScopeService.requireProject(id, userId, role);
        Project project = projectMapper.selectById(id);
        if (project != null) {
            List<Station> stations = stationMapper.selectList(
                    new LambdaQueryWrapper<Station>().eq(Station::getProjectId, id));
            project.setStations(stations);

            List<ProjectMember> pmList = projectMemberMapper.selectList(
                    new LambdaQueryWrapper<ProjectMember>().eq(ProjectMember::getProjectId, id));
            List<Member> members = pmList.stream()
                    .map(pm -> {
                        Member m = memberMapper.selectById(pm.getMemberId());
                        return m;
                    })
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            project.setMembers(members);
        }
        return project;
    }

    public Project getById(Long id) {
        return getById(id, null, "admin");
    }

    @Transactional
    public void create(Project project, List<Long> stationIds, List<Long> memberIds) {
        projectMapper.insert(project);
        if (stationIds != null) {
            for (Long stationId : stationIds) {
                Station station = stationMapper.selectById(stationId);
                if (station != null) {
                    station.setProjectId(project.getId());
                    stationMapper.updateById(station);
                }
            }
        }
        if (memberIds != null) {
            for (Long memberId : memberIds) {
                ProjectMember pm = new ProjectMember();
                pm.setProjectId(project.getId());
                pm.setMemberId(memberId);
                projectMemberMapper.insert(pm);
            }
        }
    }

    @Transactional
    public void update(Project project, List<Long> stationIds, List<Long> memberIds) {
        projectMapper.updateById(project);

        // Clear projectId from all stations previously linked to this project
        List<Station> oldStations = stationMapper.selectList(
                new LambdaQueryWrapper<Station>().eq(Station::getProjectId, project.getId()));
        for (Station s : oldStations) {
            s.setProjectId(null);
            stationMapper.updateById(s);
        }

        // Set projectId on newly selected stations
        if (stationIds != null) {
            for (Long stationId : stationIds) {
                Station station = stationMapper.selectById(stationId);
                if (station != null) {
                    station.setProjectId(project.getId());
                    stationMapper.updateById(station);
                }
            }
        }

        projectMemberMapper.delete(
                new LambdaQueryWrapper<ProjectMember>().eq(ProjectMember::getProjectId, project.getId()));
        if (memberIds != null) {
            for (Long memberId : memberIds) {
                ProjectMember pm = new ProjectMember();
                pm.setProjectId(project.getId());
                pm.setMemberId(memberId);
                projectMemberMapper.insert(pm);
            }
        }
    }

    @Transactional
    public void delete(Long id) {
        // Clear projectId from linked stations
        List<Station> stations = stationMapper.selectList(
                new LambdaQueryWrapper<Station>().eq(Station::getProjectId, id));
        for (Station s : stations) {
            s.setProjectId(null);
            stationMapper.updateById(s);
        }

        projectMapper.deleteById(id);
        projectMemberMapper.delete(
                new LambdaQueryWrapper<ProjectMember>().eq(ProjectMember::getProjectId, id));
    }
}
