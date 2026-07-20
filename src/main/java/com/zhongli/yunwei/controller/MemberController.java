package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.common.ForbiddenException;
import com.zhongli.yunwei.entity.Member;
import com.zhongli.yunwei.service.MemberService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/member")
public class MemberController {

    @Autowired
    private MemberService memberService;

    @GetMapping("/list")
    public Result<PageResult<Member>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpServletRequest request) {
        return Result.ok(memberService.list(keyword, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"), page, size));
    }

    @GetMapping("/all")
    public Result<List<Member>> listAll(HttpServletRequest request) {
        return Result.ok(memberService.listAll((Long) request.getAttribute("userId"),
                (String) request.getAttribute("role")));
    }

    @GetMapping("/{id}")
    public Result<Member> getById(@PathVariable Long id, HttpServletRequest request) {
        Member member = memberService.getById(id);
        if ("user".equals(request.getAttribute("role")) && member != null
                && !java.util.Objects.equals(member.getUserId(), request.getAttribute("userId"))) {
            throw new ForbiddenException("只能查看自己的人员档案");
        }
        return Result.ok(member);
    }

    @PostMapping
    public Result<?> create(@RequestBody Member member) {
        memberService.create(member);
        return Result.ok();
    }

    @PutMapping("/{id}")
    public Result<?> update(@PathVariable Long id, @RequestBody Member member) {
        member.setId(id);
        memberService.update(member);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<?> delete(@PathVariable Long id) {
        memberService.delete(id);
        return Result.ok();
    }
}
