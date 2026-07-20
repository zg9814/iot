# yunwei-platform 运维管理平台 — 历史优化方案

> 状态说明（2026-07-17）：本文档是 2026-05-25 的初始规划，技术现状和完成度表已不再代表当前 V3。当前功能、标准边界和部署方式分别以 `README.md`、`STANDARD_COMPLIANCE.md`、`DEPLOYMENT_V3.md` 为准。本文保留用于追溯原始规划，不再作为上线验收清单。

> 编制日期：2026-05-25
> 当前版本：1.0.0
> 技术栈：Spring Boot 3.2.5 / MyBatis-Plus 3.5.6 / MySQL 8.0 / 原生 HTML+CSS+JS
> 协议标准：HJ 212-2025（2026-01-01实施，替代HJ 212-2017）

---

## 一、现状分析

### 1.1 已有功能

| 模块 | 功能 | 完成度 |
|------|------|--------|
| 设备管理 | 设备CRUD、MN绑定、在线状态 | ★★★☆☆ |
| HJ212采集 | TCP服务、报文解析、因子入库 | ★★☆☆☆ |
| 在线数据 | 实时数据表格展示、30秒轮询 | ★★☆☆☆ |
| 历史数据 | 按设备/站点/项目查询、CSV导出 | ★★★☆☆ |
| 因子管理 | 因子CRUD、设备类型分类 | ★★★☆☆ |
| 任务管理 | 报修/日常任务、审批流、执行记录 | ★★★★☆ |
| 项目管理 | 项目CRUD、站点关联 | ★★★☆☆ |
| 站点管理 | 站点CRUD | ★★★☆☆ |
| 人员管理 | 人员CRUD | ★★★☆☆ |
| 运维记录 | 文件上传归档 | ★★☆☆☆ |
| 数据统计 | 首页看板（任务+设备在线数） | ★★☆☆☆ |
| 用户认证 | JWT登录、角色权限（admin/user） | ★★★☆☆ |

### 1.2 核心问题

**今天排查发现的 Bug：**
1. HJ212 解析不支持 `-Avg` 后缀（已修复）
2. `factor_flag` 字段 varchar(8) 太短（已修复）
3. CP 段 CRC 残留污染因子数据（已修复）

**架构层面问题：**
4. 前端纯 HTML+JS，无组件复用，维护成本高
5. 数据只有表格展示，无图表可视化
6. 无报警机制，超标数据无人知晓
7. 数据无归档策略，长期运行会爆
8. 无 WebSocket 实时推送，靠轮询
9. 部署全手动，无自动化脚本
10. 无单元测试，改代码全靠人工验证

---

## 二、HJ 212-2025 标准解析（方案依据）

### 2.1 标准概况

HJ 212-2025《污染物自动监测监控系统数据传输技术要求》于2025-06-06发布，2026-01-01实施，替代HJ 212-2017。本方案所有数据解析、协议处理均以此标准为依据。

### 2.2 通信包结构

```
##XXXX + 数据段 + CRC16 + \r\n
```

| 字段 | 长度 | 说明 |
|------|------|------|
| 包头 | 2 | 固定 `##` |
| 数据段长度 | 4 | 十进制整数 |
| 数据段 | 变长 | 见下文 |
| CRC校验 | 4 | 十六进制，ANSI CRC16 |
| 包尾 | 2 | `\r\n` |

### 2.3 数据段结构

```
QN=请求编码;ST=系统编码;CN=命令编码;PW=密码;MN=设备编码;Flag=标志位;CP=&&数据区&&
```

### 2.4 CN 命令编码（完整）

