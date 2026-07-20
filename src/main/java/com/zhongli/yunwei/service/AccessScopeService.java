package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhongli.yunwei.common.ForbiddenException;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceMember;
import com.zhongli.yunwei.entity.Member;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.entity.StationMember;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.DeviceMemberMapper;
import com.zhongli.yunwei.mapper.MemberMapper;
import com.zhongli.yunwei.mapper.StationMapper;
import com.zhongli.yunwei.mapper.StationMemberMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AccessScopeService {

    @Autowired private MemberMapper memberMapper;
    @Autowired private StationMemberMapper stationMemberMapper;
    @Autowired private DeviceMemberMapper deviceMemberMapper;
    @Autowired private StationMapper stationMapper;
    @Autowired private DeviceMapper deviceMapper;

    public boolean isGlobal(String role) {
        return "admin".equals(role) || "analyst".equals(role);
    }

    public Member memberForUser(Long userId) {
        if (userId == null) return null;
        return memberMapper.selectOne(new LambdaQueryWrapper<Member>()
                .eq(Member::getUserId, userId)
                .last("LIMIT 1"));
    }

    public Set<Long> stationIds(Long userId, String role) {
        if (isGlobal(role)) return null;
        Member member = memberForUser(userId);
        if (member == null) return Set.of();

        Set<Long> ids = stationMemberMapper.selectList(new LambdaQueryWrapper<StationMember>()
                        .eq(StationMember::getMemberId, member.getId()))
                .stream().map(StationMember::getStationId).collect(Collectors.toCollection(HashSet::new));

        Set<Long> directDeviceIds = directDeviceIds(member.getId());
        if (!directDeviceIds.isEmpty()) {
            deviceMapper.selectBatchIds(directDeviceIds).stream()
                    .map(Device::getStationId).filter(Objects::nonNull).forEach(ids::add);
        }
        return ids;
    }

    public Set<Long> deviceIds(Long userId, String role) {
        if (isGlobal(role)) return null;
        Member member = memberForUser(userId);
        if (member == null) return Set.of();

        Set<Long> ids = directDeviceIds(member.getId());
        Set<Long> stations = stationMemberMapper.selectList(new LambdaQueryWrapper<StationMember>()
                        .eq(StationMember::getMemberId, member.getId()))
                .stream().map(StationMember::getStationId).collect(Collectors.toSet());
        if (!stations.isEmpty()) {
            deviceMapper.selectList(new LambdaQueryWrapper<Device>().in(Device::getStationId, stations))
                    .stream().map(Device::getId).forEach(ids::add);
        }
        return ids;
    }

    public Set<Long> projectIds(Long userId, String role) {
        if (isGlobal(role)) return null;
        Set<Long> stationIds = stationIds(userId, role);
        if (stationIds == null || stationIds.isEmpty()) return Set.of();
        return stationMapper.selectBatchIds(stationIds).stream()
                .map(Station::getProjectId).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    public boolean canAccessStation(Long stationId, Long userId, String role) {
        if (stationId == null || isGlobal(role)) return true;
        return stationIds(userId, role).contains(stationId);
    }

    public boolean canAccessDevice(Long deviceId, Long userId, String role) {
        if (deviceId == null || isGlobal(role)) return true;
        return deviceIds(userId, role).contains(deviceId);
    }

    public boolean canAccessProject(Long projectId, Long userId, String role) {
        if (projectId == null || isGlobal(role)) return true;
        return projectIds(userId, role).contains(projectId);
    }

    public void requireStation(Long stationId, Long userId, String role) {
        if (!canAccessStation(stationId, userId, role)) {
            throw new ForbiddenException("无权访问该站点");
        }
    }

    public void requireDevice(Long deviceId, Long userId, String role) {
        if (!canAccessDevice(deviceId, userId, role)) {
            throw new ForbiddenException("无权访问该设备");
        }
    }

    public void requireProject(Long projectId, Long userId, String role) {
        if (!canAccessProject(projectId, userId, role)) {
            throw new ForbiddenException("无权访问该项目");
        }
    }

    private Set<Long> directDeviceIds(Long memberId) {
        List<DeviceMember> links = deviceMemberMapper.selectList(new LambdaQueryWrapper<DeviceMember>()
                .eq(DeviceMember::getMemberId, memberId));
        return links.stream().map(DeviceMember::getDeviceId)
                .collect(Collectors.toCollection(HashSet::new));
    }
}
