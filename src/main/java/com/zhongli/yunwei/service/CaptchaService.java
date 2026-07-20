package com.zhongli.yunwei.service;

import cn.hutool.captcha.CaptchaUtil;
import cn.hutool.captcha.LineCaptcha;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Service
public class CaptchaService {

    private final Map<String, String> store = new ConcurrentHashMap<>();
    private static final long TTL_MINUTES = 3;

    @PostConstruct
    public void initCleanup() {
        Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "captcha-cleanup");
            t.setDaemon(true);
            return t;
        }).scheduleAtFixedRate(() -> {
            store.clear();
        }, TTL_MINUTES, TTL_MINUTES, TimeUnit.MINUTES);
    }

    public Map<String, String> generate() {
        LineCaptcha captcha = CaptchaUtil.createLineCaptcha(120, 40, 4, 20);
        String key = UUID.randomUUID().toString().replace("-", "");
        store.put(key, captcha.getCode().toLowerCase());
        return Map.of("captchaKey", key, "captchaImage", captcha.getImageBase64Data());
    }

    public boolean validate(String key, String code) {
        if (key == null || code == null) return false;
        String expected = store.remove(key);
        return expected != null && expected.equals(code.toLowerCase().trim());
    }
}