| CN | 命令名称 | 类型 | 说明 |
|----|---------|------|------|
| 1000 | 设置超时时间及重发次数 | 请求 | 初始化 |
| 1001 | 上传数采仪硬件序号 | 通知 | 初始化 |
| 1002 | 设置数采仪MN编码 | 请求 | 初始化 |
| 1011 | 提取/上传现场机时间 | 请求/上传 | 参数 |
| 1012 | 设置现场机时间 | 请求 | 参数 |
| 1014 | 现场机获取/上位机下发新密钥 | 上传/请求 | 安全 |
| 1061 | 提取/上传实时数据间隔 | 请求/上传 | 参数 |
| 1062 | 设置实时数据间隔 | 请求 | 参数 |
| 1063 | 提取/上传分钟数据间隔 | 请求/上传 | 参数 |
| 1064 | 设置分钟数据间隔 | 请求 | 参数 |
| 1072 | 设置现场机密码 | 请求 | 参数 |
| **2011** | **取/上传污染物实时数据** | **请求/上传** | **实时数据** |
| 2012 | 停止上传污染物实时数据 | 通知 | 控制 |
| 2013 | 取/上传原始监测数据 | 请求/上传 | 周期性监测 |
| **2021** | **取/上传设备运行状态数据** | **请求/上传** | **设备状态** |
| 2022 | 停止上传设备运行状态 | 通知 | 控制 |
| **2031** | **取/上传污染物日历史数据** | **请求/上传** | **日数据** |
| **2041** | **取/上传设备运行时间日历史数据** | **请求/上传** | **设备运行时间** |
| **2051** | **取/上传污染物分钟数据** | **请求/上传** | **分钟数据** |
| 2052 | 取/上传噪声单次测量数据 | 请求/上传 | 噪声 |
| **2061** | **取/上传污染物小时数据** | **请求/上传** | **小时数据** |
| 2062 | 取/上传自动标样核查(校准)数据 | 请求/上传 | 校准 |
| **2081** | **上传数采仪开机时间** | **上传** | **设备状态** |
| 2111 | 上传炉膛温度5min均值 | 上传 | 特殊 |
| 3011 | 零点/量程校准与调整 | 请求 | 控制 |
| 3012 | 即时采样 | 请求 | 控制 |
| 3013 | 启动清洗/反吹 | 请求 | 控制 |
| 3015 | 上传留样信息 | 上传 | 控制 |
| 3018 | 提取/上传出样时长 | 请求/上传 | 控制 |
| 3019 | 提取/上传设备唯一标识 | 请求/上传 | 设备信息 |
| 3020 | 提取/上传现场机信息 | 请求/上传 | 设备信息 |
| 3021 | 设置现场机参数 | 请求 | 控制 |
| 3022 | 下发即时留样任务 | 请求 | 控制 |
| 3024 | 启动标样核查 | 请求 | 控制 |
| 9011 | 请求应答 | 交互 | 应答 |
| 9012 | 执行结果 | 交互 | 应答 |
| 9013 | 通知应答 | 交互 | 应答 |
| 9014 | 数据应答 | 交互 | 应答 |
| **9015** | **心跳包** | **交互** | **判断在线状态** |

### 2.5 数据区字段（关键）

数据区格式：`CP=&&DataTime=时间;参数编码-后缀=值,参数编码-Flag=标记&&`

| 字段名 | 说明 | 示例 |
|--------|------|------|
| DataTime | 数据时间 | `20260525110000` |
| xxxxxx-Rtd | 实时采样数据 | `a21003-Rtd=0.0244` |
| xxxxxx-Avg | 指定时间内平均值 | `a21003-Avg=0.0244` |
| xxxxxx-Min | 指定时间内最小值 | `a21003-Min=0.001` |
| xxxxxx-Max | 指定时间内最大值 | `a21003-Max=0.05` |
| xxxxxx-Cou | 累计排放量 | `w01018-Cou=123.45` |
| xxxxxx-Flag | 数据标记 | `a21003-Flag=N` |
| xxxxxx-ZsRtd | 折算浓度实时值 | `a21002-ZsRtd=50.0` |
| xxxxxx-ZsAvg | 折算浓度平均值 | `a21002-ZsAvg=48.5` |
| xxxxxx-WcRtd | 工况实时值 | `a21002-WcRtd=55.0` |

### 2.6 数据标记（xxxxxx-Flag）

