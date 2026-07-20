package com.zhongli.yunwei.service;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class ResponsibilityServiceTest {
    @Mock private MemberMapper memberMapper;
    @Mock private SysUserMapper userMapper;
    @Mock private DeviceMapper deviceMapper;
    @Mock private StationMemberMapper stationMemberMapper;
    @Mock private DeviceMemberMapper deviceMemberMapper;
    @InjectMocks private ResponsibilityService service;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    void devicePrimaryOwnerTakesPriority() {
        DeviceMember normal = link(10L, false);
        DeviceMember primary = link(11L, true);
        when(deviceMemberMapper.selectList(any())).thenReturn(List.of(normal, primary));
        when(memberMapper.selectById(10L)).thenReturn(member(10L, 100L));
        when(memberMapper.selectById(11L)).thenReturn(member(11L, 101L));
        when(userMapper.selectById(100L)).thenReturn(user(100L, "user"));
        when(userMapper.selectById(101L)).thenReturn(user(101L, "user"));

        assertEquals(101L, service.resolveDeviceOwners(3L));
    }

    @Test
    void stationOwnerIsUsedWhenDeviceHasNoOwner() {
        Device device = new Device();
        device.setId(3L);
        device.setStationId(4L);
        StationMember stationOwner = new StationMember();
        stationOwner.setMemberId(12L);
        stationOwner.setIsPrimary(true);
        when(deviceMapper.selectById(3L)).thenReturn(device);
        when(deviceMemberMapper.selectList(any())).thenReturn(List.of());
        when(stationMemberMapper.selectList(any())).thenReturn(List.of(stationOwner));
        when(memberMapper.selectById(12L)).thenReturn(member(12L, 102L));
        when(userMapper.selectById(102L)).thenReturn(user(102L, "user"));

        assertEquals(102L, service.resolveAssignee(3L, null, null));
    }

    @Test
    void onlyOrdinaryDeviceOwnerCanBeAssignedAutomatically() {
        when(deviceMemberMapper.selectList(any())).thenReturn(List.of(link(10L, false)));
        when(memberMapper.selectById(10L)).thenReturn(member(10L, 100L));
        when(userMapper.selectById(100L)).thenReturn(user(100L, "user"));

        assertEquals(100L, service.resolveDeviceOwners(3L));
    }

    @Test
    void multipleDeviceOwnersWithoutPrimaryRequireExplicitSelection() {
        Device device = new Device();
        device.setId(3L);
        device.setStationId(4L);
        when(deviceMapper.selectById(3L)).thenReturn(device);
        when(deviceMemberMapper.selectList(any())).thenReturn(List.of(
                link(10L, false), link(11L, false)));
        when(memberMapper.selectById(10L)).thenReturn(member(10L, 100L));
        when(memberMapper.selectById(11L)).thenReturn(member(11L, 101L));
        when(userMapper.selectById(100L)).thenReturn(user(100L, "user"));
        when(userMapper.selectById(101L)).thenReturn(user(101L, "user"));

        assertThrows(IllegalArgumentException.class,
                () -> service.resolveAssignee(3L, 4L, null));
    }

    @Test
    void analystCannotBeTaskAssignee() {
        when(userMapper.selectById(20L)).thenReturn(user(20L, "analyst"));

        assertThrows(IllegalArgumentException.class, () -> service.validateAssignee(20L));
    }

    private DeviceMember link(Long memberId, boolean primary) {
        DeviceMember link = new DeviceMember();
        link.setMemberId(memberId);
        link.setIsPrimary(primary);
        return link;
    }

    private Member member(Long id, Long userId) {
        Member member = new Member();
        member.setId(id);
        member.setUserId(userId);
        return member;
    }

    private SysUser user(Long id, String role) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setRole(role);
        return user;
    }
}
