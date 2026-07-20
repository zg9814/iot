package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.service.FactorService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/factor")
public class FactorController {

    @Autowired
    private FactorService factorService;

    @GetMapping("/list")
    public Result<PageResult<Factor>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String deviceType,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Result.ok(factorService.list(keyword, deviceType, page, size));
    }

    @GetMapping("/all")
    public Result<List<Factor>> listAll() {
        return Result.ok(factorService.listAll());
    }

    @GetMapping("/type/{deviceType}")
    public Result<List<Factor>> listByDeviceType(@PathVariable String deviceType) {
        return Result.ok(factorService.listByDeviceType(deviceType));
    }

    @GetMapping("/{id}")
    public Result<Factor> getById(@PathVariable Long id) {
        return Result.ok(factorService.getById(id));
    }

    @PostMapping
    public Result<?> create(@RequestBody Factor factor) {
        factorService.create(factor);
        return Result.ok();
    }

    @PutMapping("/{id}")
    public Result<?> update(@PathVariable Long id, @RequestBody Factor factor) {
        factor.setId(id);
        factorService.update(factor);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<?> delete(@PathVariable Long id) {
        factorService.delete(id);
        return Result.ok();
    }
}
