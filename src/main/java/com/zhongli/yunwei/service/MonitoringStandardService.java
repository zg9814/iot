package com.zhongli.yunwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhongli.yunwei.entity.MonitoringStandardRule;
import com.zhongli.yunwei.entity.MonitoringStandardProfile;
import com.zhongli.yunwei.mapper.MonitoringStandardProfileMapper;
import com.zhongli.yunwei.mapper.MonitoringStandardRuleMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class MonitoringStandardService {

    @Autowired
    private MonitoringStandardRuleMapper ruleMapper;
    @Autowired
    private MonitoringStandardProfileMapper profileMapper;

    public List<Map<String, Object>> listProfiles(String monitoringMode) {
        LambdaQueryWrapper<MonitoringStandardProfile> query = new LambdaQueryWrapper<MonitoringStandardProfile>()
                .eq(MonitoringStandardProfile::getEnabled, 1)
                .orderByAsc(MonitoringStandardProfile::getMonitoringMode)
                .orderByAsc(MonitoringStandardProfile::getCode);
        if (monitoringMode != null && !monitoringMode.isBlank()) {
            query.eq(MonitoringStandardProfile::getMonitoringMode, monitoringMode);
        }

        Map<String, Map<String, Object>> profiles = new LinkedHashMap<>();
        for (MonitoringStandardProfile source : profileMapper.selectList(query)) {
            Map<String, Object> profile = new LinkedHashMap<>();
            profile.put("code", source.getCode());
            profile.put("name", source.getName());
            profile.put("monitoringMode", source.getMonitoringMode());
            profile.put("standardCode", source.getStandardCode());
            profile.put("standardLevel", source.getStandardLevel());
            profile.put("description", source.getDescription());
            profile.put("rules", new ArrayList<MonitoringStandardRule>());
            profiles.put(source.getCode(), profile);
        }
        if (profiles.isEmpty()) return List.of();

        List<MonitoringStandardRule> rules = ruleMapper.selectList(
                new LambdaQueryWrapper<MonitoringStandardRule>()
                        .eq(MonitoringStandardRule::getEnabled, 1)
                        .in(MonitoringStandardRule::getProfileCode, profiles.keySet())
                        .orderByAsc(MonitoringStandardRule::getFactorCode)
                        .orderByAsc(MonitoringStandardRule::getDataType));
        for (MonitoringStandardRule rule : rules) {
            Map<String, Object> profile = profiles.get(rule.getProfileCode());
            if (profile == null) continue;
            @SuppressWarnings("unchecked")
            List<MonitoringStandardRule> profileRules = (List<MonitoringStandardRule>) profile.get("rules");
            profileRules.add(rule);
        }
        return new ArrayList<>(profiles.values());
    }

    public List<MonitoringStandardRule> getRules(String profileCode) {
        return ruleMapper.selectList(new LambdaQueryWrapper<MonitoringStandardRule>()
                .eq(MonitoringStandardRule::getEnabled, 1)
                .eq(MonitoringStandardRule::getProfileCode, profileCode)
                .orderByAsc(MonitoringStandardRule::getFactorCode)
                .orderByAsc(MonitoringStandardRule::getDataType));
    }
}
