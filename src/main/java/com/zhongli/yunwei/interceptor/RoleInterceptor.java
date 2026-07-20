package com.zhongli.yunwei.interceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class RoleInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String role = (String) request.getAttribute("role");
        String method = request.getMethod();
        String uri = request.getRequestURI();

        if ("admin".equals(role)) {
            return true;
        }

        if ("GET".equalsIgnoreCase(method)) {
            return true;
        }

        if ("analyst".equals(role)) {
            boolean canCreateTask = "POST".equalsIgnoreCase(method) && (
                    "/api/task".equals(uri)
                            || "/api/task/from-quality".equals(uri)
                            || uri.matches("/api/alarm/\\d+/task")
                            || uri.matches("/api/qc/record/\\d+/task"));
            boolean canExportTasks = "POST".equalsIgnoreCase(method)
                    && "/api/task/export-batch".equals(uri);
            if (canCreateTask || canExportTasks) return true;
            return deny(response, "数据分析人员仅可查看、导出和创建工单");
        }

        if (!"user".equals(role)) {
            return deny(response, "无操作权限，请联系管理员");
        }

        if ("POST".equalsIgnoreCase(method) && (
                "/api/task".equals(uri)
                        || "/api/task/export-batch".equals(uri)
                        || uri.matches("/api/task/\\d+/(execute|resubmit|upload)"))) {
            return true;
        }

        // Inventory consumption is an operator workflow; master-data writes remain admin-only.
        if ("POST".equalsIgnoreCase(method)
                && uri.startsWith("/api/material/")
                && uri.endsWith("/transaction")) {
            return true;
        }

        // Trained operators can submit QC evidence; records are append-only.
        if ("POST".equalsIgnoreCase(method) && "/api/qc/record".equals(uri)) {
            return true;
        }

        // Operators handle and resolve alarms; task creation and destructive actions remain admin-only.
        if ("POST".equalsIgnoreCase(method)
                && uri.matches("/api/alarm/\\d+/(handle|resolve)")) {
            return true;
        }

        // Operational ledgers are append-only workflows for trained operators.
        if ("POST".equalsIgnoreCase(method) && uri.startsWith("/api/ledger/")
                && !uri.endsWith("/capacity")
                && !uri.matches("/api/ledger/parameter/\\d+/review")
                && !uri.matches("/api/ledger/operation/\\d+/(review|filing)")
                && !uri.matches("/api/ledger/operation/supplementary/\\d+/review")
                && !uri.matches("/api/ledger/backup/\\d+/verify")) {
            return true;
        }

        return deny(response, "无操作权限，请联系管理员");
    }

    private boolean deny(HttpServletResponse response, String message) throws Exception {
        response.setStatus(403);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":403,\"msg\":\"" + message + "\"}");
        return false;
    }
}
