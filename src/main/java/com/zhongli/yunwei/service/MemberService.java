package com.zhongli.yunwei.service;

import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.entity.Member;
import com.zhongli.yunwei.entity.SysUser;
import com.zhongli.yunwei.entity.DeviceMember;
import com.zhongli.yunwei.entity.ProjectMember;
import com.zhongli.yunwei.entity.StationMember;
import com.zhongli.yunwei.entity.Task;
import com.zhongli.yunwei.mapper.DeviceMemberMapper;
import com.zhongli.yunwei.mapper.MemberMapper;
import com.zhongli.yunwei.mapper.ProjectMemberMapper;
import com.zhongli.yunwei.mapper.StationMemberMapper;
import com.zhongli.yunwei.mapper.SysUserMapper;
import com.zhongli.yunwei.mapper.TaskMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
public class MemberService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    @Autowired
    private MemberMapper memberMapper;

    @Autowired
    private SysUserMapper sysUserMapper;
    @Autowired private StationMemberMapper stationMemberMapper;
    @Autowired private DeviceMemberMapper deviceMemberMapper;
    @Autowired private ProjectMemberMapper projectMemberMapper;
    @Autowired private TaskMapper taskMapper;

    public PageResult<Member> list(String keyword, int page, int size) {
        return list(keyword, null, "admin", page, size);
    }

    public PageResult<Member> list(String keyword, Long userId, String role, int page, int size) {
        LambdaQueryWrapper<Member> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isEmpty()) {
            wrapper.like(Member::getName, keyword);
        }
        if ("user".equals(role)) wrapper.eq(Member::getUserId, userId);
        wrapper.orderByDesc(Member::getCreatedAt);
        Page<Member> result = memberMapper.selectPage(new Page<>(page, size), wrapper);
        fillUsernames(result.getRecords());
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    public List<Member> listAll() {
        return listAll(null, "admin");
    }

    public List<Member> listAll(Long userId, String role) {
        LambdaQueryWrapper<Member> wrapper = new LambdaQueryWrapper<Member>().orderByAsc(Member::getName);
        if ("user".equals(role)) wrapper.eq(Member::getUserId, userId);
        List<Member> members = memberMapper.selectList(wrapper);
        fillUsernames(members);
        return members;
    }

    public Member getById(Long id) {
        Member member = memberMapper.selectById(id);
        fillUsernames(member == null ? List.of() : List.of(member));
        return member;
    }

    public void create(Member member) {
        String role = roleForPosition(member.getPosition());

        // Create sys_user account if username provided
        if (member.getUsername() != null && !member.getUsername().isEmpty()) {
            SysUser user = new SysUser();
            user.setUsername(member.getUsername());
            String password = member.getPassword() != null && !member.getPassword().isEmpty()
                    ? member.getPassword() : generateRandomPassword();
            user.setPassword(BCrypt.hashpw(password));
            user.setRealName(member.getName());
            user.setRole(role);
            sysUserMapper.insert(user);
            member.setUserId(user.getId());
        }

        memberMapper.insert(member);
    }

    public void update(Member member) {
        String targetRole = roleForPosition(member.getPosition());
        ensureRoleTransferAllowed(member.getId(), targetRole);
        if (member.getUserId() != null) {
            SysUser user = sysUserMapper.selectById(member.getUserId());
            if (user != null) {
                if (member.getUsername() != null && !member.getUsername().isEmpty()) {
                    user.setUsername(member.getUsername());
                }
                user.setRealName(member.getName());
                if (member.getPassword() != null && !member.getPassword().isEmpty()) {
                    user.setPassword(BCrypt.hashpw(member.getPassword()));
                }
                user.setRole(targetRole);
                sysUserMapper.updateById(user);
            }
        } else if (member.getUsername() != null && !member.getUsername().isEmpty()) {
            String password = member.getPassword() != null && !member.getPassword().isEmpty()
                    ? member.getPassword() : generateRandomPassword();
            SysUser user = new SysUser();
            user.setUsername(member.getUsername());
            user.setPassword(BCrypt.hashpw(password));
            user.setRealName(member.getName());
            user.setRole(targetRole);
            sysUserMapper.insert(user);
            member.setUserId(user.getId());
        }
        memberMapper.updateById(member);
    }

    private String generateRandomPassword() {
        byte[] bytes = new byte[12];
        SECURE_RANDOM.nextBytes(bytes);
        String password = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        log.warn("为用户 {} 生成了随机密码，请立即修改", password);
        return password;
    }

    public void delete(Long id) {
        Member member = memberMapper.selectById(id);
        if (member == null) return;
        long stationCount = stationMemberMapper.selectCount(new LambdaQueryWrapper<StationMember>()
                .eq(StationMember::getMemberId, id));
        long deviceCount = deviceMemberMapper.selectCount(new LambdaQueryWrapper<DeviceMember>()
                .eq(DeviceMember::getMemberId, id));
        long projectCount = projectMemberMapper.selectCount(new LambdaQueryWrapper<ProjectMember>()
                .eq(ProjectMember::getMemberId, id));
        long openTasks = member.getUserId() == null ? 0 : taskMapper.selectCount(new LambdaQueryWrapper<Task>()
                .eq(Task::getAssigneeId, member.getUserId())
                .notIn(Task::getStatus, "completed", "approved"));
        if (stationCount + deviceCount + projectCount + openTasks > 0) {
            throw new IllegalArgumentException("该人员仍有关联项目、责任范围或未完成任务，请先完成交接");
        }
        memberMapper.deleteById(id);
        if (member.getUserId() != null) sysUserMapper.deleteById(member.getUserId());
    }

    private String roleForPosition(String position) {
        return switch (position == null ? "" : position) {
            case "运维主管" -> "admin";
            case "数据分析人员" -> "analyst";
            case "运维工程师" -> "user";
            default -> throw new IllegalArgumentException("不支持的人员职位");
        };
    }

    private void ensureRoleTransferAllowed(Long memberId, String targetRole) {
        if (memberId == null || "user".equals(targetRole)) return;
        Member existing = memberMapper.selectById(memberId);
        if (existing == null) return;
        long responsibilities = stationMemberMapper.selectCount(new LambdaQueryWrapper<StationMember>()
                .eq(StationMember::getMemberId, memberId))
                + deviceMemberMapper.selectCount(new LambdaQueryWrapper<DeviceMember>()
                .eq(DeviceMember::getMemberId, memberId));
        long openTasks = existing.getUserId() == null ? 0 : taskMapper.selectCount(
                new LambdaQueryWrapper<Task>()
                        .eq(Task::getAssigneeId, existing.getUserId())
                        .notIn(Task::getStatus, "completed", "approved"));
        if (responsibilities + openTasks > 0) {
            throw new IllegalArgumentException("该人员仍是运维负责人或有未完成任务，请先交接后再变更角色");
        }
    }

    private void fillUsernames(List<Member> members) {
        Set<Long> userIds = members.stream().map(Member::getUserId)
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        if (userIds.isEmpty()) return;
        java.util.Map<Long, SysUser> users = sysUserMapper.selectBatchIds(userIds).stream()
                .collect(java.util.stream.Collectors.toMap(SysUser::getId, user -> user));
        for (Member member : members) {
            SysUser user = users.get(member.getUserId());
            if (user != null) member.setUsername(user.getUsername());
        }
    }
}