| 标记代码 | 含义 | 说明 |
|---------|------|------|
| **N** | 数据有效 | 默认标记 |
| **D** | 故障 | 设备故障、断电、通信故障 |
| **C** | 校准 | 校准/核查期间数据 |
| **M** | 日常维护 | 计划性维护保养 |
| **T** | 超量程 | 超出当前工作量程 |
| **Td** | 关键工况参数故障 | 关键传感器故障 |

**优先级（存在多种标记时）：** D > C > M > T > Td

### 2.7 数据上传频次要求

| 数据类型 | CN码 | 上传频次 | 说明 |
|---------|------|---------|------|
| 实时数据 | 2011 | 至少每10分钟 | 水质连续监测项目 |
| 分钟数据 | 2051 | 每分钟 | 大气颗粒物、气态污染物 |
| 小时数据 | 2061 | 每小时 | 浓度均值、排放量 |
| 日数据 | 2031 | 每日 | 日均值、日排放量 |
| 设备状态 | 2021 | 变化后5分钟内 | 运行参数 |
| 心跳 | 9015 | 按需 | 判断在线状态 |

### 2.8 实际设备数据分析（wuxi001）

当前 wuxi001 设备发送的数据：

| CN码 | 数据类型 | DataTime间隔 | 后缀 | 实际频次 |
|------|---------|-------------|------|---------|
| 2051 | 分钟数据 | 5分钟 | `-Avg` | 每2分钟批量发送多条5分钟数据 |
| 2061 | 小时数据 | 整点 | `-Avg` | 每2分钟批量发送小时数据 |

**问题：** 全部使用 `-Avg` 后缀，无 `-Min`/`-Max`/`-Rtd`，统计周期完全由 CN 码区分。

---

## 三、优化目标

```
第一阶段（1-2周）：补短板 —— 数据周期区分、报警、图表、HJ212加固
第二阶段（2-4周）：提体验 —— 前端升级、实时推送、报表
第三阶段（1-2月）：扩能力 —— 地图、多协议、数据对接
```

---

## 四、第一阶段：核心补短板（1-2 周）

### 4.1 数据周期区分（P0）

**依据：** HJ 212-2025 第6.7.5.2节表12，CN=2051为分钟数据，CN=2061为小时数据。

#### 4.1.1 数据库改造

```sql
-- device_data 表增加字段
ALTER TABLE device_data ADD COLUMN cn_code INT COMMENT 'HJ212 CN命令码(2011/2051/2061/2031等)';
ALTER TABLE device_data ADD COLUMN data_type VARCHAR(16) COMMENT '数据周期: realtime/minutely/hourly/daily';

-- device_data_rtd 表增加字段
ALTER TABLE device_data_rtd ADD COLUMN data_type VARCHAR(16) DEFAULT 'minutely' COMMENT '数据周期';
ALTER TABLE device_data_rtd ADD COLUMN stat_type VARCHAR(8) DEFAULT 'Avg' COMMENT '统计类型: Rtd/Avg/Min/Max/Cou';
```

#### 4.1.2 CN 码映射

```java
// 依据 HJ 212-2025 表12
private String getDataType(int cnCode) {
    return switch (cnCode) {
        case 2011 -> "realtime";   // 实时数据
        case 2051 -> "minutely";   // 分钟数据
        case 2061 -> "hourly";     // 小时数据
        case 2031 -> "daily";      // 日数据
        case 2013 -> "original";   // 原始监测数据
        default -> "unknown";
    };
}
```

#### 4.1.3 后缀解析

```java
// 数据区后缀提取（依据 HJ 212-2025 表5）
// 格式：xxxxxx-Avg=值,xxxxxx-Flag=标记
// 后缀可能是：Rtd/Avg/Min/Max/Cou/ZsRtd/ZsAvg/ZsMin/ZsMax/WcRtd/WcAvg/WcMin/WcMax/RawRtd/RawAvg/RawMax
private String getStatType(String key) {
    String[] suffixes = {"WcRtd","WcAvg","WcMin","WcMax","RawRtd","RawAvg","RawMax",
                         "ZsRtd","ZsAvg","ZsMin","ZsMax","Rtd","Avg","Min","Max","Cou"};
    for (String s : suffixes) {
        if (key.endsWith("-" + s)) return s;
    }
    return "unknown";
}
```

