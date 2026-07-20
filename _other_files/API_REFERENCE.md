# 运维管理平台 V3 API 参考

更新日期：2026-07-20
基础路径：`/api`

## 1. 通用约定

### 认证

登录成功后可使用会话 Cookie，也可将令牌放入请求头：

```http
Authorization: Bearer <token>
```

无需登录的接口：登录、注册、退出、验证码和健康检查。角色值为 `admin`、`analyst`、`user`；`analyst` 全局只读并可创建工单，`user` 查询按责任站点和设备过滤。

### 响应

```json
{
  "code": 200,
  "data": {},
  "msg": "success"
}
```

| code/HTTP | 含义 |
|---|---|
| 200 | 成功 |
| 400 | 参数或业务状态错误 |
| 401 | 未登录、令牌失效或登录失败 |
| 403 | 当前角色无操作权限 |
| 404 | 记录不存在 |
| 500 | 服务端异常 |

分页接口通常接收 `page`、`size`，返回 `records`、`total` 等分页字段。

## 2. 认证与健康

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/auth/captcha` | 获取验证码和验证码键 |
| POST | `/auth/login` | 登录 |
| GET | `/auth/me` | 当前用户；未登录返回 401 |
| POST | `/auth/logout` | 退出 |
| POST | `/auth/register` | 注册，测试版本功能 |
| GET | `/health` | 服务、PID、内存和 HJ 212 端口状态 |

## 3. 工作台

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/dashboard` | 设备、报警、任务、质控、物资、台账和站点汇总 |

## 4. 设备和监测数据

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/device/list` | 设备分页列表 |
| GET | `/device/all` | 全部设备简表 |
| GET | `/device/{id}` | 设备详情 |
| POST | `/device` | 新增设备，管理员 |
| PUT | `/device/{id}` | 修改设备，管理员 |
| DELETE | `/device/{id}` | 删除设备，管理员 |
| GET | `/device/{id}/data` | 设备最新数据 |
| GET | `/device/{id}/data/{dataType}` | 按周期获取数据 |
| GET | `/device/{id}/trend` | 趋势数据 |
| GET | `/device/{id}/history` | 历史分页数据 |
| GET | `/device/{id}/quality` | 数据质量汇总 |
| GET | `/device/{id}/water-quality` | 地表水评价 |
| GET | `/device/{id}/air-quality-index` | 空气 AQI 评价 |
| GET | `/device/{id}/factors` | 设备因子配置 |
| POST | `/device/{id}/factors` | 保存设备因子，管理员 |
| GET | `/device/map` | 地图点位数据 |
| POST | `/device/data/{dataId}/review` | 数据有效性审核 |
| GET | `/device/data/{dataId}/reviews` | 数据审核历史 |

常用 `dataType`：`realtime`、`minutely`、`hourly`、`rolling_8h`、`daily`、`daily_eval`。趋势和历史接口还可按 `factorCode`、`statType` 和时间范围筛选，具体以 Controller 参数为准。

## 5. 设备证书

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/device/certificates` | 证书分页列表 |
| GET | `/device/certificates/summary` | 有效、临期、过期汇总 |
| GET | `/device/{id}/certificates` | 指定设备证书 |
| POST | `/device/{id}/certificate` | 上传证书，`multipart/form-data` |
| POST | `/device/certificate/{id}/invalidate` | 作废证书，管理员 |
| GET | `/device/certificate/{id}/download` | 下载证书 |

## 6. 因子、标准、站点

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/factor/list` | 因子分页列表 |
| GET | `/factor/all` | 全部因子 |
| GET | `/factor/type/{deviceType}` | 按设备类型查询 |
| POST/PUT/DELETE | `/factor...` | 因子维护，管理员 |
| GET | `/standard/profiles` | 标准档案 |
| GET | `/standard/rules?profileCode=` | 标准规则 |
| GET | `/station/list` | 站点分页列表 |
| GET | `/station/all` | 全部站点 |
| GET | `/station/{id}` | 站点详情 |
| POST/PUT/DELETE | `/station...` | 站点维护，管理员 |

## 7. 报警

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/alarm/list` | 报警分页列表 |
| GET | `/alarm/latest` | 最新报警 |
| GET | `/alarm/stats` | 报警数量汇总 |
| POST | `/alarm/{id}/handle` | 处理报警 |
| POST | `/alarm/{id}/resolve` | 解决报警 |
| POST | `/alarm/{id}/task` | 报警生成任务，管理员或数据分析人员 |
| DELETE | `/alarm/{id}` | 删除报警，管理员 |
| GET | `/alarm/rule/list` | 报警规则分页列表 |
| GET | `/alarm/rule/{id}` | 报警规则详情 |
| POST | `/alarm/rule` | 新增规则，管理员 |
| PUT | `/alarm/rule/{id}` | 修改规则，管理员 |
| DELETE | `/alarm/rule/{id}` | 删除规则，管理员 |

报警规则关键字段：`deviceId`、`stationId`、`factorCode`、`alarmType`、`threshold`、`dataType`、`statType`、`duration`、`enabled`。

