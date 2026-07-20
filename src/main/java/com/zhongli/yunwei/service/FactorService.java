package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhongli.yunwei.common.PageResult;
import com.zhongli.yunwei.entity.Factor;
import com.zhongli.yunwei.mapper.FactorMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class FactorService {

    @Autowired
    private FactorMapper factorMapper;
    @Autowired
    private DeviceDataService deviceDataService;

    public PageResult<Factor> list(String keyword, String deviceType, int page, int size) {
        LambdaQueryWrapper<Factor> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isEmpty()) {
            wrapper.like(Factor::getName, keyword).or().like(Factor::getCode, keyword);
        }
        if (deviceType != null && !deviceType.isEmpty()) {
            wrapper.eq(Factor::getDeviceType, deviceType);
        }
        wrapper.orderByAsc(Factor::getSortOrder);
        Page<Factor> result = factorMapper.selectPage(new Page<>(page, size), wrapper);
        return new PageResult<>(result.getTotal(), result.getRecords());
    }

    public List<Factor> listAll() {
        return factorMapper.selectList(new LambdaQueryWrapper<Factor>()
                .eq(Factor::getEnabled, 1).orderByAsc(Factor::getSortOrder));
    }

    public List<Factor> listByDeviceType(String deviceType) {
        return factorMapper.selectList(new LambdaQueryWrapper<Factor>()
                .eq(Factor::getDeviceType, deviceType)
                .eq(Factor::getEnabled, 1)
                .orderByAsc(Factor::getSortOrder));
    }

    public Factor getById(Long id) {
        return factorMapper.selectById(id);
    }

    public Factor getByCode(String code) {
        return factorMapper.selectOne(
                new LambdaQueryWrapper<Factor>().eq(Factor::getCode, code));
    }

    public void create(Factor factor) {
        Factor existing = factorMapper.selectOne(
                new LambdaQueryWrapper<Factor>().eq(Factor::getCode, factor.getCode()));
        if (existing != null) {
            throw new IllegalArgumentException("因子编码已存在");
        }
        factorMapper.insert(factor);
        deviceDataService.invalidateFactorCache();
    }

    public void update(Factor factor) {
        factorMapper.updateById(factor);
        deviceDataService.invalidateFactorCache();
    }

    public void delete(Long id) {
        factorMapper.deleteById(id);
        deviceDataService.invalidateFactorCache();
    }
}
