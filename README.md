# 运维管理平台 V3

面向空气自动监测站和地表水自动监测站的运维管理平台，提供 HJ 212 数据接入、监测评价、设备、报警、任务、质控、物资和运行台账管理。

## 文档入口

- [使用手册](_other_files/USER_MANUAL.md)：运维主管和运维人员的完整页面操作、业务闭环及常见问题。
- [开发文档](_other_files/DEVELOPMENT_GUIDE.md)：架构、环境、构建、HJ 212、权限和扩展约定。
- [API 参考](_other_files/API_REFERENCE.md)：REST、文件、WebSocket 和响应约定。
- [交付文档](_other_files/DELIVERY_GUIDE.md)：交付物、环境、验收、培训、回滚和签收。
- [部署手册](_other_files/DEPLOYMENT_V3.md)：V3 部署、数据库升级和回滚步骤。
- [部署记录](_other_files/DEPLOYMENT_LOG.md)：实际版本、哈希、备份及验证结果。
- [标准化说明](_other_files/STANDARD_COMPLIANCE.md)：适用标准、数据规则和能力边界。
- [详细项目说明](_other_files/README.md)：功能、技术栈和项目结构。

## 快速构建

环境要求：JDK 17、Maven 3.6+、Node.js 18+、MySQL 8.0+。

```bash
cd frontend
npm install
npm run build
cd ..
mvn test
mvn clean package -DskipTests
```

最终交付包为 `target/yunwei-platform-2.0.0.jar`，前端生产资源已经包含在 JAR 中。

## 当前 V3 运行参数

| 项目 | 值 |
|---|---|
| Web 端口 | `8082` |
| HJ 212 TCP 端口 | `5213` |
| 数据库 | `yunwei_platform_v3` |
| systemd 服务 | `yunwei-platform-v3` |
| 部署目录 | `/opt/yunwei-platform-v3` |

账号、服务器、数据库和 JWT 凭据不写入仓库，通过受控渠道单独移交。