## 8. 任务

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/task/list` | 任务分页列表 |
| GET | `/task/due` | 到期任务 |
| GET | `/task/{id}` | 任务详情 |
| GET | `/task/{id}/inspection-template` | 巡检检查表模板 |
| POST | `/task` | 创建任务；执行人只能自建报修，分析人员/管理员可建报修和维保 |
| POST | `/task/from-quality` | 数据质量生成任务，管理员或数据分析人员 |
| PUT | `/task/{id}` | 修改或改派任务，管理员 |
| DELETE | `/task/{id}` | 删除任务，管理员 |
| POST | `/task/{id}/execute` | 提交执行记录和附件 |
| POST | `/task/{id}/approve` | 审批，管理员 |
| POST | `/task/{id}/resubmit` | 整改后重提 |
| POST | `/task/{id}/complete` | 完成任务，管理员 |
| GET | `/task/{id}/summary` | 任务汇总 |
| GET | `/task/{id}/approvals` | 审批记录 |
| GET | `/task/{id}/executions` | 执行记录 |
| GET | `/task/{id}/attachments` | 附件列表 |
| POST | `/task/{id}/upload` | 上传执行附件，任务执行人或管理员 |
| GET | `/task/{id}/export` | 导出任务 |
| GET | `/task/{id}/export-single` | 导出单个子任务 |
| POST | `/task/export-batch` | 批量导出 |

## 9. 质量控制

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/qc/plans` | 设备适用质控计划 |
| GET | `/qc/due` | 质控到期列表 |
| GET | `/qc/records` | 质控记录分页列表 |
| GET | `/qc/record/{id}` | 质控记录详情 |
| POST | `/qc/record` | 登记质控记录 |
| POST | `/qc/record/{id}/task` | 未通过记录生成任务，管理员或数据分析人员 |

## 10. 物资

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/material/list` | 物资分页列表 |
| GET | `/material/summary` | 库存和效期汇总 |
| GET | `/material/{id}` | 物资详情 |
| POST | `/material` | 新增物资，管理员 |
| PUT | `/material/{id}` | 修改物资，管理员 |
| DELETE | `/material/{id}` | 停用/删除，管理员 |
| POST | `/material/{id}/transaction` | 登记库存流水 |
| GET | `/material/{id}/transactions` | 库存流水列表 |

## 11. 运行台账

### 汇总和进出站

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/ledger/summary` | 台账待办汇总 |
| GET/POST | `/ledger/access` | 查询/登记进站 |
| POST | `/ledger/access/{id}/checkout` | 签退 |

### 参数变更

| 方法 | 路径 | 说明 |
|---|---|---|
| GET/POST | `/ledger/parameter` | 查询/申请参数变更 |
| POST | `/ledger/parameter/{id}/review` | 审批，管理员 |
| POST | `/ledger/parameter/{id}/apply` | 应用变更 |
| POST | `/ledger/parameter/{id}/verify` | 关联质控验证 |

### 设备运行事件和补测

| 方法 | 路径 | 说明 |
|---|---|---|
| GET/POST | `/ledger/operation` | 查询/登记运行事件 |
| POST | `/ledger/operation/{id}/review` | 审批，管理员 |
| POST | `/ledger/operation/{id}/start` | 开始事件 |
| POST | `/ledger/operation/{id}/recover` | 恢复和质控信息 |
| POST | `/ledger/operation/{id}/filing` | 备案，管理员 |
| GET | `/ledger/operation/{id}/supplementary` | 补测记录 |
| GET | `/ledger/operation/{id}/supplementary/factors` | 补测因子 |
| POST | `/ledger/operation/{id}/supplementary` | 上传补测资料 |
| POST | `/ledger/operation/supplementary/{id}/review` | 审核补测，管理员 |
| GET | `/ledger/operation/supplementary/{id}/download` | 下载补测附件 |

### 备份和废液

| 方法 | 路径 | 说明 |
|---|---|---|
| GET/POST | `/ledger/backup` | 查询/登记备份 |
| POST | `/ledger/backup/{id}/verify` | 恢复验证，管理员 |
| GET/POST | `/ledger/waste` | 查询/登记废液流水 |
| GET | `/ledger/waste/inventory` | 废液库存 |
| POST | `/ledger/waste/inventory/{id}/capacity` | 设置容量，管理员 |

## 12. 项目和人员

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/project/list`、`/project/{id}` | 项目查询 |
| POST/PUT/DELETE | `/project...` | 项目维护，管理员 |
| GET | `/member/list`、`/member/all`、`/member/{id}` | 人员查询 |
| POST/PUT/DELETE | `/member...` | 人员维护，管理员 |

站点和设备响应包含 `engineerIds`（`member.id`）和 `primaryEngineerId`。任务请求中的 `assigneeId` 表示 `sys_user.id`，不能提交 `member.id`。

## 13. 导出和文件

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/export/daily` | 日报导出 |
| GET | `/export/weekly` | 周报导出 |
| GET | `/export/monthly` | 月报导出 |
| POST | `/file/upload` | 通用文件上传 |
| GET | `/file/download/{fileName}` | 通用文件下载 |

导出和下载响应为二进制 Blob。前端调用时必须设置 `responseType: 'blob'`，并从响应头或业务记录获取文件名。

## 14. WebSocket

前端通过 `/ws` 建立 SockJS/STOMP 连接，用于报警和设备状态通知。REST 查询仍是业务数据的最终读取入口；WebSocket 断开不应导致数据丢失，只会影响页面即时提示。

## 15. 变更接口时的要求

1. 更新 Controller、DTO 和 Service 测试。
2. 更新 `frontend/src/api/index.js`。
3. 检查 `RoleInterceptor` 权限。
4. 对写接口考虑重复提交和幂等。
5. 对分页接口限制最大页大小。
6. 对文件接口检查类型、大小、路径和权限。
7. 更新本 API 参考和使用手册。
