package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceMember;
import com.zhongli.yunwei.entity.Member;
import com.zhongli.yunwei.entity.StationMember;
import com.zhongli.yunwei.entity.SysUser;
import com.zhongli.yunwei.mapper.DeviceMapper;
import com.zhongli.yunwei.mapper.DeviceMemberMapper;
import com.zhongli.yunwei.mapper.MemberMapper;
import com.zhongli.yunwei.mapper.StationMemberMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
public class ResponsibilityService {

    @Autowired private MemberMapper memberMapper;
    @Autowired private SysUserMapper userMapper;
    @Autowired private DeviceMapper deviceMapper;
    @Autowired private StationMemberMapper stationMemberMapper;
    @Autowired private DeviceMemberMapper deviceMemberMapper;

    public void validateOwners(Collection<Long> memberIds, Long primaryMemberId) {
        Set<Long> uniqueIds = memberIds == null ? Set.of() : new LinkedHashSet<>(memberIds);
        if (primaryMemberId != null && !uniqueIds.contains(primaryMemberId)) {
            throw new IllegalArgumentException("主要负责人必须包含在负责人列表中");
        }
        for (Long memberId : uniqueIds) {
            Member member = memberMapper.selectById(memberId);
            if (member == null || member.getUserId() == null) {
                throw new IllegalArgumentException("负责人必须绑定登录账号");
            }
            validateAssignee(member.getUserId());
        }
    }

    public SysUser validateAssignee(Long userId) {
        if (userId == null) throw new IllegalArgumentException("任务必须指定执行人");
        SysUser user = userMapper.selectById(userId);
        if (user == null || !"user".equals(user.getRole())) {
            throw new IllegalArgumentException("执行人必须是有效的运维执行人账号");
        }
        return user;
    }

    public Long resolveAssignee(Long deviceId, Long stationId, Long requestedUserId) {
        if (requestedUserId != null) return validateAssignee(requestedUserId).getId();

        if (deviceId != null) {
            Device device = deviceMapper.selectById(deviceId);
            if (device == null) throw new IllegalArgumentException("设备不存在");
            List<DeviceMember> links = deviceMemberMapper.selectList(new LambdaQueryWrapper<DeviceMember>()
                    .eq(DeviceMember::getDeviceId, deviceId));
            if (!links.isEmpty()) {
                Long resolved = resolveOwners(links.stream()
                        .map(link -> new OwnerLink(link.getMemberId(), Boolean.TRUE.equals(link.getIsPrimary())))
                        .toList());
                if (resolved != null) return resolved;
                throw new IllegalArgumentException("设备存在多名负责人，请明确选择执行人或设置主要负责人");
            }
            stationId = device.getStationId();
        }
        if (stationId != null) {
            List<StationMember> links = stationMemberMapper.selectList(new LambdaQueryWrapper<StationMember>()
                    .eq(StationMember::getStationId, stationId));
            if (!links.isEmpty()) {
                Long resolved = resolveOwners(links.stream()
                        .map(link -> new OwnerLink(link.getMemberId(), Boolean.TRUE.equals(link.getIsPrimary())))
                        .toList());
                if (resolved != null) return resolved;
                throw new IllegalArgumentException("站点存在多名负责人，请明确选择执行人或设置主要负责人");
            }
        }
        throw new IllegalArgumentException("未找到唯一负责人，请明确选择执行人");
    }

    public Long resolveDeviceOwners(Long deviceId) {
        if (deviceId == null) return null;
        List<DeviceMember> links = deviceMemberMapper.selectList(new LambdaQueryWrapper<DeviceMember>()
                .eq(DeviceMember::getDeviceId, deviceId));
        List<OwnerLink> owners = links.stream()
                .map(link -> new OwnerLink(link.getMemberId(), Boolean.TRUE.equals(link.getIsPrimary())))
                .toList();
        return resolveOwners(owners);
    }

    public Long resolveStationOwners(Long stationId) {
        if (stationId == null) return null;
        List<StationMember> links = stationMemberMapper.selectList(new LambdaQueryWrapper<StationMember>()
                .eq(StationMember::getStationId, stationId));
        List<OwnerLink> owners = links.stream()
                .map(link -> new OwnerLink(link.getMemberId(), Boolean.TRUE.equals(link.getIsPrimary())))
                .toList();
        return resolveOwners(owners);
    }

    private Long resolveOwners(List<OwnerLink> links) {
        List<ResolvedOwner> valid = new ArrayList<>();
        for (OwnerLink link : links) {
            Member member = memberMapper.selectById(link.memberId());
            if (member == null || member.getUserId() == null) continue;
            SysUser user = userMapper.selectById(member.getUserId());
            if (user != null && "user".equals(user.getRole())) {
                valid.add(new ResolvedOwner(user.getId(), link.primary()));
            }
        }
        return valid.stream().filter(ResolvedOwner::primary).map(ResolvedOwner::userId).findFirst()
                .orElseGet(() -> valid.size() == 1 ? valid.get(0).userId() : null);
    }

    private record OwnerLink(Long memberId, boolean primary) { }
    private record ResolvedOwner(Long userId, boolean primary) { }
}
