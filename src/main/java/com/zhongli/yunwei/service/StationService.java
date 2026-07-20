package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.entity.Project;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.entity.StationMember;
import com.zhongli.yunwei.mapper.ProjectMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.StationMemberMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class StationService {

    @Autowired
    private StationMapper stationMapper;
    @Autowired
    private ProjectMapper projectMapper;
    @Autowired
    private StationMemberMapper stationMemberMapper;
    @Autowired
    private AccessScopeService accessScopeService;
    @Autowired
    private ResponsibilityService responsibilityService;

    public PageResult<Station> list(String keyword, Long userId, String role, int page, int size) {
        LambdaQueryWrapper<Station> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isEmpty()) {
            wrapper.like(Station::getName, keyword);
        }
        Set<Long> stationIds = accessScopeService.stationIds(userId, role);
        if (stationIds != null) {
            if (stationIds.isEmpty()) wrapper.eq(Station::getId, -1L);
            else wrapper.in(Station::getId, stationIds);
        }
        wrapper.orderByDesc(Station::getCreatedAt);
        Page<Station> result = stationMapper.selectPage(new Page<>(page, size), wrapper);
        fillProjectName(result.getRecords());
        fillEngineers(result.getRecords());
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    public PageResult<Station> list(String keyword, int page, int size) {
        return list(keyword, null, "admin", page, size);
    }

    public List<Station> listAll(Long userId, String role) {
        LambdaQueryWrapper<Station> wrapper = new LambdaQueryWrapper<Station>()
                .orderByAsc(Station::getName);
        Set<Long> stationIds = accessScopeService.stationIds(userId, role);
        if (stationIds != null) {
            if (stationIds.isEmpty()) wrapper.eq(Station::getId, -1L);
            else wrapper.in(Station::getId, stationIds);
        }
        List<Station> stations = stationMapper.selectList(wrapper);
        fillProjectName(stations);
        fillEngineers(stations);
        return stations;
    }

    public List<Station> listAll() {
        return listAll(null, "admin");
    }

    public Station getById(Long id, Long userId, String role) {
        accessScopeService.requireStation(id, userId, role);
        Station station = stationMapper.selectById(id);
        if (station != null) {
            if (station.getProjectId() != null) {
                Project project = projectMapper.selectById(station.getProjectId());
                if (project != null) {
                    station.setProjectName(project.getName());
                }
            }
            List<StationMember> sms = stationMemberMapper.selectList(
                    new LambdaQueryWrapper<StationMember>().eq(StationMember::getStationId, id));
            station.setEngineerIds(sms.stream().map(StationMember::getMemberId).collect(Collectors.toList()));
            sms.stream().filter(sm -> Boolean.TRUE.equals(sm.getIsPrimary())).findFirst()
                    .ifPresent(sm -> station.setPrimaryEngineerId(sm.getMemberId()));
        }
        return station;
    }

    public Station getById(Long id) {
        return getById(id, null, "admin");
    }

    @Transactional
    public void create(Station station) {
        responsibilityService.validateOwners(station.getEngineerIds(), station.getPrimaryEngineerId());
        stationMapper.insert(station);
        saveEngineers(station);
    }

    @Transactional
    public void update(Station station) {
        responsibilityService.validateOwners(station.getEngineerIds(), station.getPrimaryEngineerId());
        stationMapper.updateById(station);
        stationMemberMapper.delete(
                new LambdaQueryWrapper<StationMember>().eq(StationMember::getStationId, station.getId()));
        saveEngineers(station);
    }

    public void delete(Long id) {
        stationMemberMapper.delete(
                new LambdaQueryWrapper<StationMember>().eq(StationMember::getStationId, id));
        stationMapper.deleteById(id);
    }

    private void saveEngineers(Station station) {
        if (station.getEngineerIds() != null && !station.getEngineerIds().isEmpty()) {
            for (Long memberId : new LinkedHashSet<>(station.getEngineerIds())) {
                StationMember sm = new StationMember();
                sm.setStationId(station.getId());
                sm.setMemberId(memberId);
                sm.setIsPrimary(Objects.equals(memberId, station.getPrimaryEngineerId()));
                stationMemberMapper.insert(sm);
            }
        }
    }

    private void fillEngineers(List<Station> stations) {
        if (stations == null || stations.isEmpty()) return;
        Set<Long> stationIds = stations.stream().map(Station::getId).collect(Collectors.toSet());
        Map<Long, List<StationMember>> links = stationMemberMapper.selectList(
                        new LambdaQueryWrapper<StationMember>().in(StationMember::getStationId, stationIds))
                .stream().collect(Collectors.groupingBy(StationMember::getStationId));
        for (Station station : stations) {
            List<StationMember> owners = links.getOrDefault(station.getId(), List.of());
            station.setEngineerIds(owners.stream().map(StationMember::getMemberId).toList());
            owners.stream().filter(owner -> Boolean.TRUE.equals(owner.getIsPrimary())).findFirst()
                    .ifPresent(owner -> station.setPrimaryEngineerId(owner.getMemberId()));
        }
    }

    private void fillProjectName(List<Station> stations) {
        if (stations == null || stations.isEmpty()) return;
        Set<Long> projectIds = stations.stream()
                .map(Station::getProjectId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (projectIds.isEmpty()) return;

        Map<Long, String> nameMap = new HashMap<>();
        projectMapper.selectBatchIds(projectIds)
                .forEach(p -> nameMap.put(p.getId(), p.getName()));

        for (Station station : stations) {
            if (station.getProjectId() != null) {
                station.setProjectName(nameMap.get(station.getProjectId()));
            }
        }
    }
}
