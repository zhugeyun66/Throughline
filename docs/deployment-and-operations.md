# 部署与运维手册

M11 生产化交付物。覆盖部署单元、配置、数据库与迁移、备份恢复、可观测性、安全合规、
故障处理与恢复演练（对应技术方案 §15、§16、§19、§20）。

> 从零建库、表初始化、首次启动与服务器发布的分步命令见
> [`startup-and-deployment-guide.md`](startup-and-deployment-guide.md)；本文侧重长期运维、指标与安全策略。

## 1. 部署单元与扩展决策

当前采用**模块化单体**：`throughline-app` 一个进程同时提供 REST/SSE、三栏工作台静态资源（可独立部署）、
Outbox Worker（进程内轮询）与上下文存储连接池；`throughline-workbench` 为独立静态前端。

**当前决策（按并发与数据量）**：

- **不拆分独立 Worker**：Outbox 通过 `FOR UPDATE SKIP LOCKED` 租约领取，单实例内轮询即可；
  只有当 Outbox 积压持续 > 5000 条、租约争用明显或需要独立弹性扩缩时，才将 `OutboxWorker` 拆为独立进程
  （同一数据库与代码，只需移出 HTTP 模块）。
- **不拆分上下文库**：`agentscope_runtime` 使用独立 schema、独立连接池（`throughline.agent-context.max-pool-size`，默认 4），
  与业务库共实例；当上下文连接池占用业务实例 CPU/IO 超过 30%，或合规要求独立存储时，把
  `throughline.agent-context.url` 指向独立 PostgreSQL 实例即可，无需改代码。
- **不引入消息队列**：Outbox 表即事务性队列，避免双写；只有多实例轮询导致数据库压力不可接受、
  或需要跨系统事件分发时才引入 MQ，并保持 Outbox 为事实源。
- **分区策略**：当前数据量不启用表分区（避免 PK/FK 与在线迁移风险）。当 `workflow_event` 或
  `agent_context_entry` 单表超过约 5000 万行或 VACUUM/索引维护成为瓶颈时，按 `occurred_at` / `created_at`
  做按月 RANGE 分区；模板与步骤见 `docker/postgres/ops/partition-template.sql`。归档与脱敏已先行落地，
  见 §4。

## 2. 构建与启动

```powershell
# 后端（JDK 17；本机 JAVA_HOME 示例）
$env:JAVA_HOME = "D:\Dev\SDK\jdk\jdk-17.0.2"
mvn -B clean verify

# 前端（Node 22）
cd throughline-workbench
npm ci
npm test
npm run build        # 产物 dist/，可交给 Nginx 或由独立静态站点托管
```

启动生产 profile：

```powershell
java -jar throughline-app/target/throughline-app-0.1.0-SNAPSHOT-exec.jar `
  --spring.profiles.active=prod
```

必需环境变量（`application.yml` 已提供默认值）：

| 环境变量 | 说明 |
| --- | --- |
| `THROUGHLINE_DB_URL` / `THROUGHLINE_DB_USER` / `THROUGHLINE_DB_PASSWORD` | 业务库（PostgreSQL 17，需 pgvector 扩展用于知识检索） |
| `THROUGHLINE_AGENT_CONTEXT_DB_URL` / `_USER` / `_PASSWORD` | Agent 运行上下文库；默认复用业务库 |
| `THROUGHLINE_PORT` | HTTP 端口（默认 8080） |
| `THROUGHLINE_HANDOFF_ROOT` | 半自动交接包目录（默认 `./handoff`，需持久化卷与备份） |
| `THROUGHLINE_AI_ENABLED` + `throughline.ai.*` | Spring AI 可选增强，默认关闭；模型/Embedding 需宿主提供 Bean |
| `SPRING_PROFILES_ACTIVE=prod` | 生产日志格式、限流阈值与健康检查细节策略 |

生产注意事项：密钥只通过环境变量/密钥管理注入，不写入 YAML 或日志；健康检查用
`/actuator/health`（含 liveness/readiness probe），对外只暴露必要的反向代理入口；
`/actuator/metrics` 与 `/actuator/prometheus` 仅对监控网段开放。

## 3. 数据库、迁移与备份

- 业务库迁移：`throughline-persistence` 的 Flyway `V1`–`V6`（V5 知识库/工具审计，V6 生产索引）。
- 上下文库迁移：`agentscope_runtime` 独立迁移 `V1`（会话/条目/检查点）与 `V2`（归档与状态索引）。
- 两者启动时自动迁移；升级前先备份，禁止手工改 `flyway_schema_history`。
- 本地/测试环境 `docker-compose.yml` 使用 `pgvector/pgvector:pg17` 并初始化 `throughline` schema 与 `vector` 扩展。

备份与恢复（恢复演练步骤）：

```bash
# 逻辑备份（业务库与上下文库相同时一份即可；独立实例时分别执行）
pg_dump -Fc -h <host> -U throughline -d throughline -f throughline-$(date +%F).dump

