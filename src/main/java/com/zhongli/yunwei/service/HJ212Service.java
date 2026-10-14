package com.zhongli.yunwei.service;

import com.zhongli.yunwei.dto.Hj212QcMeasurement;
import com.zhongli.yunwei.entity.Device;
import com.zhongli.yunwei.entity.DeviceData;
import com.zhongli.yunwei.entity.DeviceDataRtd;
import com.zhongli.yunwei.mapper.DeviceDataMapper;
import com.zhongli.yunwei.mapper.DeviceDataRtdMapper;
import com.zhongli.yunwei.mapper.DeviceMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class HJ212Service {

    private static final Logger log = LoggerFactory.getLogger(HJ212Service.class);
    private static final Charset HJ212_CHARSET = Charset.forName("GBK");

    @Value("${hj212.port:5212}")
    private int port;

    @Value("${hj212.raw-log-mns:a123}")
    private String rawLogMns;

    @Value("${hj212.core-threads:8}")
    private int coreThreads;

    @Value("${hj212.max-connections:128}")
    private int maxConnections;

    @Value("${hj212.socket-timeout-ms:180000}")
    private int socketTimeoutMs;

    @Autowired
    private DeviceMapper deviceMapper;
    @Autowired
    private DeviceDataMapper deviceDataMapper;
    @Autowired
    private DeviceDataRtdMapper rtdMapper;
    @Autowired
    private AlarmService alarmService;
    @Autowired
    private WebSocketService webSocketService;
    @Autowired
    private QcService qcService;
    @Autowired
    private AirQualityAggregationService airQualityAggregationService;

    private ServerSocket serverSocket;
    private ThreadPoolExecutor executor;
    private Thread acceptThread;
    private final Set<Socket> clientSockets = ConcurrentHashMap.newKeySet();
    private final AtomicLong rejectedConnections = new AtomicLong();
    private final HJ212FrameDecoder frameDecoder = new HJ212FrameDecoder();
    private volatile boolean running = true;

    @PostConstruct
    public void start() {
        AtomicInteger workerNumber = new AtomicInteger();
        ThreadFactory workerFactory = runnable -> {
            Thread thread = new Thread(runnable, "hj212-worker-" + workerNumber.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        int connectionLimit = Math.max(1, maxConnections);
        int coreSize = Math.min(connectionLimit, Math.max(1, coreThreads));
        // Device sockets are long-lived. Queueing accepted sockets only delays data indefinitely,
        // so each accepted connection gets a worker until the configured capacity is reached.
        executor = new ThreadPoolExecutor(coreSize, connectionLimit, 60, TimeUnit.SECONDS,
                new SynchronousQueue<>(), workerFactory, new ThreadPoolExecutor.AbortPolicy());
        acceptThread = new Thread(() -> {
            try {
                serverSocket = new ServerSocket(port);
                log.info("HJ212 TCP server started on port {}", port);
                while (running) {
                    Socket socket = serverSocket.accept();
                    clientSockets.add(socket);
                    try {
                        executor.execute(() -> handleClient(socket));
                    } catch (RejectedExecutionException e) {
                        clientSockets.remove(socket);
                        closeSocket(socket);
                        long rejected = rejectedConnections.incrementAndGet();
                        log.warn("HJ212 connection rejected because capacity {} is full; rejected={}",
                                connectionLimit, rejected);
                    }
                }
            } catch (IOException e) {
                if (running) log.error("HJ212 server error", e);
            }
        }, "hj212-acceptor");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    @PreDestroy
    public void stop() {
        running = false;
        try {
            if (serverSocket != null && !serverSocket.isClosed()) serverSocket.close();
        } catch (IOException e) {
            log.error("Error closing server", e);
        }
        for (Socket socket : clientSockets) {
            closeSocket(socket);
        }
        clientSockets.clear();
        if (executor != null) {
            executor.shutdown();
            try {
                if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                    executor.shutdownNow();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                executor.shutdownNow();
            }
        }
        if (acceptThread != null) acceptThread.interrupt();
    }

    private void handleClient(Socket socket) {
        try {
            socket.setSoTimeout(Math.max(0, socketTimeoutMs));
        } catch (IOException e) {
            log.warn("Failed to set socket timeout", e);
        }
        try (InputStream input = new BufferedInputStream(socket.getInputStream());
             OutputStream output = new BufferedOutputStream(socket.getOutputStream())) {
            byte[] pending = new byte[0];
            byte[] chunk = new byte[4096];
            int read;
            while ((read = input.read(chunk)) != -1) {
                pending = appendBytes(pending, chunk, read);
                HJ212FrameDecoder.FrameBatch batch = frameDecoder.drain(pending);
                pending = batch.remaining();

                for (byte[] frame : batch.frames()) {
                    try {
                        String response = processFrame(frame);
                        if (response != null) {
                            output.write(response.getBytes(HJ212_CHARSET));
                            output.flush();
                            log.debug("Sent HJ212 response: {}", response.trim());
                        }
                    } catch (Exception e) {
                        log.error("Error processing HJ212 frame: {}", new String(frame, HJ212_CHARSET), e);
                    }
                }
            }
        } catch (IOException e) {
            log.debug("Client disconnected: {}", e.getMessage());
        } finally {
            clientSockets.remove(socket);
            closeSocket(socket);
        }
    }

    public String processMessage(String rawMessage) {
        if (rawMessage == null) {
            return null;
        }
        return processFrame(rawMessage.trim().getBytes(HJ212_CHARSET));
    }

    private String processFrame(byte[] frameBytes) {
        if (frameBytes.length > 0 && frameBytes[frameBytes.length - 1] == '\n') {
            frameBytes = trimFrameEnd(frameBytes);
        }
        if (frameBytes.length < 10 || frameBytes[0] != '#' || frameBytes[1] != '#') {
            String rawMessage = new String(frameBytes, HJ212_CHARSET);
            log.warn("Invalid message format: {}", rawMessage);
            return null;
        }

        String headerLen = new String(frameBytes, 2, 4, StandardCharsets.US_ASCII);
        int bodyLen;
        try {
            bodyLen = Integer.parseInt(headerLen);
        } catch (NumberFormatException e) {
            log.warn("Invalid header length: {}", headerLen);
            return null;
        }
        if (bodyLen < 0 || bodyLen > HJ212FrameDecoder.MAX_DATA_LENGTH) {
            log.warn("HJ212 data segment length out of range: {}", bodyLen);
            return null;
        }

        int expectedLength = 6 + bodyLen + 4;
        if (frameBytes.length < expectedLength) {
            log.warn("Incomplete HJ212 frame: expected={}, actual={}", expectedLength, frameBytes.length);
            return null;
        }
        if (frameBytes.length > expectedLength) {
            frameBytes = Arrays.copyOf(frameBytes, expectedLength);
        }

        byte[] bodyBytes = Arrays.copyOfRange(frameBytes, 6, 6 + bodyLen);
        String receivedCrc = new String(frameBytes, 6 + bodyLen, 4, StandardCharsets.US_ASCII);
        String calculatedCrc = String.format("%04X", calcCRC16(bodyBytes));
        if (!calculatedCrc.equalsIgnoreCase(receivedCrc)) {
            log.warn("HJ212 CRC mismatch: received={}, calculated={}", receivedCrc, calculatedCrc);
            return null;
        }

        String body = new String(bodyBytes, HJ212_CHARSET);
        String rawMessage = new String(frameBytes, HJ212_CHARSET);

        // Parse outer params and CP segment
        ParsedMessage parsed = parseCP(body);
        Map<String, String> params = parsed.params;
        String cn = params.get("CN");
        String mn = params.get("MN");

        if (mn == null || cn == null) {
            log.warn("Missing MN or CN in message");
            return null;
        }

        if (shouldLogRawMessage(mn)) {
            log.info("HJ212 RAW MN={} CN={} MESSAGE={}", mn, cn, rawMessage);
        }

        // Find device — unknown devices are ignored
        Device device = deviceMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Device>()
                        .eq(Device::getMn, mn));
        if (device == null) {
            log.warn("Unknown device MN={}, ignoring message", mn);
            return null;
        }
        boolean wasOffline = !"online".equals(device.getStatus());
        device.setStatus("online");
        device.setLastOnlineAt(LocalDateTime.now());
        deviceMapper.updateById(device);

        if (wasOffline) {
            webSocketService.pushDeviceStatus(device.getId(), device.getName(), "online");
        }

        // Route by CN code
        String dataType = switch (cn) {
            case "2011" -> "realtime";
            case "2051" -> "minutely";
            case "2061" -> "hourly";
            case "2031" -> "daily";
            case "2062" -> "qc";
            case "9015" -> "heartbeat";
            default -> null;
        };

        if ("9015".equals(cn)) {
            log.debug("Heartbeat from MN={}", mn);
            return buildResponseIfNeeded(params, mn);
        }

        if ("3020".equals(cn)) {
            log.debug("Device status/information packet from MN={}", mn);
            return buildResponseIfNeeded(params, mn);
        }

        if (dataType == null) {
            log.warn("Unknown CN code: {}", cn);
            return null;
        }

        // Extract DataTime from CP segment, fall back to now
        LocalDateTime dataTime = parsed.dataTime != null ? parsed.dataTime : LocalDateTime.now();

        // Save raw data
        DeviceData data = new DeviceData();
        data.setDeviceId(device.getId());
        data.setMn(mn);
        data.setDataTime(dataTime);
        data.setCnCode(cn);
        data.setDataType(dataType);
        data.setFlag(params.getOrDefault("Flag", "N"));
        data.setRawMessage(rawMessage);
        deviceDataMapper.insert(data);

        if ("qc".equals(dataType)) {
            ParsedQcData qcData = parseQcData(body);
            int inserted = qcService.ingestHj212(device, data.getId(), params.get("QN"), dataTime,
                    qcData.calibrationType, qcData.measurements);
            log.info("HJ212 QC stored: device={}, qn={}, records={}", device.getId(), params.get("QN"), inserted);
            return buildResponseIfNeeded(params, mn);
        }

        // Process factor entries parsed from CP segment
        if (!parsed.factors.isEmpty()) {
            parseFactorData(data.getId(), device, parsed.factors, dataTime, dataType);
        }

        return buildResponseIfNeeded(params, mn);
    }

    private byte[] appendBytes(byte[] pending, byte[] chunk, int length) {
        byte[] combined = Arrays.copyOf(pending, pending.length + length);
        System.arraycopy(chunk, 0, combined, pending.length, length);
        return combined;
    }

    private byte[] trimFrameEnd(byte[] frameBytes) {
        int end = frameBytes.length;
        while (end > 0 && (frameBytes[end - 1] == '\n' || frameBytes[end - 1] == '\r')) {
            end--;
        }
        return Arrays.copyOf(frameBytes, end);
    }

    private boolean shouldLogRawMessage(String mn) {
        if (mn == null || rawLogMns == null || rawLogMns.isBlank()) return false;
        for (String item : rawLogMns.split(",")) {
            if (mn.equals(item.trim())) return true;
        }
        return false;
    }

    private void parseFactorData(Long dataId, Device device, List<FactorEntry> factors,
                                  LocalDateTime dataTime, String dataType) {
        int savedFactorCount = 0;
        List<AlarmService.AlarmData> alarmValues = new ArrayList<>();
        for (FactorEntry entry : factors) {
            if (entry.value == null) continue;
            try {
                DeviceDataRtd rtd = new DeviceDataRtd();
                rtd.setDataId(dataId);
                rtd.setDeviceId(device.getId());
                rtd.setFactorCode(entry.factorCode);
                rtd.setFactorValue(entry.value);
                rtd.setFactorFlag(entry.flag);
                rtd.setDataType(dataType);
                rtd.setStatType(entry.statType);
                rtd.setDataTime(dataTime);
                rtdMapper.insert(rtd);
                savedFactorCount++;
                alarmValues.add(new AlarmService.AlarmData(
                        entry.factorCode, entry.value, entry.flag, dataType, entry.statType));
            } catch (Exception e) {
                log.error("Error inserting factor data: {}", entry.factorCode, e);
            }
        }
        if (!alarmValues.isEmpty()) {
            try {
                alarmService.checkData(device, alarmValues, dataTime);
            } catch (Exception e) {
                log.error("Alarm check failed for device {}", device.getId(), e);
            }
            if ("hourly".equals(dataType)) {
                try {
                    airQualityAggregationService.processHourlyData(device, dataTime, alarmValues);
                } catch (Exception e) {
                    log.error("O3 8-hour aggregation failed for device {}", device.getId(), e);
                }
            }
        }
        if (savedFactorCount > 0) {
            try {
                webSocketService.pushDataArrived(device.getId(), device.getName(), dataType,
                        dataTime, savedFactorCount);
            } catch (Exception e) {
                log.error("WebSocket push failed", e);
            }
        }
    }

    private void closeSocket(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    public int getActiveConnectionCount() {
        return clientSockets.size();
    }

    public int getActiveWorkerCount() {
        return executor == null ? 0 : executor.getActiveCount();
    }

    public int getMaxConnections() {
        return Math.max(1, maxConnections);
    }

    public long getRejectedConnectionCount() {
        return rejectedConnections.get();
    }


    /**
     * Parse HJ212 message body.
     * Outer params: ST=22;CN=2061;PW=123456;MN=wuxi001;Flag=5
     * CP segment:   CP=&&DataTime=20260525110000;a21003-Avg=0.0244,a21003-Flag=N&&
     */
    public ParsedMessage parseCP(String body) {
        Map<String, String> params = new HashMap<>();
        List<FactorEntry> factors = new ArrayList<>();
        LocalDateTime dataTime = null;

        // Find CP segment boundary: starts at "CP=&&", ends at "&&"
        int cpStart = body.indexOf("CP=&&");
        String outerPart = (cpStart >= 0) ? body.substring(0, cpStart) : body;

        // Parse outer params (split by ;)
        for (String part : outerPart.split(";")) {
            String[] kv = part.split("=", 2);
            if (kv.length == 2) {
                params.put(kv[0].trim(), kv[1].trim());
            }
        }

        // Parse CP segment
        if (cpStart >= 0) {
            int dataStart = cpStart + 5; // skip "CP=&&"
            int dataEnd = body.indexOf("&&", dataStart);
            if (dataEnd < 0) dataEnd = body.length();
            String cpContent = body.substring(dataStart, dataEnd);

            // Split CP content by ; into factor entries
            // Format: DataTime=20260525110000;a21003-Avg=0.0244,a21003-Flag=N;...
            String[] entries = cpContent.split(";");
            for (String entry : entries) {
                if (entry.isEmpty()) continue;

                // Extract DataTime
                if (entry.startsWith("DataTime=")) {
                    String dtStr = entry.substring(9);
                    try {
                        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
                        dataTime = LocalDateTime.parse(dtStr, dtf);
                    } catch (Exception e) {
                        log.warn("Invalid DataTime format: {}", dtStr);
                    }
                    continue;
                }

                String[] pairs = entry.split(",");
                // Parse factor: a21003-Avg=0.0244,a21003-Flag=N,a21003-ZsAvg=0.0300
                Map<String, String> flags = new HashMap<>();
                List<FactorEntry> entryFactors = new ArrayList<>();

                for (String pair : pairs) {
                    String[] kv = pair.split("=", 2);
                    if (kv.length != 2) continue;
                    String key = kv[0].trim();
                    String val = kv[1].trim();
                    ParsedFactorKey parsedKey = parseFactorKey(key);
                    if (parsedKey == null) continue;

                    if ("Flag".equals(parsedKey.statType)) {
                        flags.put(parsedKey.baseCode, val);
                        continue;
                    }

                    Double value = parseDoubleOrNull(val);
                    if (value == null) {
                        continue;
                    }

                    FactorEntry fe = new FactorEntry();
                    fe.factorCode = parsedKey.factorCode;
                    fe.statType = parsedKey.statType;
                    fe.value = value;
                    fe.flag = "N";
                    entryFactors.add(fe);
                }

                for (FactorEntry fe : entryFactors) {
                    String baseCode = fe.factorCode.endsWith("N")
                            ? fe.factorCode.substring(0, fe.factorCode.length() - 1)
                            : fe.factorCode;
                    fe.flag = flags.getOrDefault(baseCode, "N");
                    factors.add(fe);
                }
            }
        }

        return new ParsedMessage(params, factors, dataTime);
    }

    public ParsedQcData parseQcData(String body) {
        String cpContent = extractCpContent(body);
        Integer calibrationType = null;
        Map<String, QcMeasurementBuilder> byFactor = new java.util.LinkedHashMap<>();
        for (String entry : cpContent.split(";")) {
            for (String pair : entry.split(",")) {
                String[] kv = pair.split("=", 2);
                if (kv.length != 2) continue;
                String key = kv[0].trim();
                String value = kv[1].trim();
                if ("CalibrationType".equals(key)) {
                    try {
                        calibrationType = Integer.parseInt(value);
                    } catch (NumberFormatException e) {
                        log.warn("Invalid CalibrationType: {}", value);
                    }
                    continue;
                }
                int separator = key.lastIndexOf('-');
                if (separator <= 0 || separator >= key.length() - 1) continue;
                String factorCode = key.substring(0, separator);
                String field = key.substring(separator + 1);
                QcMeasurementBuilder builder = byFactor.computeIfAbsent(factorCode,
                        ignored -> new QcMeasurementBuilder());
                switch (field) {
                    case "StandardValue" -> builder.standardValue = parseDoubleOrNull(value);
                    case "SampleRd" -> builder.measuredValue = parseDoubleOrNull(value);
                    case "ResultType" -> {
                        try {
                            builder.resultType = Integer.parseInt(value);
                        } catch (NumberFormatException e) {
                            log.warn("Invalid ResultType for {}: {}", factorCode, value);
                        }
                    }
                    default -> {
                    }
                }
            }
        }
        List<Hj212QcMeasurement> measurements = new ArrayList<>();
        for (Map.Entry<String, QcMeasurementBuilder> entry : byFactor.entrySet()) {
            QcMeasurementBuilder value = entry.getValue();
            if (value.standardValue != null || value.measuredValue != null || value.resultType != null) {
                measurements.add(new Hj212QcMeasurement(entry.getKey(), value.standardValue,
                        value.measuredValue, value.resultType));
            }
        }
        return new ParsedQcData(calibrationType, measurements);
    }

    private String extractCpContent(String body) {
        int cpStart = body.indexOf("CP=&&");
        if (cpStart < 0) return "";
        int dataStart = cpStart + 5;
        int dataEnd = body.indexOf("&&", dataStart);
        return body.substring(dataStart, dataEnd < 0 ? body.length() : dataEnd);
    }

    private ParsedFactorKey parseFactorKey(String key) {
        int separator = key.indexOf('-');
        if (separator <= 0 || separator >= key.length() - 1) {
            return null;
        }
        String baseCode = key.substring(0, separator);
        String statType = key.substring(separator + 1);
        return switch (statType) {
            case "Rtd", "Avg", "Min", "Max", "Cou", "Flag" ->
                    new ParsedFactorKey(baseCode, baseCode, statType);
            case "ZsRtd", "ZsAvg", "ZsMin", "ZsMax" ->
                    new ParsedFactorKey(baseCode, baseCode + "N", statType);
            case "WcRtd", "WcAvg", "WcMin", "WcMax",
                 "RawRtd", "RawAvg", "RawMin", "RawMax" ->
                    new ParsedFactorKey(baseCode, baseCode, statType);
            default -> null;
        };
    }

    private Double parseDoubleOrNull(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static class ParsedMessage {
        public final Map<String, String> params;
        public final List<FactorEntry> factors;
        public final LocalDateTime dataTime;

        public ParsedMessage(Map<String, String> params, List<FactorEntry> factors, LocalDateTime dataTime) {
            this.params = params;
            this.factors = factors;
            this.dataTime = dataTime;
        }
    }

    public static class ParsedQcData {
        public final Integer calibrationType;
        public final List<Hj212QcMeasurement> measurements;

        public ParsedQcData(Integer calibrationType, List<Hj212QcMeasurement> measurements) {
            this.calibrationType = calibrationType;
            this.measurements = measurements;
        }
    }

    private static class QcMeasurementBuilder {
        private Double standardValue;
        private Double measuredValue;
        private Integer resultType;
    }

    private String buildResponseIfNeeded(Map<String, String> params, String mn) {
        String flag = params.get("Flag");
        boolean needResponse = false;
        try {
            if (flag != null) {
                needResponse = (Integer.parseInt(flag) & 0x01) == 1;
            }
        } catch (NumberFormatException ignored) {}

        if (!needResponse) return null;

        String qn = params.get("QN");
        String pw = params.get("PW");
        if (qn == null) return null;

        String dataSegment = "QN=" + qn + ";ST=91;CN=9014;PW=" + (pw != null ? pw : "")
                + ";MN=" + mn + ";Flag=8;CP=&&&&";
        try {
            byte[] dataBytes = dataSegment.getBytes("GBK");
            int crc = calcCRC16(dataBytes);
            String lenStr = String.format("%04d", dataBytes.length);
            return "##" + lenStr + dataSegment + String.format("%04X", crc) + "\r\n";
        } catch (UnsupportedEncodingException e) {
            log.error("Encoding error building response", e);
            return null;
        }
    }

    public static int calcCRC16(byte[] data) {
        int crc = 0xFFFF;
        for (byte b : data) {
            crc = (crc >>> 8) ^ (b & 0xFF);
            for (int i = 0; i < 8; i++) {
                if ((crc & 1) != 0) {
                    crc = (crc >>> 1) ^ 0xA001;
                } else {
                    crc >>>= 1;
                }
            }
        }
        return crc & 0xFFFF;
    }

    public static class FactorEntry {
        public String factorCode;
        public Double value;
        public String flag = "N";
        public String statType = "Avg";
    }

    private static class ParsedFactorKey {
        private final String baseCode;
        private final String factorCode;
        private final String statType;

        private ParsedFactorKey(String baseCode, String factorCode, String statType) {
            this.baseCode = baseCode;
            this.factorCode = factorCode;
            this.statType = statType;
        }
    }

}
