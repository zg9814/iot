package com.zhongli.yunwei.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

@Service
public class WebSocketService {

    private static final Logger log = LoggerFactory.getLogger(WebSocketService.class);

    @Autowired
    private SimpMessagingTemplate messagingTemplate;

    /**
     * 推送新数据到达通知
     */
    public void pushNewData(Long deviceId, String deviceName, String factorCode,
                            Double value, String dataType, LocalDateTime dataTime) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "new_data");
        payload.put("deviceId", deviceId);
        payload.put("deviceName", deviceName);
        payload.put("factorCode", factorCode);
        payload.put("value", value);
        payload.put("dataType", dataType);
        payload.put("dataTime", dataTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        payload.put("timestamp", System.currentTimeMillis());

        messagingTemplate.convertAndSend("/topic/data", payload);
        log.debug("WebSocket推送新数据: device={}, factor={}, value={}", deviceName, factorCode, value);
    }

    public void pushDataArrived(Long deviceId, String deviceName, String dataType,
                                LocalDateTime dataTime, int factorCount) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "data_arrived");
        payload.put("deviceId", deviceId);
        payload.put("deviceName", deviceName);
        payload.put("dataType", dataType);
        payload.put("factorCount", factorCount);
        payload.put("dataTime", dataTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        payload.put("timestamp", System.currentTimeMillis());

        messagingTemplate.convertAndSend("/topic/data", payload);
        log.debug("WebSocket推送数据到达: device={}, factors={}", deviceName, factorCount);
    }

    /**
     * 推送设备上线/离线通知
     */
    public void pushDeviceStatus(Long deviceId, String deviceName, String status) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "device_status");
        payload.put("deviceId", deviceId);
        payload.put("deviceName", deviceName);
        payload.put("status", status);
        payload.put("timestamp", System.currentTimeMillis());

        messagingTemplate.convertAndSend("/topic/device", payload);
        log.debug("WebSocket推送设备状态: device={}, status={}", deviceName, status);
    }

    /**
     * 推送报警触发通知
     */
    public void pushAlarm(Long alarmId, Long deviceId, String deviceName,
                          String factorCode, String alarmType, Double alarmValue,
                          Double threshold, LocalDateTime dataTime) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "alarm");
        payload.put("alarmId", alarmId);
        payload.put("deviceId", deviceId);
        payload.put("deviceName", deviceName);
        payload.put("factorCode", factorCode);
        payload.put("alarmType", alarmType);
        payload.put("alarmValue", alarmValue);
        payload.put("threshold", threshold);
        payload.put("dataTime", dataTime != null ? dataTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) : null);
        payload.put("timestamp", System.currentTimeMillis());

        messagingTemplate.convertAndSend("/topic/alarm", payload);
        log.info("WebSocket推送报警: device={}, factor={}, type={}, value={}", deviceName, factorCode, alarmType, alarmValue);
    }
}
