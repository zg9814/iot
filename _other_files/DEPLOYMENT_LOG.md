# V3 部署记录

## 2026-07-20 三角色、责任绑定与任务流转部署

| 项目 | 结果 |
|---|---|
| 目标主机 | `123.207.218.215` |
| systemd 服务 | `yunwei-platform-v3` |
| 数据库 | `yunwei_platform_v3` |
| 数据库迁移 | `v3-role-responsibility-task.sql` 执行成功 |
| Web / HJ 212 | `8082` / `5213` |
| JAR SHA256 | `0A2D370CA6321BCF0FA0397F2F87E6DE191C6A1DFA2D0BDA3EBFDFF389956F61` |
| 前端构建 | Vite 生产构建通过 |
| 后端验证 | Maven 全量测试通过，打包成功 |
| 服务状态 | active，重启次数 0 |
| 健康检查 | 公网及本机 HTTP 200，`status=UP` |

### 数据库升级

- 新增 `device_member` 设备责任关系表。
- 新增 `station_member.is_primary`，并建立成员、站点和设备责任关系唯一索引。
- 当前业务库只有一个 `admin` 账号，尚无人员档案、执行人账号和责任绑定；自动派单需在管理页面配置执行人及责任范围后生效。

### 无备份部署

- 按交付要求，本次部署没有创建数据库、JAR、配置或文档备份。
- 已删除 `/opt/yunwei-platform-v3/backups` 中全部历史文件。
- 已删除部署目录下全部 `yunwei-platform-2.0.0.jar.bak*` 历史 JAR。
- 部署后再次检查，历史备份清单为空。

### 部署后验收

- 新进程 PID：`2846209`，启动后无新增 WARN、ERROR 或异常堆栈。
- `8082` 和 `5213` 均由新进程监听。
- 公网首页返回 HTTP 200，并加载本次前端资源 `assets/index-jBDVw4Z1.js`。
- 数据库新增表、字段及唯一索引检查通过。

## 2026-07-20 PC UI 与登录体验部署

| 项目 | 结果 |
|---|---|
| 目标主机 | `123.207.218.215` |
| systemd 服务 | `yunwei-platform-v3` |
| 数据库变更 | 无 |
| Web / HJ 212 | `8082` / `5213` |
| JAR SHA256 | `2322E435F8B9EE6A5950E298796F4F248184BD79C6898A742D699AEB2916F92F` |
| 前端构建 | Vite 生产构建通过 |
| 后端打包 | Maven BUILD SUCCESS，测试跳过 |
| 服务状态 | active、enabled |
| 健康检查 | HTTP 200、`status=UP` |

### 变更

- 顶部平铺导航改为可收起的左侧分组导航。
- 工作台改为紧凑指标、报警、待办、计划、设备可用性和站点布局。
- 统一全局视觉和登录页样式。
- 未登录 `/auth/me` 401 改为静默探测，真实登录失败和会话过期仍提示。

### 备份与验证

- 旧 JAR：`/opt/yunwei-platform-v3/backups/yunwei-platform-2.0.0.jar.20260720103153`
- 新进程 PID：`2825879`
- 公网首页、健康接口和新版 `Layout/Dashboard/Login` 静态资源均返回 HTTP 200。
- 8082 和 5213 均由新进程监听。
- 本次启动日志 41 行，未发现 ERROR、Exception 或 Failed。
- 未执行数据库迁移，未修改其他数据库。

## 2026-07-17 标准化功能部署

| 项目 | 结果 |
|---|---|
| 目标主机 | `123.207.218.215` |
| systemd 服务 | `yunwei-platform-v3` |
| 数据库 | `yunwei_platform_v3` |
| Web / HJ 212 | `8082` / `5213` |
| JAR SHA256 | `E1608AD04ED01B3E630A481C5EA896F61FA89070EE01165D4ACC132C4281487D` |
| 后端测试 | 172 项，0 失败 |
| 前端构建 | Vite 生产构建通过 |
| 服务状态 | active、enabled |
| 健康检查 | `status=UP` |

### 备份

- 数据库：`/opt/yunwei-platform-v3/backups/yunwei_platform_v3.20260717141352.sql.gz`
- 旧 JAR：`/opt/yunwei-platform-v3/backups/yunwei-platform-2.0.0.jar.20260717141352`
- 配置：`/opt/yunwei-platform-v3/backups/application-v3.yml.20260717141352`
- service：`/opt/yunwei-platform-v3/backups/yunwei-platform-v3.service.20260717141352`

数据库压缩备份已通过 `gzip -t` 校验。本次仅迁移 `yunwei_platform_v3`，未操作旧版数据库。

### 数据库升级

- 应用 16 组标准化增量迁移。
- 新增/完善监测标准、空气评价、水质评价、质控、报警任务闭环、物资、运行台账、参数审批、数据审核、设备停运、技术档案、备份和补充监测结构。
- 验收时检测到 14 个核心新增表、32 个关键字段。
- 初始化 13 个监测标准档案和 89 条标准规则。
- 报警规则已具备 `data_type`、`stat_type` 字段。

### 迁移兼容性修正

部署前发现 MySQL 8.0.46 不支持 MariaDB 风格的 `ADD COLUMN IF NOT EXISTS`，已将增量脚本调整为一次性版本迁移。

质控和参数审批脚本存在“新建表已包含字段后再次添加”的情况，已改为查询 `information_schema` 后按需执行动态 DDL。修正后的剩余迁移及应用 `schema.sql` 均在临时结构库严格演练通过，临时数据库随后删除。

### 部署后验收

- `/api/health` 返回 HTTP 200、`status=UP`、`hj212Port=5213`。
- 首页返回 HTTP 200，加载新前端资源 `assets/index-DTLpFx8C.js`。
- `8082` 和 `5213` 均由新 Java 进程监听。
- 设备数量保持 1 台，监测明细在服务恢复后继续增长。
- 新进程启动日志无 ERROR、Exception 或失败堆栈。
