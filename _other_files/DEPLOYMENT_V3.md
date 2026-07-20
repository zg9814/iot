# V3 部署与回滚手册

更新日期：2026-07-20

## 部署目标

| 项目 | 值 |
|---|---|
| systemd 服务 | `yunwei-platform-v3` |
| 部署目录 | `/opt/yunwei-platform-v3` |
| 文件目录 | `/opt/yunwei-files-v3` |
| Web 端口 | `8082` |
| HJ 212 端口 | `5213` |
| 数据库 | `yunwei_platform_v3` |

服务器和数据库密码只在受控环境提供，不写入本文档或部署脚本。

## 部署前检查

```bash
java -version
mysql --version
systemctl is-active mysql
systemctl status yunwei-platform-v3 --no-pager
curl -sS http://localhost:8082/api/health
ss -lntp | grep -E ':(8082|5213)\b'
```

确认 `/opt/yunwei-platform-v3/application-v3.yml` 的数据库名、端口和上传目录正确。更新代码时保留服务器配置，不用本地配置覆盖生产凭据。

HJ 212 连接容量默认配置如下，可通过同名环境变量覆盖：

| 配置 | 默认值 | 环境变量 |
|---|---:|---|
| `hj212.core-threads` | `8` | `HJ212_CORE_THREADS` |
| `hj212.max-connections` | `128` | `HJ212_MAX_CONNECTIONS` |
| `hj212.socket-timeout-ms` | `1800000` | `HJ212_SOCKET_TIMEOUT_MS` |

50 台设备场景不应将 `max-connections` 设置为 50，需为重连和调试连接预留容量。部署后健康接口中的 `hj212ActiveConnections` 应反映当前连接数，`hj212RejectedConnections` 应保持为 0。

## 本地构建与校验

```bash
cd frontend
npm run build
cd ..
mvn test
mvn clean package -DskipTests
sha256sum target/yunwei-platform-2.0.0.jar
```

## 数据库升级

升级前先备份目标数据库，文件名包含时间戳：

```bash
mkdir -p /opt/yunwei-platform-v3/backups
mysqldump --single-transaction --routines --triggers \
  yunwei_platform_v3 | gzip > /opt/yunwei-platform-v3/backups/yunwei_platform_v3-YYYYmmddHHMMSS.sql.gz
```

只执行尚未应用的 `sql/v3-*.sql`。这些是 MySQL 8.0 一次性版本迁移，不应重复执行；脚本必须明确作用于 `yunwei_platform_v3`，执行后检查新表、字段和索引。应用自身的 `schema.sql` 用于创建新数据库，不代替既有数据库的版本迁移。当前标准化阶段新增脚本包括：

- `v3-monitoring-standards.sql`
- `v3-air-quality-aggregation.sql`
- `v3-water-body-assessment.sql`
- `v3-quality-control.sql`
- `v3-operation-traceability.sql`
- `v3-alarm-task-closure.sql`
- `v3-material-ledger.sql`
- `v3-operation-ledgers.sql`
- `v3-standard-inspection-checklist.sql`
- `v3-parameter-change-approval.sql`
- `v3-data-validity-review.sql`
- `v3-device-operation-events.sql`
- `v3-device-technical-archives.sql`
- `v3-data-backup-ledger.sql`
- `v3-water-supplementary-monitoring.sql`
- `v3-alarm-rule-period-duration.sql`
- `v3-role-responsibility-task.sql`

本次三角色与责任范围升级必须执行 `v3-role-responsibility-task.sql`。脚本新增设备负责人表、站点主要负责人字段和关联唯一索引；历史站点仅有一名负责人时自动设为主要负责人，多人站点需部署后由管理员确认主要负责人。

## 文件部署

```bash
mkdir -p /opt/yunwei-platform-v3 /opt/yunwei-files-v3
cp /opt/yunwei-platform-v3/yunwei-platform-2.0.0.jar \
  /opt/yunwei-platform-v3/yunwei-platform-2.0.0.jar.bak-YYYYmmddHHMMSS
```

上传新 JAR 到临时文件，校验 SHA256 后原子替换：

```bash
mv /opt/yunwei-platform-v3/yunwei-platform-2.0.0.jar.new \
  /opt/yunwei-platform-v3/yunwei-platform-2.0.0.jar
systemctl daemon-reload
systemctl restart yunwei-platform-v3
```

## 部署后验证

```bash
systemctl is-active yunwei-platform-v3
curl -sS http://localhost:8082/api/health
ss -lntp | grep -E ':(8082|5213)\b'
journalctl -u yunwei-platform-v3 -n 100 --no-pager
```

健康接口同时检查 `hj212MaxConnections`、`hj212ActiveConnections`、`hj212ActiveWorkers` 和 `hj212RejectedConnections`。若拒绝计数增长，说明连接数已达到配置上限或存在异常重连。

浏览器检查：

- 未登录访问业务页应自动跳转登录页，不显示无意义的 401 提示。
- 左侧分组导航、展开/收起和窄屏抽屉正常。
- 工作台指标、报警、待办、计划、设备可用性和站点卡片排列正常。
- `http://<服务器IP>:8082/data`
- 报警规则的数据周期、统计值和持续时间。
- 空气 AQI、臭氧 8 小时评价和水质类别。
- 设备档案、证书、运维事件、补充监测及备份台账。

完整交付验收项目见 [DELIVERY_GUIDE.md](DELIVERY_GUIDE.md)，用户业务操作见 [USER_MANUAL.md](USER_MANUAL.md)。

## 回滚

如果新版本无法启动：

```bash
systemctl stop yunwei-platform-v3
cp /opt/yunwei-platform-v3/yunwei-platform-2.0.0.jar.bak-YYYYmmddHHMMSS \
  /opt/yunwei-platform-v3/yunwei-platform-2.0.0.jar
systemctl start yunwei-platform-v3
curl -sS http://localhost:8082/api/health
```

数据库变更原则上采用向前兼容的新增表、字段和索引。需要恢复数据时，先停止服务，再从部署前的压缩备份恢复到 `yunwei_platform_v3`，不得操作旧版数据库。
