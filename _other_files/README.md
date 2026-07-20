# yunwei-platform V3

环保监测运维平台，面向空气自动监测站、地表水自动监测站和日常运维管理。系统包含 HJ 212 数据接入、监测数据评价、质量控制、报警处置、任务闭环和运行台账。

## 技术栈

| 层级 | 技术 |
|---|---|
| 后端 | Spring Boot 3.2.5、Java 17、MyBatis-Plus 3.5.5 |
| 数据库 | MySQL 8.0 |
| 前端 | Vue 3、Vite 5、Element Plus、ECharts |
| 实时通信 | HJ 212 TCP、WebSocket/SockJS/STOMP |
| 构建 | Maven、npm |

## 当前功能

- HJ 212 报文分帧、CRC 校验、粘包/半包处理和原始报文留存。
- 实时、分钟、小时、日数据及 `Rtd`、`Avg`、`ZsRtd`、`ZsAvg` 解析。
- 空气质量小时值、臭氧滑动 8 小时、日评价和 AQI 展示。
- 地表水类别评价，区分河流、湖泊和水库，支持湖库营养状态评价。
- 数据有效性审核、质控记录、异常任务和处置闭环。
- 报警规则、持续越限、报警删除、报警转任务和任务关闭报警。
- 标准化巡检、参数变更审批、设备停运/恢复、人工补充监测台账。
- 设备技术档案、检定校准证书、物资、废液、备份和恢复验证台账。
- 运维主管/admin 与普通运维人员权限区分。

## 文档导航

| 文档 | 主要读者 | 内容 |
|---|---|---|
| [USER_MANUAL.md](USER_MANUAL.md) | 运维主管、运维人员 | 登录、配置、数据、报警、任务、质控和台账完整操作手册 |
| [DEVELOPMENT_GUIDE.md](DEVELOPMENT_GUIDE.md) | 开发和维护人员 | 架构、环境、构建、权限、HJ 212、标准评价和扩展约定 |
| [API_REFERENCE.md](API_REFERENCE.md) | 前后端开发、集成人员 | REST、文件、WebSocket 和权限约定 |
| [DELIVERY_GUIDE.md](DELIVERY_GUIDE.md) | 项目经理、交付和接收人员 | 交付物、环境、验收、培训、回滚和签收清单 |
| [DEPLOYMENT_V3.md](DEPLOYMENT_V3.md) | 实施和服务器运维 | V3 部署、数据库升级、验证和回滚命令 |
| [DEPLOYMENT_LOG.md](DEPLOYMENT_LOG.md) | 实施和审计人员 | 实际部署版本、哈希和备份位置 |
| [STANDARD_COMPLIANCE.md](STANDARD_COMPLIANCE.md) | 业务、质控和技术人员 | 标准依据、数据处理规则和已知边界 |

`OPTIMIZATION_PLAN.md`、`CODE_REVIEW_V2.md` 和 `REBUILD_REQUIREMENTS.md` 属于历史评估资料，不作为当前用户操作和正式交付依据。

## 本地构建

环境要求：JDK 17、Maven 3.6+、Node.js 18+、MySQL 8.0+。

```bash
cd frontend
npm install
npm run build
cd ..
mvn clean package -DskipTests
```

前端产物写入 `src/main/resources/static`，最终文件为 `target/yunwei-platform-2.0.0.jar`。

完整测试：

```bash
mvn test
```

## V3 运行参数

| 项目 | 值 |
|---|---|
| systemd 服务 | `yunwei-platform-v3` |
| 部署目录 | `/opt/yunwei-platform-v3` |
| 上传目录 | `/opt/yunwei-files-v3` |
| Web 端口 | `8082` |
| HJ 212 TCP 端口 | `5213` |
| 数据库 | `yunwei_platform_v3` |
| 配置文件 | `/opt/yunwei-platform-v3/application-v3.yml` |

生产凭据不得提交到代码库。服务器上的 `application-v3.yml` 是部署时的配置来源，更新 JAR 时默认保留该文件。

## 项目结构

```text
frontend/                         Vue PC 前端
sql/                              V3 增量数据库脚本
src/main/java/.../controller/     REST 接口
src/main/java/.../service/        业务与标准评价
src/main/resources/schema.sql     新数据库初始化及兼容升级
src/main/resources/static/        前端生产构建产物
yunwei-platform-v3.service        V3 systemd 服务模板
```

## 当前验证基线

- 后端：172 项测试通过，0 失败。
- 前端：Vite 生产构建通过。
- PC 工作台：1265px 桌面、375px 窄屏、导航展开/收起检查通过。
- 当前部署 JAR SHA256：`2322E435F8B9EE6A5950E298796F4F248184BD79C6898A742D699AEB2916F92F`。
- 实际部署和备份信息见 [DEPLOYMENT_LOG.md](DEPLOYMENT_LOG.md)。