#### 4.1.4 查询 API

```
GET /api/device/online-data?dataType=minutely    # 分钟数据(默认)
GET /api/device/online-data?dataType=hourly       # 小时数据
GET /api/device/trend?deviceId=4&dataType=minutely&hours=24
GET /api/device/history?deviceId=4&dataType=hourly&startTime=...&endTime=...
```

---

### 4.2 报警系统（P0）

#### 4.2.1 数据库

```sql
-- 报警规则表
CREATE TABLE alarm_rule (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(64) NOT NULL COMMENT '规则名称',
    station_id BIGINT COMMENT '站点ID(NULL=全局)',
    device_id BIGINT COMMENT '设备ID(NULL=按站点)',
    factor_code VARCHAR(32) NOT NULL COMMENT '因子编码',
    alarm_type VARCHAR(16) NOT NULL COMMENT 'upper(超上限)/lower(低于下限)/offline(掉线)/rate(突变)',
    threshold DECIMAL(16,6) COMMENT '阈值(掉线报警可为空)',
    duration INT DEFAULT 0 COMMENT '持续秒数(0=立即)',
    enabled TINYINT DEFAULT 1,
    notify_method VARCHAR(32) DEFAULT 'system' COMMENT 'system/sms/email',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 报警记录表
CREATE TABLE alarm_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    device_id BIGINT NOT NULL,
    factor_code VARCHAR(32) COMMENT '因子编码(掉线报警为空)',
    alarm_type VARCHAR(16) NOT NULL COMMENT 'upper/lower/offline/rate',
    alarm_value VARCHAR(64) COMMENT '触发值',
    threshold_value VARCHAR(64) COMMENT '阈值',
    data_time DATETIME COMMENT '数据时间',
    status VARCHAR(16) DEFAULT 'unhandled' COMMENT 'unhandled/acknowledged/resolved',
    handler_id BIGINT,
    handle_time DATETIME,
    handle_remark TEXT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_device_time (device_id, created_at),
    INDEX idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

#### 4.2.2 报警类型

| 类型 | 触发条件 | 说明 |
|------|---------|------|
| `upper` | 值 > alarm_upper | 超上限（依据 factor 表） |
| `lower` | 值 < alarm_lower | 低于下限 |
| `offline` | 设备超时无心跳 | 掉线报警（依据设备状态） |
| `rate` | 相邻值变化 > 阈值 | 突变报警 |

#### 4.2.3 掉线报警逻辑

```java
// 依据 HJ 212-2025：心跳包 CN=9015
// 设备通过 TCP 连接保活，超时1小时未收到数据视为离线
@Scheduled(fixedRate = 300000)  // 每5分钟检查
public void checkOfflineDevices() {
    LocalDateTime threshold = LocalDateTime.now().minusHours(1);
    for (Device d : deviceService.listOnlineDevices()) {
        if (d.getLastOnlineAt() != null && d.getLastOnlineAt().isBefore(threshold)) {
            // 标记离线
            deviceService.updateOnlineStatus(d.getMn(), false);
            // 生成掉线报警
            alarmService.createAlarm(d.getId(), null, "offline",
                "设备掉线", null, LocalDateTime.now());
        }
    }
}
```

#### 4.2.4 报警规则默认值

| 因子 | 编码 | 上限 | 下限 | 单位 |
|------|------|------|------|------|
| PM2.5 | a34004 | 75 | - | ug/m3 |
| PM10 | a34002 | 150 | - | ug/m3 |
| SO2 | a21026 | 150 | - | ug/m3 |
| NO2 | a21004 | 100 | - | ug/m3 |
| CO | a21005 | 10 | - | mg/m3 |
| O3 | a05024 | 200 | - | ug/m3 |
| 温度 | a01001 | 60 | -50 | ℃ |
| 湿度 | a01002 | 100 | 0 | %RH |

> 以上为国标参考值，可在 alarm_rule 表中自定义覆盖。

#### 4.2.5 API

| 接口 | 方法 | 说明 |
|------|------|------|
| `/api/alarm/list` | GET | 报警列表（分页、筛选状态/类型/设备） |
| `/api/alarm/{id}/handle` | POST | 处理报警（标记已确认/已解决） |
| `/api/alarm/stats` | GET | 报警统计（今日/本周/本月各类型数量） |
| `/api/alarm/rules` | GET/POST | 报警规则列表/新增 |
| `/api/alarm/rules/{id}` | PUT/DELETE | 修改/删除规则 |

---

### 4.3 HJ212 协议加固（P0）

#### 4.3.1 CRC 校验

依据 HJ 212-2025 附录A，CRC16 校验范围为 `CP=&&` 到 `&&` 之间的数据。

```java
// CRC16 校验（ANSI CRC16，多项式 0xA001）
public static int crc16(byte[] data) {
    int crc = 0xFFFF;
    for (byte b : data) {
        crc = (crc >> 8) ^ (b & 0xFF);
        for (int j = 0; j < 8; j++) {
            int check = crc & 0x0001;
            crc >>= 1;
            if (check == 1) crc ^= 0xA001;
        }
    }
    return crc;
}
```

#### 4.3.2 parseCP 完整改造

```java
// 依据 HJ 212-2025 表5，支持全部后缀
// 后缀列表：Rtd, Avg, Min, Max, Cou, ZsRtd, ZsAvg, ZsMin, ZsMax,
//           WcRtd, WcAvg, WcMin, WcMax, RawRtd, RawAvg, RawMax, Flag
private Map<String, FactorData> parseCP(String cp) {
    // 1. 去掉 && 边界
    // 2. 去掉尾部 CRC 残留（lastIndexOf("&&")）
    // 3. 按 ; 分割
    // 4. 每个 pair 按 = 分割 key 和 value
    // 5. key 按最后一个 - 分割为 factorCode 和 suffix
    // 6. value 中逗号后可能是 Flag 部分
    // 7. 单因子解析失败不影响其他因子
}
```

#### 4.3.3 数据标记处理

```java
// 依据 HJ 212-2025 表10
// Flag=N(有效), D(故障), C(校准), M(维护), T(超量程), Td(工况故障)
// 入库时保留原始标记，查询时可按标记过滤
```

#### 4.3.4 完整 CN 支持

```java
// 依据 HJ 212-2025 表12
switch (cmd) {
    case 2011: handleRealtimeData(device, frame, "realtime"); break;
    case 2051: handleRealtimeData(device, frame, "minutely"); break;
    case 2061: handleRealtimeData(device, frame, "hourly"); break;
    case 2031: handleRealtimeData(device, frame, "daily"); break;
    case 2013: handleRealtimeData(device, frame, "original"); break;
    case 2021: handleDeviceStatus(device, frame); break;
    case 2081: handleBootTime(device, frame); break;
    case 9015: handleHeartbeat(device); break;  // 新标准心跳
    case 9014: handleHeartbeat(device); break;  // 兼容旧标准
    case 9011: handleRequestAck(device, frame); break;
    case 9012: handleExecResult(device, frame); break;
    default: log.info("未处理命令: CN={}, MN={}", cmd, mn);
}
```

---

### 4.4 实时数据图表（P0）

#### 4.4.1 技术选型

ECharts 5.x（百度开源，中文文档完善）

#### 4.4.2 趋势数据 API

```
GET /api/device/trend?deviceId=4&factorCode=a34004&dataType=minutely&hours=24
返回：
[
  {"dataTime": "2026-05-25 10:00:00", "value": 0.0244, "flag": "N"},
  {"dataTime": "2026-05-25 10:05:00", "value": 0.0255, "flag": "N"},
  ...
]
```

#### 4.4.3 页面布局

```
┌─────────────────────────────────────────────┐
│  筛选栏：项目 | 站点 | [分钟数据 ▼] | 自动刷新  │
├─────────────────────────────────────────────┤
│  趋势图区域（可切换因子，支持缩放）             │
│  ┌──────────────────────────────────────┐   │
│  │  ECharts 折线图：最近24h数据趋势       │   │
│  └──────────────────────────────────────┘   │
├─────────────────────────────────────────────┤
│  数据表格（保留，增加排序、标记筛选）            │
└─────────────────────────────────────────────┘
```

---

### 4.5 数据归档（P0）

#### 4.5.1 分区表

```sql
ALTER TABLE device_data_rtd PARTITION BY RANGE (TO_DAYS(data_time)) (
    PARTITION p202605 VALUES LESS THAN (TO_DAYS('2026-06-01')),
    PARTITION p202606 VALUES LESS THAN (TO_DAYS('2026-07-01')),
    PARTITION p_future VALUES LESS THAN MAXVALUE
);
```

#### 4.5.2 归档策略

- 热数据：90天内，主表查询
- 冷数据：90天前，device_data.raw_message 清空（保留结构化数据）
- 定时任务：每月1号凌晨3点执行

---

### 4.6 后端架构优化（P0）

#### 4.6.1 服务拆分

```
DeviceService（200+行）→ 拆分为：
  ├─ DeviceService        → 设备CRUD、状态管理
  ├─ DeviceDataService    → 实时/历史/趋势数据查询
  ├─ AlarmService         → 报警检测、报警记录管理
  └─ DataExportService    → CSV/Excel导出
