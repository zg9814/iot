# 运维管理平台 V3 开发文档

文档版本：V3.1
更新日期：2026-07-20

## 1. 项目概述

项目采用 Spring Boot 单体后端和 Vue 3 PC 前端。前端生产产物构建到 Spring Boot 静态资源目录，最终以一个可执行 JAR 交付。系统同时提供 HTTP、WebSocket 和 HJ 212 TCP 服务。

```text
HJ 212 设备 -> TCP 5213 -> 报文分帧/CRC/解析 -> MySQL
                                              -> 报警/质控/评价
PC 浏览器 -> HTTP 8082 -> REST API ----------> 业务服务
                      -> WebSocket ----------> 实时通知
```

## 2. 技术栈

| 层级 | 主要组件 |
|---|---|
| Java | Java 17 |
| 后端 | Spring Boot 3.2.5、Spring MVC、WebSocket |
| 持久层 | MyBatis-Plus 3.5.5、MySQL Connector/J |
| 数据库 | MySQL 8.0 |
| 前端 | Vue 3.4、Vue Router、Pinia、Vite 5 |
| UI/图表 | Element Plus、ECharts、Leaflet |
| 实时通信 | SockJS、STOMP |
| 文件导出 | EasyExcel |
| 测试 | JUnit 5、Spring Boot Test |

## 3. 目录结构

```text
frontend/
  src/api/                   前端 API 封装
  src/components/            可复用业务组件
  src/composables/           数据、历史、导出等组合逻辑
  src/router/                PC 路由和登录检查
  src/stores/                Pinia 数据仓库
  src/utils/                 请求、鉴权、格式化、WebSocket
  src/views/                 页面
sql/                         既有数据库一次性增量脚本
src/main/java/com/zhongli/yunwei/
  config/                    MVC、拦截器等配置
  controller/                REST 控制器
  dto/                       请求/响应 DTO
  entity/                    数据实体
  interceptor/               登录和角色权限
  mapper/                    MyBatis-Plus Mapper
  service/                   业务、HJ 212、评价和台账服务
src/main/resources/
  application.yml            默认配置模板
  application-v3.yml         V3 环境配置；凭据应迁移到外部配置
  schema.sql                 新数据库初始化结构
  static/                    前端生产构建产物
src/test/                    后端单元测试
_other_files/                项目、交付和使用文档
```

## 4. 本地环境

建议版本：

- JDK 17。
- Maven 3.6 或更高。
- Node.js 18 或更高，npm 9 或更高。
- MySQL 8.0。

检查环境：

```bash
java -version
mvn -version
node -v
npm -v
mysql --version
```

## 5. 数据库准备

### 5.1 新环境

1. 创建独立数据库，例如 `yunwei_platform_v3`。
2. 使用 `src/main/resources/schema.sql` 初始化新库。
3. 使用独立数据库账号并仅授予目标库权限。
4. 将数据库连接信息放到服务器外部配置或环境变量，不提交真实口令。

### 5.2 既有环境升级

`sql/v3-*.sql` 是一次性增量迁移，不是每次启动都重复执行的脚本。升级前必须：

1. 备份目标数据库。
2. 记录已应用脚本。
3. 在同版本 MySQL 临时库演练。
4. 只对明确的目标数据库执行。
5. 验证表、字段、索引和初始化数据。

MySQL 8.0 不支持 MariaDB 风格的 `ADD COLUMN IF NOT EXISTS`。新增迁移应使用版本控制工具或查询 `information_schema` 后执行兼容 DDL。

## 6. 配置说明

主要配置项：

| 配置 | 说明 | V3 当前值 |
|---|---|---|
| `server.port` | HTTP 端口 | `8082` |
| `spring.datasource.url` | MySQL 地址和数据库 | `yunwei_platform_v3` |
| `spring.datasource.username` | 数据库用户 | 部署环境提供 |
| `spring.datasource.password` | 数据库密码 | 部署环境提供 |
| `jwt.secret` | JWT 签名密钥 | 部署环境提供 |
| `jwt.expiration` | 登录有效期，毫秒 | `86400000` |
| `hj212.port` | HJ 212 TCP 监听端口 | `5213` |
| `hj212.core-threads` | HJ 212 常驻工作线程数 | `8` |
| `hj212.max-connections` | HJ 212 长连接上限 | `128` |
| `hj212.socket-timeout-ms` | 连接无数据读取超时，毫秒 | `1800000` |
| `file.upload-dir` | 附件目录 | `/opt/yunwei-files-v3/` |

