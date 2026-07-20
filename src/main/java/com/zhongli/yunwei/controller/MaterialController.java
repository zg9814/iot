package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.dto.MaterialTransactionRequest;
import com.zhongli.yunwei.entity.MaterialItem;
import com.zhongli.yunwei.entity.MaterialTransaction;
import com.zhongli.yunwei.service.MaterialService;
import com.zhongli.yunwei.service.AccessScopeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/material")
public class MaterialController {
    @Autowired
    private MaterialService materialService;
    @Autowired
    private AccessScopeService accessScopeService;

    @GetMapping("/list")
    public Result<PageResult<MaterialItem>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long stationId,
            @RequestParam(required = false) Long deviceId,
            @RequestParam(defaultValue = "false") boolean includeDisabled,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return Result.ok(materialService.list(keyword, category, status, stationId, deviceId,
                includeDisabled,
                accessScopeService.stationIds((Long) request.getAttribute("userId"),
                        (String) request.getAttribute("role")),
                accessScopeService.deviceIds((Long) request.getAttribute("userId"),
                        (String) request.getAttribute("role")), page, size));
    }

    @GetMapping("/summary")
    public Result<Map<String, Long>> summary(HttpServletRequest request) {
        return Result.ok(materialService.summary(
                accessScopeService.stationIds((Long) request.getAttribute("userId"),
                        (String) request.getAttribute("role")),
                accessScopeService.deviceIds((Long) request.getAttribute("userId"),
                        (String) request.getAttribute("role"))));
    }

    @GetMapping("/{id}")
    public Result<MaterialItem> get(@PathVariable Long id, HttpServletRequest request) {
        MaterialItem item = materialService.getById(id);
        requireItem(item, request);
        return Result.ok(item);
    }

    @PostMapping
    public Result<MaterialItem> create(@RequestBody MaterialItem item, HttpServletRequest request) {
        return Result.ok(materialService.create(item, (Long) request.getAttribute("userId")));
    }

    @PutMapping("/{id}")
    public Result<MaterialItem> update(@PathVariable Long id, @RequestBody MaterialItem item) {
        return Result.ok(materialService.update(id, item));
    }

    @DeleteMapping("/{id}")
    public Result<?> disable(@PathVariable Long id) {
        materialService.disable(id);
        return Result.ok();
    }

    @PostMapping("/{id}/transaction")
    public Result<MaterialTransaction> transact(@PathVariable Long id,
                                                 @RequestBody MaterialTransactionRequest body,
                                                 HttpServletRequest request) {
        requireItem(materialService.getById(id), request);
        return Result.ok(materialService.transact(id, body, (Long) request.getAttribute("userId")));
    }

    @GetMapping("/{id}/transactions")
    public Result<List<MaterialTransaction>> transactions(@PathVariable Long id, HttpServletRequest request) {
        requireItem(materialService.getById(id), request);
        return Result.ok(materialService.transactions(id));
    }

    private void requireItem(MaterialItem item, HttpServletRequest request) {
        Long userId = (Long) request.getAttribute("userId");
        String role = (String) request.getAttribute("role");
        if (item.getDeviceId() != null) accessScopeService.requireDevice(item.getDeviceId(), userId, role);
        else accessScopeService.requireStation(item.getStationId(), userId, role);
    }
}