```

#### 4.6.2 批量查询优化

```java
// 当前 N+1 查询 → 改为批量
List<Long> deviceIds = devices.stream().map(Device::getId).toList();
List<DeviceData> latestList = deviceDataMapper.selectLatestByDeviceIds(deviceIds);
```

#### 4.6.3 缓存

因子配置（factor表）5分钟本地缓存，减少数据库查询。

#### 4.6.4 日志配置

```yaml
# 生产环境
logging:
  level:
    com.zhongli.yunwei: info
mybatis-plus:
  configuration:
    log-impl: org.apache.ibatis.logging.nologging.NoLoggingImpl
```

---

### 4.7 部署自动化（P0）

#### 4.7.1 deploy.sh

```bash
#!/bin/bash
set -e
SERVER="121.40.86.143"
mvn clean package -DskipTests -q
scp target/yunwei-platform-1.0.0.jar root@$SERVER:/opt/yunwei-platform/
ssh root@$SERVER "systemctl restart yunwei-platform"
sleep 8
ssh root@$SERVER "systemctl is-active yunwei-platform"
```

#### 4.7.2 systemd 服务

```ini
[Unit]
Description=Yunwei Platform
After=network.target mysql.service

[Service]
WorkingDirectory=/opt/yunwei-platform
ExecStart=/usr/bin/java -jar yunwei-platform-1.0.0.jar --spring.config.location=classpath:/,file:./application.yml
Restart=always
RestartSec=10