# 恢复演练（在隔离实例执行，不覆盖生产）
createdb -h <host> -U throughline throughline_restore
pg_restore -h <host> -U throughline -d throughline_restore --clean --if-exists throughline-$(date +%F).dump
# 启动应用指向恢复库，检查 /actuator/health 与 /actuator/prometheus 指标，验证历史工作流可读取与导出
```

恢复后校验点：

1. `throughline.flyway_schema_history` 全部迁移 `success=true`；`agentscope_runtime` 同理。
2. 抽样工作流状态、事件序号连续性（`workflow_event` 无重复 `(workflow_id, sequence)`）；
3. Outbox 中 `CLAIMED` 任务等待租约过期后会被新 Worker 自动接管；`PROCESSED` 不应回退；
4. 已导出工作流可重复下载同一份 PRD（导出时间取持久化事件时间，内容一致）。

## 4. 上下文归档与保留

- `AgentContextRetentionService.archiveDue(now)`：对「已关闭超过 `retention-days`」或「`expires_at` 已过期」的会话执行归档，
  把上下文条目载荷替换为 `{"archived":true}`（保留序号、类型、哈希与时间等审计信息），会话状态置 `ARCHIVED`，
  之后不可读写与恢复。
- 定时任务 `ContextRetentionScheduler` 由 `throughline.agent-context.retention.enabled` 控制（默认启用），
  默认每小时执行、单批 100 个会话；相关配置：`retention-days`（默认 30）、`batch-size`、`interval`、`initial-delay`。
- 归档量可通过指标 `throughline_context_sessions{status="ARCHIVED"}` 与
  `throughline_context_archived_entries{type="redacted"}` 观察。
- 按月分区模板见 `docker/postgres/ops/partition-template.sql`（不作为默认迁移执行）。

## 5. 可观测性与链路

- **指标**：`/actuator/prometheus`（Micrometer + Prometheus Registry）。关键指标：
  - HTTP：`throughline_http_requests{method,path,status}`、`throughline_http_latency`、`throughline_http_rate_limited`
  - SSE：`throughline_sse_subscribers`、`throughline_sse_subscribes`、`throughline_sse_replayed_events`、`throughline_sse_published_events`
  - 业务：`throughline_workflows{state}`、`throughline_agent_runs{status}`、`throughline_review_findings{scope}`、
    `throughline_decisions{status="PENDING"}`、`throughline_knowledge_documents{status="APPROVED"}`
  - 上下文：`throughline_context_sessions{status}`、`throughline_context_archived_entries{type="redacted"}`
  - Spring AI（启用后）：`throughline_ai_model_*`、`throughline_ai_knowledge_*`、`throughline_ai_tool_*`（见 `docs/spring-ai-support.md`）
- **链路**：`TraceIdFilter` 读取/生成 `X-Trace-Id`（8–64 位安全字符），写入响应头与 MDC（`traceId`、`workflowId`），
  生产日志格式包含 `[traceId] [workflowId]`；所有请求结束清理 MDC。
- **脱敏**：`SensitiveDataMasker` 对日志/错误摘要中的 `password/token/secret/api_key`、Bearer 令牌、邮箱、
  手机号与身份证号做掩码；日志只记录摘要、哈希与结构化错误，完整内容从受控产物版本读取。
- **业务质量**：模板完整度、需求覆盖率、验收结果在查询 DTO 与离线评测集中分别呈现，互不替代；
  离线评测集见 `docs/evaluation-set.md`。

## 6. 安全与合规

- **身份**：当前接口层从 `X-Actor-Id` / `X-Actor-Role` 解析身份，项目成员关系由 `throughline.security.members` 配置（默认拒绝）；
  企业 SSO / OIDC 在接入层替换 `ActorResolver` 即可，领域与 API 契约不变。
- **高权限审计**：基线冻结、用户决策、最终导出、交接包导入写入 `throughline.audit_log`；
  `GET /api/projects/{projectId}/audit` 仅产品决策人可读，返回动作、操作人/角色、资源版本、幂等键、工作流与时间，
  不保存完整业务正文。
- **限流与熔断**：`POST/GET /api/**` 按操作人（缺失时按 IP）滑动窗口限流，超限返回 429 `RATE_LIMITED` 与
  `Retry-After`（默认 300 次/60 秒，可用 `throughline.observability.rate-limit.*` 调整；`/mcp` 由 M10 工具网关独立限流）；
  外部 Agent 调用由 `ResilientExternalAgent` 的重试、熔断与超时终态约束；AI 调用失败有观测指标但不影响核心流程。
- **MCP 工具**：仅白名单只读工具，写操作只能走用户命令；所有调用（含拒绝）审计到 `throughline.tool_call_audit`。
- **导出安全**：导出器按允许列表清洗 HTML/注释/危险链接，导出只包含验收通过的 PRD 正文与版本信息。
- **密钥**：数据库、模型、连接器凭据只在服务端通过环境变量与 `SecretSupplier` 注入，不进入请求载荷、产物或日志。

## 7. 运行手册（常见故障）

| 现象 | 排查 | 处理 |
| --- | --- | --- |
| `/actuator/health` DOWN | 数据库连接、Flyway 迁移、上下文库连接 | 检查连接串/凭证与数据库状态；迁移失败禁止跳过，先修复脚本或恢复备份 |
| Outbox 积压 / 任务停滞 | `SELECT status, count(*) FROM throughline.outbox_event GROUP BY status` | 检查 Worker 日志与外部 Agent 熔断状态；`CLAIMED` 超过租约（5 分钟）会自动回收；`FAILED` 会被重新领取 |
| 工作流停在 `FAILED` | 查询 `failure_code`、`workflow_event` 与 `agent_run` 错误摘要 | 修复原因后由恢复路径/人工重试或取消；不要手工改状态列 |
| AI 模型/检索超时 | `throughline_ai_model_calls{outcome="error"}`、检索失败指标 | 检查模型提供方与 `throughline.ai.*`；RAG 失败会降级为无参考知识，不阻断核心流程 |
| 频繁 429 | `throughline_http_rate_limited` | 核对调用方是否复用同一 `X-Actor-Id`；按需调整限流窗口/阈值或增加请求节流 |
| SSE 断线 | 前端自动重连并携带 `Last-Event-ID` 补取 | 无需人工介入；必要时让前端从 `/events?afterSequence=N` 补取 |
| 上下文表膨胀 | `throughline_context_sessions`、归档指标 | 调整 `retention-days` 与批大小；确认归档任务在运行；数据量达标后启用分区模板 |
| 导出文件不一致 | 检查工作流状态与 `exported_prd_version` | 导出时间取 `PRD_EXPORTED` 事件时间；重复下载应逐字一致 |

## 8. 故障恢复演练（季度演练，CI 自动回归）

1. **Worker 崩溃与租约回收**：创建流程后模拟 Worker 领取任务但未处理即崩溃；确认租约未过期前其他 Worker 无法抢占，
   过期后新 Worker 接管，流程继续到 `EXPORTED`，产物无重复、事件序号无重复、审计不重复。
   自动化：`WorkflowApiIT.expiredWorkerLeaseIsRecoveredWithoutDuplicateArtifactsOrEvents`。
2. **上下文检查点恢复**：换会话/Worker 后从安全检查点恢复，孤立轮次作废；评审会话无法恢复其他角色会话。
   自动化：`AgentSessionServiceIT`、`AgentContextRetentionIT`。
3. **SSE 断线重连**：连接断开后按 `Last-Event-ID`/`afterSequence` 补取，前端按序号去重，重连后状态一致。
   自动化：`WorkflowApiIT.streamResumesFromLastEventIdHeaderWhenProvided`、前端 `workflowSync.test.ts`。
4. **导出与审计一致性**：导出后重复下载一致、审计仅记录一次、高权限动作可查询；失败时状态保持 `ACCEPTANCE_READY`。
   自动化：`WorkflowApiIT`、`ExportTest`。
5. **数据库恢复**：按 §3 在隔离实例执行备份恢复并校验迁移历史、工作流读取、导出下载与 Outbox 租约回收。

## 9. 发布与回滚清单

- [ ] `mvn -B clean verify` 与 `npm test && npm run build` 通过（CI 同步执行）
- [ ] `mvn -B -Pdependency-audit validate` 通过
- [ ] 数据库备份完成；确认迁移版本（业务库 V6、上下文库 V2）与回滚策略（向前修复优先，不手改历史表）
- [ ] 环境变量/密钥核对（数据库、模型、交接目录持久化卷）
- [ ] 部署后检查 `/actuator/health`、`/actuator/prometheus` 指标出现、`X-Trace-Id` 回显、限流阈值
- [ ] 冒烟：创建工作流 → 回答澄清 → 确认基线 → 导出 → 审计查询
- [ ] 回滚：回退应用镜像/包版本；若新迁移仅新增索引/表（V5/V6/V2）可保留向前兼容，否则按备份恢复计划执行
