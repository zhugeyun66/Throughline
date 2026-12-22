# Agent 上下文存储与会话隔离

M6 交付物说明。代码在 `throughline-agent-context-store` 与 `throughline-agentscope-adapter`，
实现对应技术方案 §9.2、§9.4 与 §12。

## 1. 存储布局

运行上下文使用独立 schema `agentscope_runtime`，与业务库共用实例但独立迁移位置与连接池。

| 表 | 内容 |
| --- | --- |
| `agent_session` | 会话元数据：租户、项目、工作流、角色、目的、角色规范版本、输入产物版本、状态、外部会话标识、乐观锁版本 |
| `agent_context_entry` | 有序上下文条目：按 `session_id + sequence` 追加，带幂等键、内容哈希与状态 |
| `agent_checkpoint` | 检查点：可安全恢复的最大序号、绑定的正式产物版本、幂等键 |
| `agentscope_sessions` | AgentScope 官方 `PostgresAgentStateStore` 的状态表（`agent_state`、`memory_messages` 等） |

上下文条目载荷按原文保存为 `TEXT`：JSONB 会规范化空白与键序，导致内容哈希无法复核。

## 2. 会话边界与复用

会话标识 = `角色 + 项目 + 工作流 + 绑定键`（`SessionPolicy`）。绑定键规则：

| 角色 | 绑定键 | 效果 |
| --- | --- | --- |
| 需求分析师 | 澄清阶段键 | 多轮澄清复用；基线冻结或用户重新开始后换新键 |
| PRD 作者 | 需求基线版本 + 模板版本 | 同一基线上的修订继承上下文；基线或模板变更后新建会话 |
| PRD 评审员 | PRD 版本 + 评审轮次 | 每轮独立评审新建会话；复查显式携带上一轮问题，不依赖会话记忆 |
| 产品需求专家 | 触发点 + 咨询主题 | 按主题有界 |
| 产品方案顾问 | 主题 | 按主题有界 |

模板结构检查是确定性 Java 服务，不建模成 Agent，不建立会话。

## 3. 不变量

1. **上下文不得领先于正式产物**：条目状态为 `ACTIVE` → 绑定产物后 `COMMITTED`；
   产物未提交时，安全检查点之后的条目被标记为 `ORPHANED` 并排除在恢复之外。
2. **恢复只到安全检查点**：`restore` 返回序号不超过最近检查点 `safe_sequence` 且未被作废的条目。
3. **追加幂等**：同一 `(session_id, idempotency_key)` 重复追加返回已有条目。
4. **并发冲突可检测**：追加按会话乐观锁版本推进，两个 Worker 基于同一版本追加时后者抛出 `ConcurrentAppendException`。
5. **隔离**：跨项目访问抛 `CrossProjectAccessException`；跨角色访问抛 `SessionRoleViolationException`；
   评审会话无法恢复作者、分析师或专家的会话。归档会话不可读写，载荷脱敏后只保留审计信息。

## 4. AgentScope 接入

- `AgentScopeStateStoreConfiguration`：在运行期数据源上装配官方 `PostgresAgentStateStore`
  （schema `agentscope_runtime`、表 `agentscope_sessions`），外层包 `ProjectScopedAgentStateStore`。
- `ProjectScopedAgentStateStore`：把 `userId` 约定为项目标识，每次读写前用会话注册表校验归属；
  `listSessionIds` 只返回本项目会话。
- `AgentScopeEventConverter`：把 AgentScope 运行事件转换为平台 `RunEvent`；
  `THINKING_BLOCK_*` 私有思维链一律丢弃，平台不保存模型私有推理。
- `SessionAwareTaskExecutor`：包装 M5 的步骤执行器，按任务类型解析会话、记录运行开始，
  成功时绑定产物版本并落检查点，失败时作废本轮孤立轮次并向上抛出。

## 5. 本里程碑不做

- 真实模型调用与真实 Codex / WorkBuddy 连接器（M8）；本里程碑用脚本化假模型验证运行期。
- 工具调用、流式事件与超时取消的真实链路验证（M8）。
- 与业务库的跨模块事务：上下文提交与正式产物提交不在同一事务，产物提交失败时该轮上下文作废。
- `throughline-app` 的装配接线（M7）。
