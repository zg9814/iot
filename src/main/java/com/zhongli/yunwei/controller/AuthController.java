package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.service.AuthService;
import com.zhongli.yunwei.service.CaptchaService;
import jakarta.servlet.http.Cookie;
import com.zhongli.yunwei.entity.SysUser;
import com.zhongli.yunwei.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Autowired
    private AuthService authService;
    @Autowired
    private CaptchaService captchaService;
    @Autowired
    private SysUserMapper sysUserMapper;

    @GetMapping("/captcha")
    public Result<?> captcha() {
        return Result.ok(captchaService.generate());
    }

    @PostMapping("/login")
    public Result<?> login(@RequestBody Map<String, String> body, HttpServletResponse response) {
        try {
            if (!captchaService.validate(body.get("captchaKey"), body.get("captchaCode"))) {
                return Result.error("验证码错误或已过期");
            }
            Map<String, Object> result = authService.login(body.get("username"), body.get("password"));
            String token = (String) result.get("token");

            Cookie cookie = new Cookie("auth_token", token);
            cookie.setHttpOnly(true);
            cookie.setSecure(false);
            cookie.setPath("/");
            cookie.setMaxAge(86400);
            cookie.setAttribute("SameSite", "Lax");
            response.addCookie(cookie);

            return Result.ok(result);
        } catch (RuntimeException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/me")
    public Result<?> me(HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        String username = (String) request.getAttribute("username");
        String role = (String) request.getAttribute("role");
        if (userId == null) {
            return Result.error("未登录");
        }
        SysUser user = sysUserMapper.selectById(userId);
        Map<String, Object> data = new HashMap<>();
        data.put("userId", userId);
        data.put("username", username);
        data.put("realName", user != null ? user.getRealName() : username);
        data.put("role", role);
        return Result.ok(data);
    }

    @PostMapping("/logout")
    public Result<?> logout(HttpServletResponse response) {
        Cookie cookie = new Cookie("auth_token", "");
        cookie.setHttpOnly(true);
        cookie.setSecure(false);
        cookie.setPath("/");
        cookie.setMaxAge(0);
        cookie.setAttribute("SameSite", "Lax");
        response.addCookie(cookie);
        return Result.ok();
    }

    @PostMapping("/register")
    public Result<?> register(@RequestBody Map<String, String> body, HttpServletRequest request) {
        String currentRole = (String) request.getAttribute("role");
        if (!"admin".equals(currentRole)) {
            return Result.error("仅系统管理员可创建新账号");
        }
        try {
            authService.register(body.get("username"), body.get("password"),
                    body.get("realName"), body.get("role"));
            return Result.ok();
        } catch (RuntimeException e) {
            return Result.error(e.getMessage());
        }
    }
}
