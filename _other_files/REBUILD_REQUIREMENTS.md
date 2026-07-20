# yunwei-platform 重构需求文档

> 编写时间：2026-05-25
> 基于：现有项目 + HJ 212-2025 标准 + OPTIMIZATION_PLAN.md

---

## 一、项目概述

运维管理平台，用于环保监测站点的设备数据采集、运维任务管理和人员协同。

**技术栈：**
- 后端：Spring Boot 3.2.5 / MyBatis-Plus / MySQL 8.0 / Java 17
- 前端：Vue 3 + Element Plus + Vite + ECharts 5.x
- 协议：HJ 212-2025（TCP 数据采集）

**项目路径：** 新建文件夹（不在现有目录覆盖）

---

## 二、核心功能模块

### 2.1 数据采集（HJ212 TCP 服务）

- TCP 服务监听 5212 端口，接收 HJ212 设备报文
- 依据 HJ 212-2025 标准解析：
  - CN 命令：2011(实时)、2051(分钟)、2061(小时)、2031(日)
  - 数据字段：xxxxxx-Rtd/Avg/Min/Max/Cou/Flag
  - 数据标记：N(有效)、D(故障)、C(校准)、M(维护)、T(超量程)
  - 心跳：CN=9015
- 入库时区分 data_type（minutely/hourly/daily）和 stat_type（Avg/Min/Max/Rtd）
- CRC16 校验（ANSI CRC16，多项式 0xA001）
- 解析异常容错：单因子失败不影响其他因子

### 2.2 数据查看（前端核心页面）

**实时数据页：**
- 按站点/项目筛选设备
- 每个设备显示最新一条数据（因子值 + 标记）
- 支持切换数据周期（分钟数据 / 小时数据）
- 30 秒自动刷新
- 因子值超限标红

**趋势图：**
- 选择设备 + 因子 → 显示最近 24h 折线图（ECharts）
- 支持缩放、悬停查看具体值
- 可切换分钟/小时数据

**历史查询：**
- 按设备 + 时间范围查询
- 支持导出 CSV

### 2.3 掉线报警

- 设备超过 1 小时无数据 → 自动标记离线 + 生成掉线报警
- 因子值超限 → 生成超标报警
- 报警去重：同一设备+因子+类型，10 分钟内不重复
- 报警列表：显示设备名、因子、类型、触发值、阈值、时间、状态
- 报警处理：确认 / 已解决，记录处理人和备注
- 报警规则管理：可按站点/设备/因子自定义阈值

### 2.4 设备管理

- 设备列表：名称、MN 编号、类型、所属站点、在线状态
- 设备 CRUD（管理员权限）
- 设备类型：air(空气)、water(水质)、noise(噪声)
- 设备详情：基本信息 + 最新数据 + 历史趋势

### 2.5 站点信息录入

- 站点列表：名称、位置、负责人、联系电话
- 站点 CRUD
- 站点与设备关联（一个站点多个设备）
- 站点与项目关联

### 2.6 项目管理

- 项目列表：名称、负责人、起止日期、状态
- 项目 CRUD
- 项目关联站点
- 项目关联人员

### 2.7 运维任务下发与记录

**任务类型：**
- 报修任务：工程师提交 → 主管审批 → 完成
- 日常任务：主管创建（指定站点、设备、频次、执行人）→ 工程师按频次执行

**任务流程：**
- 创建任务（关联站点、设备、内容）
- 指定执行人
- 执行人填报执行记录（内容 + 附件）
- 主管审批（通过/驳回 + 备注）
- 任务完成

**附件：**
- 支持上传图片、文档
- 文件存储在服务器 /opt/yunwei-files/

### 2.8 因子管理

- 因子列表：编码、名称、单位、设备类型、报警上限/下限
- 因子 CRUD
- 依据 HJ 212-2025 附录 B 预置常用因子

### 2.9 用户与权限

- 两种角色：admin(主管)、user(工程师)
- JWT 认证
- 主管：全部功能
- 工程师：查看数据、提交报修、填报执行记录

### 2.10 首页看板

- 设备统计：总数、在线数、离线数、在线率
- 任务统计：待审批、进行中、已完成
- 最新报警列表（前 5 条）
- 各站点实时数据概览卡片

---

## 三、前端要求

### 3.1 页面结构（7 个页面）

| 页面 | 功能 | 路由 |
|------|------|------|
| 登录 | 用户名密码登录 | /login |
| 首页 | 看板（设备统计 + 任务统计 + 报警 + 站点概览） | / |
| 数据 | Tab切换：实时数据 / 历史查询 / 因子配置 | /data |
| 设备 | 设备列表 + 站点信息（Tab切换或侧边栏） | /device |
| 任务 | 任务列表 + 创建 + 审批 + 执行记录 | /task |
| 项目 | 项目列表 + 人员管理 | /project |
| 报警 | 报警列表 + 处理 + 规则管理 | /alarm |

