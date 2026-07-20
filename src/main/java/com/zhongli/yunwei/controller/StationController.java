package com.zhongli.yunwei.controller;

import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.common.Result;
import com.zhongli.yunwei.entity.Station;
import com.zhongli.yunwei.service.StationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/station")
public class StationController {

    @Autowired
    private StationService stationService;

    @GetMapping("/list")
    public Result<PageResult<Station>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpServletRequest request) {
        return Result.ok(stationService.list(keyword, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role"), page, size));
    }

    @GetMapping("/all")
    public Result<List<Station>> listAll(HttpServletRequest request) {
        return Result.ok(stationService.listAll((Long) request.getAttribute("userId"),
                (String) request.getAttribute("role")));
    }

    @GetMapping("/{id}")
    public Result<Station> getById(@PathVariable Long id, HttpServletRequest request) {
        return Result.ok(stationService.getById(id, (Long) request.getAttribute("userId"),
                (String) request.getAttribute("role")));
    }

    @PostMapping
    public Result<?> create(@RequestBody Station station) {
        stationService.create(station);
        return Result.ok();
    }

    @PutMapping("/{id}")
    public Result<?> update(@PathVariable Long id, @RequestBody Station station) {
        station.setId(id);
        stationService.update(station);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<?> delete(@PathVariable Long id) {
        stationService.delete(id);
        return Result.ok();
    }
}