[Install]
WantedBy=multi-user.target
```

#### 4.7.3 健康检查

```
GET /api/health
返回：{status: "UP", uptime: 123456, memory: 128MB, hj212Port: 5212}
```

---

## 五、第二阶段：体验升级（2-4 周）

### 5.1 前端精简 + 框架化（P1）

#### 5.1.1 页面精简

当前 12 个页面精简为 7 个：

| 页面 | 合并内容 | 说明 |
|------|---------|------|
| login.html | 不变 | 登录 |
| index.html | 首页 + 统计合并 | 看板直接在首页展示 |
| data.html | 在线数据 + 历史数据 + 因子管理 | 数据相关全放一起，用Tab切换 |
| device.html | 设备管理 + 站点信息 | 设备列表里关联站点，点站点看设备 |
| task.html | 不变 | 任务管理 |
| project.html | 项目 + 人员合并 | 项目详情里直接管理人员 |
| record.html | 不变 | 运维记录 |

#### 5.1.2 导航栏

```
首页 | 数据 | 设备 | 任务 | 项目 | 运维记录
```

#### 5.1.3 data.html 内部 Tab 结构

```
+---------------------------------------------+
|  [实时数据] [历史查询] [因子配置]              |
+---------------------------------------------+
|  筛选：项目 | 站点 | [分钟数据v] | 刷新       |
+---------------------------------------------+
|  趋势图 / 数据表格（根据Tab切换）              |
+---------------------------------------------+
```

#### 5.1.4 index.html 首页看板

```
+---------------------------------------------+
|  欢迎回来，xxx                               |
+--------+--------+--------+--------+--------+
| 设备总数 | 在线数  | 离线数  | 今日报警 | 待处理  |
+--------+--------+--------+--------+--------+
|  报警趋势（7天折线图）  |  任务统计（饼图）    |
+---------------------------------------------+
|  各站点实时数据概览卡片                        |
+---------------------------------------------+
```

#### 5.1.5 技术选型

Vue 3 + Element Plus + Vite + ECharts 5.x

#### 5.1.6 迁移策略

逐页替换，不一次性重写：

```
第1周：Vue骨架 + login + index（含统计看板）
第2周：data（含Tab切换、趋势图、历史查询、因子配置）
第3周：device（含站点关联） + project（含人员管理）
第4周：task + record + 联调测试
```

### 5.2 WebSocket 实时推送（P1）

推送场景：新数据到达、设备上线/离线、报警触发、任务状态变更。

### 5.3 报表导出（P1）

日报/周报/月报，Excel + PDF。技术：EasyExcel + iText。

---

## 六、第三阶段：能力扩展（1-2 月）

### 6.1 设备地图（P2）

高德地图 JS API，站点标注 + 颜色状态 + 实时数据弹窗。

### 6.2 多协议支持（P2）

协议插件化架构：HJ212 / MQTT / Modbus。

### 6.3 数据对接（P2）

上报省级平台 + 开放 API（SpringDoc OpenAPI）。

### 6.4 数据质控（P2）

自动标记异常（值超范围、长时间不变、突变、数据缺失）+ 审核流程。

---

## 七、实施计划

### 第一阶段（第 1-2 周）

| 天 | 任务 | 产出 |
|----|------|------|
| D1 | 数据库改造(cn_code/data_type) + CN码映射 | 数据周期区分 |
| D2 | parseCP完整改造 + CRC校验 | HJ212协议加固 |
| D3 | AlarmService + 报警规则表 + 掉线检测 | 报警后端 |
| D4 | 报警API + 报警前端页面 | alarm.html |
| D5 | ECharts集成 + 趋势数据API | 趋势图 |
| D6 | data.html改造(周期切换+趋势图) | 在线数据页 |
| D7 | 数据归档 + 批量查询优化 | 性能优化 |
| D8 | 服务拆分 + 缓存 + 全局异常处理 | 后端重构 |
| D9 | deploy.sh + systemd + 健康检查 | 部署自动化 |
| D10 | 联调测试 + 修复问题 | 验收 |

---

## 八、风险评估与回滚

| 风险 | 影响 | 回滚方案 |
|------|------|---------|
| 数据库字段新增失败 | 数据写入中断 | 先在测试环境验证SQL，ALTER前备份 |
| parseCP改造引入bug | 新数据解析异常 | 保留旧jar包，systemctl回滚 |
| 报警规则误触发 | 大量无效报警 | 默认关闭报警，手动开启 |
| 分区表操作锁表 | 短暂数据写入阻塞 | 选择低峰期(凌晨3点)执行 |

---

## 九、验收标准

### 第一阶段验收
- [ ] device_data_rtd 表有 data_type 字段，查询可按周期筛选
- [ ] 在线数据页面可切换分钟/小时数据
- [ ] 趋势折线图正常显示
- [ ] 报警规则可配置，掉线报警自动生成
- [ ] 报警中心页面可查看/处理报警
- [ ] HJ212 支持全后缀(Avg/Min/Max/Rtd/Cou)
- [ ] deploy.sh 一键部署成功
- [ ] 生产环境日志不打印SQL