HJ 212 使用有界的“一连接一工作线程”模型。默认上限 128，能够覆盖 50 台设备长期同时在线并留有余量；正式扩容前应同步评估 JVM 内存、数据库写入能力和设备上报频率。

正式环境应使用外部 `application-v3.yml`，并限制文件权限。仓库中的配置不得作为凭据交付渠道。

## 7. 启动开发环境

### 7.1 后端

确保数据库已经启动并提供配置：

```bash
mvn spring-boot:run
```

默认配置使用 8081/5212。需要模拟 V3 时，通过命令行指定外部配置，确认不会连接生产数据库：

```bash
java -jar target/yunwei-platform-2.0.0.jar \
  --spring.config.location=classpath:/application.yml,file:./application-v3-local.yml
```

### 7.2 前端

```bash
cd frontend
npm install
npm run dev
```

Vite 默认运行在 `http://localhost:3000`，将 `/api` 和 `/ws` 代理到 `VITE_PROXY_TARGET`，未设置时为 `http://localhost:8082`。

PowerShell 示例：

```powershell
$env:VITE_PROXY_TARGET='http://localhost:8082'
npm run dev
```

## 8. 构建与测试

### 8.1 前端构建

```bash
cd frontend
npm run build
```

产物写入 `src/main/resources/static`。构建会清理旧的哈希静态文件，因此这些变动是正常的。

### 8.2 后端测试和打包

```bash
mvn test
mvn clean package -DskipTests
```

最终包：`target/yunwei-platform-2.0.0.jar`。

打包后确认静态资源存在：

```bash
jar tf target/yunwei-platform-2.0.0.jar | grep 'BOOT-INF/classes/static/index.html'
```

## 9. 后端分层约定

- Controller：参数接收、HTTP 状态和统一结果，不放复杂业务计算。
- Service：业务规则、事务边界、标准评价和跨表操作。
- Mapper：MyBatis-Plus 数据访问，不在控制器直接拼 SQL。
- Entity：数据库实体。
- DTO：复杂请求、跨表响应和对外契约。

返回值使用统一结构：

```json
{
  "code": 200,
  "data": {},
  "msg": "success"
}
```

前端请求封装位于 `frontend/src/utils/request.js`。新增接口时同时更新 `frontend/src/api/index.js`，页面不要散落原始 Axios 请求。

## 10. 登录与权限

请求首先通过认证拦截器，再通过 `RoleInterceptor`。规则概括如下：

- `admin` 可执行全部操作。
- `analyst` 可查询和导出全部业务数据，可创建报修和维保任务，但不能修改、删除、执行、审批或完结。
- `user` 的 GET 查询按 `station_member` 和 `device_member` 责任范围过滤。
- `user` 仅可执行分配给自己的任务，并可创建指派给自己的报修任务。
- 普通用户可登记物资库存流水和质控记录。
- 普通用户可处理/解决报警。
- 普通用户可登记多数追加型运行台账。
- 删除操作、基础资料写入和审批类操作默认仅限 `admin`。

前端隐藏按钮只改善体验，不是安全边界。对象范围统一通过 `AccessScopeService` 检查，负责人和自动派单通过 `ResponsibilityService` 解析。新增接口时必须同步审查角色和对象范围，并增加三个角色的测试。

`task.assignee_id` 始终保存 `sys_user.id`，页面可以显示 `member.name`，但提交时必须使用 `member.userId`。站点和设备负责人关系保存 `member.id`，每个对象最多设置一名主要负责人。

`/api/auth/me` 是前端启动时的登录探测，未登录 401 由前端静默处理；其他 401 仍应显示会话过期或登录失败提示。

## 11. HJ 212 数据处理

### 11.1 接入链路

1. TCP 接收字节流。
2. 按 `##`、长度、数据区和 CRC 分帧。
3. 处理粘包、半包和同连接多帧。
4. 校验长度和 CRC。
5. 提取 QN、ST、CN、PW、MN、Flag 和 CP。
6. 按 CN 分类解析。
7. 保存原始报文、主数据记录和因子明细。
8. 执行状态更新、报警、质控或标准评价。

