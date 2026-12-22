# 外部 Agent 连接器

M8 交付物说明。代码在 `throughline-external-agent`、`throughline-codex-connector` 与
`throughline-workbuddy-connector`，实现对应技术方案 §11。

## 1. 分层

| 模块 | 职责 |
| --- | --- |
| `throughline-external-agent` | 传输（HTTP / 受限进程 / 仅人工交接）、韧性层（重试、退避、熔断）、交接包与导入审计、评审隔离守卫 |
| `throughline-codex-connector` | 需求分析师、产品方案顾问、PRD 评审员 |
| `throughline-workbuddy-connector` | PRD 编写与修订、产品需求专家咨询；API 优先，半自动交接包兜底 |

连接器只实现 M5 定义的角色端口；契约校验、状态推进与门禁仍在应用层，不因接入方式改变。

## 2. 传输

传输方式由配置决定，不写死在领域层：

- `http`：POST 最小必要输入包；幂等键、角色、任务号走请求头；密钥只通过服务端 `SecretSupplier` 注入认证头，
  不进入请求载荷。
- `process`：以本地 CLI 形式执行。每次运行使用独立临时工作目录，只写入 `input.json` 与 `run-config.json`；
  环境变量按白名单注入（不下发数据库凭据）；超时或取消时强制销毁进程；退出码非零视为传输失败。
- `manual`：没有稳定接口时使用，调用明确返回“需要人工交接”。

## 3. 韧性

`ResilientExternalAgent` 统一负责：幂等键透传、有限重试与指数退避、熔断（连续失败达阈值后打开，冷却期后试探）、
超时与取消。每次调用一定落到明确终态：

`SUCCEEDED` / `TIMED_OUT` / `CANCELLED` / `FAILED_RETRYABLE` / `FAILED_UNRECOVERABLE` /
`MANUAL_REQUIRED` / `CIRCUIT_OPEN`。

失败终态映射为端口异常：只有超时与传输错误可重试；鉴权失效、不可恢复错误、熔断与等待人工导入不重试。

## 4. 评审隔离

评审请求在出域前由 `ReviewIsolationGuard` 再核对一次：输入包中不得出现
`authorPrivateNotes`、`clarificationHistory`、`expertAdvice`。上下文组装器已经保证隔离，
这里防止后续改动破坏隔离。Codex 需求分析与评审使用不同运行配置档案（`profile`）。

## 5. 半自动交接

没有稳定接口时，WorkBuddy 连接器导出标准交接包（输入包 + 说明 + 输入摘要），并以
`MANUAL_REQUIRED` 结束本次调用；人工导入结果后，同一幂等键的下次调用直接复用导入结果。

导入保留输入摘要、操作人与时间，并通过 `AuditRecorder` 写入 `HANDOFF_IMPORT` 审计记录。
M9 起可通过 `POST /api/handoffs/{packageId}/import` 导入（需启用 WorkBuddy 连接器并校验项目权限），
请求体为 `{"payload":"<契约 JSON 对象>"}`；同一任务重复导入不重复写审计。

## 6. 外部 Agent 无数据库写权限

- 连接器模块的 enforcer 规则禁止依赖 `throughline-persistence`、PostgreSQL 驱动与 Spring JDBC/JPA，
  构建期强制。
- 出域请求只携带最小必要输入包与运行配置，不含数据库地址、凭据或内部状态。
- 外部 Agent 的输出仍按不可信数据处理：先过版本化契约校验与领域校验，再形成候选产物。

## 7. 配置

```yaml
throughline:
  codex:
    enabled: false           # 启用后注册分析师 / 顾问 / 评审员端口
    transport: http          # http / process / manual
    endpoint: https://...
    auth-header: ${CODEX_AUTH_HEADER}
    max-attempts: 3
  workbuddy:
    enabled: false
    transport: http
    endpoint: https://...
    auth-header: ${WORKBUDDY_AUTH_HEADER}
    handoff-root: ./handoff
```

两个连接器都启用时，`throughline-app` 的 `AgentWorkflowConfiguration` 才装配真实的工作流执行器与 Outbox 桥接；
否则应用仍可由可回放 Fake 驱动（测试与本地演示）。

## 8. 本里程碑不做

- RAG、MCP 与 Spring AI 增强（M10）。
- 外部 Agent 侧的具体协议细节：接口形态仍待技术验证，连接器只依赖已定义的传输契约。
- 交接包列表 / 状态查询与工作台内导入界面（M9 只提供导入 HTTP 端点）。
