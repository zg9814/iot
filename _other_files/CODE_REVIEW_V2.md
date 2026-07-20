# V2 代码审查报告

> 审查时间: 2026-05-25

---

## 严重问题

### BUG-1: HJ212Service.parseCP 逻辑完全错误

**文件:** HJ212Service.java parseCP 方法

**问题:** 当前按 `;` 和 `=` 简单分割，但 HJ212 报文的 CP 段有特殊结构:

```
QN=...;ST=22;CN=2061;PW=123456;MN=wuxi001;Flag=5;CP=&&DataTime=20260525110000;a21003-Avg=0.0244,a21003-Flag=N&&
```

- CP 段以 `CP=&&` 开头，以 `&&` 结尾
- CP 段内部用 `;` 分隔因子，不能和外层的 `;` 混淆
- DataTime 在 CP 段内部
- 因子格式: `xxxxxx-Avg=value,xxxxxx-Flag=N`

**必须重写 parseCP 方法，正确提取:**
1. 外层参数: QN, ST, CN, PW, MN, Flag
2. CP 段: 去掉 `&&` 边界后，按 `;` 分割因子
3. 每个因子: 按 `-` 分离编码和后缀，按 `,` 分离值和标记
4. DataTime: 从 CP 段中提取

---

### BUG-2: CRC 校验计算错误

**文件:** HJ212Service.java processMessage 方法

**问题:** CRC 校验范围应该是数据段(不包括 `##XXXX` 包头和 CRC 本身)，当前代码包含了包头。

**依据 HJ 212-2025 附录A:** CRC16 校验的是数据段的 ASCII 字符。

**应改为:**
```java
String dataSegment = rawMessage.substring(6, 6 + bodyLen);
int calculatedCrc = calcCRC16(dataSegment.getBytes());
```

---

### BUG-3: 缺少 GBK 编码

**文件:** HJ212Service.java handleClient 方法

**问题:** HJ212 协议使用 GBK 编码，当前用默认编码。

**应改为:**
```java
BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), "GBK"))
```

---

### BUG-4: 缺少 socket 超时

**文件:** HJ212Service.java handleClient 方法

**问题:** 没有设置 socket 超时，设备异常断开时会一直占用线程。

**应添加:**
```java
socket.setSoTimeout(60000);
```

---

### BUG-5: DataTime 未从报文提取

**文件:** HJ212Service.java processMessage 方法

**问题:** `data.setDataTime(LocalDateTime.now())` 用的是当前时间，应该从报文的 DataTime 字段提取。

---

### BUG-6: 设备自动创建不合理

**文件:** HJ212Service.java processMessage 方法

**问题:** 未知设备自动创建并设为 water 类型，应该只记录日志并忽略。

---

### BUG-7: AlarmService.fillAlarmNames 存在 N+1 查询

**文件:** AlarmService.java fillAlarmNames 方法

**问题:** 每条报警记录都单独查 device 和 factor，应改为批量查询。

---

### BUG-8: DeviceDataRtd.factorValue 类型不一致

**文件:** DeviceDataRtd.java

**问题:** 实体中 factorValue 是 Double，但数据库 schema.sql 中是 VARCHAR(64)。需要统一。

---

## 修复优先级

| 编号 | 优先级 | 说明 |
|------|--------|------|
| BUG-1 | P0 | parseCP 逻辑完全错误，数据解析不了 |
| BUG-2 | P0 | CRC 校验错误，合法报文会被拒绝 |
| BUG-3 | P0 | 编码错误，中文数据会乱码 |
| BUG-4 | P0 | 无超时，线程会泄漏 |
| BUG-5 | P0 | DataTime 错误，历史数据时间不对 |
| BUG-6 | P1 | 不应自动创建设备 |
| BUG-7 | P2 | 性能问题 |
| BUG-8 | P1 | 类型不一致可能导致异常 |