### 11.2 当前 CN 约定

| CN | 用途 |
|---|---|
| `2011` | 实时监测数据 |
| `2051` | 分钟数据 |
| `2061` | 小时数据 |
| `2031` | 日数据 |
| `3020` | 设备/现场机状态，不作为污染物浓度入库 |

扩展 CN 前必须核对项目使用的 HJ 212 版本、设备厂家实现和实际原始报文，不能仅凭编号名称推断。

### 11.3 因子处理

- `Rtd`、`Avg` 保存为实测/平均数据。
- `ZsRtd`、`ZsAvg` 保存为标态数据。
- 数据标志异常时保留数据，但不参与正常浓度报警。
- `Raw*`、`Wc*`、最小/最大辅助字段不直接当作污染物浓度。
- 设备内部状态和组合编码应在解析或入库前明确过滤。

新增解析规则至少覆盖：完整帧、CRC 错误、半包、粘包、未知因子、异常 Flag、时间解析和不应入库字段测试。

## 12. 监测标准和评价

标准档案与规则由 `monitoring_standard_profile`、`monitoring_standard_rule` 等结构维护。设备通过监测场景、水体类型和标准档案匹配规则。

- 空气：小时、滑动 8 小时、日评价、IAQI/AQI。
- 水质：类别评价、目标类别、超标因子、湖库营养状态。
- 报警：标准规则只匹配对应数据周期和统计值。

修改标准值时必须保留标准编号、版本、适用对象、统计周期、单位和规则来源，并增加边界值测试。

## 13. 前端开发约定

- 路由页面放在 `views`，可复用业务区放在 `components`。
- 统一通过 API 模块访问后端。
- 设备、站点等共享列表使用 Pinia store。
- 长列表必须分页；历史大范围数据不要一次全部加载。
- 写操作提供提交中状态，防止重复提交。
- 管理员按钮使用 `useAuth()` 判断，但后端仍必须鉴权。
- 业务系统保持紧凑、可扫描的布局，避免页面层层嵌套卡片。
- 使用 Element Plus 和现有图标库，不手绘重复图标。
- 桌面和 375px 左右窄屏都要检查横向溢出和操作按钮。

## 14. 数据库设计注意事项

当前监测明细量增长较快。扩展时重点关注：

- 同一报文重传的幂等键或指纹。
- 主数据与因子明细的事务一致性。
- `(device_id, factor_code, data_type, stat_type, data_time)` 查询和唯一性策略。
- 大页码 OFFSET 查询，正式大数据环境应考虑游标分页。
- 全局按时间查询应有匹配索引或限制使用场景。
- 新增外键前评估历史数据和写入吞吐。
- `station.project_id` 是项目与站点关系的唯一业务来源，`project_station` 仅保留兼容，不再新增使用。
- `station_member` 和 `device_member` 分别维护站点、设备责任范围，关联写入必须校验成员对应账号角色为 `user`。

增加唯一约束前必须先审计并清理重复数据，不能直接在生产库执行。

## 15. 新功能开发检查表

1. 明确角色、状态流转和失败行为。
2. 确认数据模型、索引和迁移脚本。
3. 定义 Controller/DTO/Service/Mapper 边界。
4. 增加后端权限校验。
5. 增加前端 API 和页面状态。
6. 覆盖成功、空数据、重复提交、无权限和不存在记录。
7. 执行 `mvn test` 和 `npm run build`。
8. 检查桌面和窄屏布局。
9. 更新使用手册、开发文档和部署记录。
10. 部署前备份，部署后检查健康、端口和日志。

## 16. 已知技术边界

- 自定义报警持续越限状态保存在单实例内存，重启后重新计时。
- 数据库迁移仍以 SQL 文件人工管理，尚未接入 Flyway/Liquibase。
- 当前监测明细存在历史重复数据风险，正式扩容前应完成幂等和索引治理。
- HJ 212 父记录与因子明细写入需要进一步强化事务边界。
- 尚未完成 50 台以上设备的长期并发和灾难恢复演练。
- 当前版本仍按测试版本处理，安全加固和多租户不在本阶段范围内。