### 3.2 导航栏

```
首页 | 数据 | 设备 | 报警 | 任务 | 项目
```

右上角：用户名 + 退出按钮

### 3.3 UI 规范

- Element Plus 组件库
- 响应式布局（支持手机端查看数据）
- 表格统一用 el-table
- 表单统一用 el-form
- 弹窗统一用 el-dialog
- 图表用 ECharts

---

## 四、后端要求

### 4.1 包结构

```
com.zhongli.yunwei
├── config/          # 配置（CORS、MyBatis、WebSocket）
├── common/          # 通用类（Result、JwtUtil、PageQuery）
├── interceptor/     # 拦截器（Auth、Role）
├── entity/          # 实体类
├── mapper/          # MyBatis Mapper
├── service/         # 业务逻辑
│   ├── HJ212Service         # HJ212 TCP 采集
│   ├── DeviceService        # 设备管理
│   ├── DeviceDataService    # 数据查询（实时/历史/趋势）
│   ├── AlarmService         # 报警检测与管理
│   ├── TaskService          # 任务管理
│   ├── ProjectService       # 项目管理
│   ├── StationService       # 站点管理
│   ├── MemberService        # 人员管理
│   └── DataArchiveService   # 数据归档
├── controller/      # API 接口
└── YunweiApplication.java
```

### 4.2 API 规范

- 统一前缀：/api
- 统一返回格式：{code: 200, data: ..., msg: ...}
- 分页：page + size 参数，返回 {total, records}
- 认证：Authorization: Bearer <token>
- 角色控制：@RequireRole("admin")

### 4.3 数据库

- 字段命名：下划线风格
- 主键：BIGINT AUTO_INCREMENT
- 时间字段：DATETIME，DEFAULT CURRENT_TIMESTAMP
- 新表需要建表 SQL

---

## 五、数据库设计（关键表）

### device（设备表）
- id, name, mn(UNIQUE), type, station_id, ip_address, port, protocol, status, last_online_at, remark, created_at

### device_data（原始数据表）
- id, device_id, mn, data_time, cn_code, data_type, flag, raw_message, created_at

### device_data_rtd（因子数据表）
- id, data_id, device_id, factor_code, factor_value, factor_flag, data_type, stat_type, data_time, created_at

### factor（因子配置表）
- id, code(UNIQUE), name, unit, standard_value, alarm_upper, alarm_lower, device_type, enabled, sort_order, created_at

### station（站点表）
- id, name, location, equipment, operator, phone, created_at

### project（项目表）
- id, name, manager, start_date, end_date, status, description, created_at

### project_station（项目站点关联）
- id, project_id, station_id

### project_member（项目人员关联）
- id, project_id, member_id, role

### member（人员表）
- id, user_id, name, position, phone, email, created_at

### sys_user（用户表）
- id, username, password, real_name, role, created_at

### task（任务表）
- id, type, title, parent_id, station_id, equipment, content, price, frequency, creator_id, assignee_id, status, reject_reason, next_execute_at, created_at, updated_at

### task_approval（审批记录）
- id, task_id, approver_id, action, reason, created_at

### task_execution（执行记录）
- id, task_id, executor_id, execute_time, content, created_at

### task_attachment（任务附件）
- id, task_id, execution_id, file_name, file_path, file_size, uploader_id, created_at

### record（运维记录）
- id, title, type, project_id, task_id, uploader, file_name, file_path, file_size, description, created_at

### alarm_rule（报警规则）
- id, name, station_id, device_id, factor_code, alarm_type, threshold, duration, enabled, notify_method, created_at

### alarm_record（报警记录）
- id, device_id, factor_code, alarm_type, alarm_value, threshold_value, data_time, status, handler_id, handle_time, handle_remark, created_at

---

## 六、现有代码可复用部分

以下文件逻辑基本正确，可直接复用或小幅修改：

- HJ212Service.java（parseCP、parseFrame、CN路由、CRC16）
- AlarmService.java（checkData、isDuplicateAlarm、getActiveRules）
- AlarmController.java（完整CRUD）
- HealthController.java
- DataArchiveService.java
- JwtUtil.java
- AuthInterceptor.java / RoleInterceptor.java
- Result.java / PageQuery.java
- 所有 Entity 类
- 所有 Mapper 接口

---

## 七、部署要求

- 本地开发：`mvn spring-boot:run`，端口 8081
- 服务器部署：打包 jar → scp → java -jar 启动
- 配置文件：application.yml（数据库连接、JWT 密钥、HJ212 端口）
- systemd 服务配置（可选）
