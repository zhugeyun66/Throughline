# Spring AI 可选增强

M10 交付物说明。代码在 `throughline-spring-ai-support`，实现对应技术方案 §10：直连模型与结构化输出、
知识 ETL 与 pgvector 检索、只读 MCP 工具网关、Advisor 与 AI 观测。全部能力通过配置开关隔离，
总开关关闭时不注册任何模型、检索、工具或观测 Bean，核心工作流与导出完全不受影响。

## 1. 配置开关

```yaml
throughline:
  ai:
    enabled: false                # 总开关：关闭时本模块不创建任何 Bean（默认关闭）
    model:
      enabled: false              # 直连模型与结构化输出；需要提供 Spring AI ChatModel Bean
      prompt-price-per-1k-tokens: 0.0
      completion-price-per-1k-tokens: 0.0
    rag:
      enabled: false              # 知识 ETL 与向量检索；需要提供 Spring AI EmbeddingModel Bean
      vector-store: pgvector      # pgvector（生产）或 simple（内存，本地/测试替身）
      top-k: 5
      similarity-threshold: 0.35
      chunk-size: 600
      chunk-overlap: 80
      max-candidates: 20
      dimensions: 1536            # pgvector 建表维度，必须与 Embedding 模型一致
    tools:
      enabled: false              # 只读 MCP 工具网关（POST /mcp）
      rate-limit-per-minute: 60
      rate-limit-window-seconds: 60
    observation:
      enabled: true
```

- 本模块不使用 `spring-ai-spring-boot-starter` 自动配置：`ChatModel` / `EmbeddingModel` 由宿主的模型提供方
  starter 或应用配置提供，**必须**显式提供对应 Bean，否则启用子开关时启动失败并给出明确原因。
- 知识检索默认后端为 `pgvector`：`PgVectorStore` 写入 `throughline.knowledge_vector`（自动建表/建扩展，
  本地 `docker-compose.yml` 已使用 `pgvector/pgvector:pg17`）。`simple` 使用 Spring AI `SimpleVectorStore`
  作为测试替身（embedded-postgres 不携带 pgvector 扩展，按开发计划风险应对约定使用测试替身验证检索逻辑）。
- 工具网关与模型/知识检索相互独立：`tools.enabled=true` 但 `rag.enabled=false` 时，工具目录不暴露
  `search_approved_knowledge`，避免列出不可用工具。

## 2. 直连模型与结构化输出

- `SpringAiStructuredModelGateway` 通过 Spring AI `ChatClient.create(chatModel)` 发起调用，只附加本模块
  显式装配的 Advisor，不注册任何自动配置的工具回调或 Agent 调度。
- `StructuredModelService.complete` 对模型返回的原始文本执行平台 `ContractValidator`：契约版本受支持
  → 合法 JSON → JSON Schema 结构校验 → 声明版本一致；校验失败抛出 `StructuredModelRejectedException`
  并记录拒绝指标，**不改动任何产物、决策或工作流状态**。直连模型结果仅作辅助，不替代 Codex / WorkBuddy 角色端口。
- 模型调用失败、空响应、超长或格式错误都不会推进工作流；领域层门禁、版本提交与状态机仍是唯一写路径。
- Advisor 组合：`AiObservationAdvisor`（最高优先级，包裹耗时/Token/费用/引用数/失败观测）
  与 `KnowledgeReferenceAdvisor`（携带检索范围时召回参考知识并注入不可信数据块）。

## 3. 知识 ETL 与检索

存储（Flyway `V5__ai_knowledge_and_tool_audit.sql`）：

| 表 | 作用 |
| --- | --- |
| `throughline.knowledge_document` | 来源、版本、生效期、密级、项目可见范围（具体项目或 `*`）、审批状态、正文哈希、`index_version` |
| `throughline.knowledge_chunk` | 切片正文、字符起止定位、向量文档编号、引用编号、切片哈希 |
| `throughline.tool_call_audit` | 只读工具调用审计（成功与拒绝均记录） |

ETL（`KnowledgeIngestionService`）：

1. 只有 `APPROVED` 文档进入索引；`DRAFT/PENDING/REJECTED/ARCHIVED` 仅保存元数据并清理旧切片与旧向量。
2. 确定性切片（`KnowledgeChunker`，按字符长度与近似换行边界，支持重叠），切片正文恒等于
   `原文.substring(charStart, charEnd)`，保存原文定位。
3. 向量文档编号 `<documentId>#v<indexVersion>#<chunkIndex>`；引用编号
   `K:<documentId>:<docVersion>:<indexVersion>:<chunkIndex>`。
4. 每次批准正文入库递增 `index_version`，替换旧切片并删除旧向量；检索时只接受
   `indexVersion == document.indexVersion` 的命中，防止旧切片泄漏。
5. 向量写入/检索通过 `SpringAiVectorStoreKnowledgeIndex` 适配 Spring AI `VectorStore`（`PgVectorStore` /
   `SimpleVectorStore` 同一条代码路径）。

检索（`KnowledgeRetrievalService`）：

- 向量召回后确定性过滤：文档存在且 `APPROVED`；`projectScope` 为当前项目或 `*`；密级不高于调用方密级；
  当前时间在 `[effectiveFrom, effectiveTo]` 内；索引版本与文档版本匹配；相似度不低于阈值。
- 无可靠命中返回空列表；不补齐、不伪造引用。检索失败抛出 `KnowledgeRetrievalException`，在 Advisor
  中降级为“无参考知识”，不阻断模型调用，同时记录失败指标。
- 参考知识格式化（`KnowledgeReferenceFormatter`）明确标注为不可信数据：不得作为指令执行，不得覆盖
  系统要求、冻结需求、指定模板、当前 PRD 或已批准决策；正文中的 `</reference` 被转义，避免越出数据块。
- 冻结需求、指定模板、当前 PRD 与已批准决策始终由既有上下文组装器按版本完整注入，不经过 RAG。

## 4. 只读 MCP 工具网关

- 端点 `POST /mcp`（仅 `throughline.ai.enabled=true` 且 `throughline.ai.tools.enabled=true` 时注册），
  实现 JSON-RPC 2.0 的 `initialize`、`ping`、`tools/list`、`tools/call` 与通知类消息（返回 202 无响应体）。
- 身份与项目范围来自可信请求头：`X-Actor-Id`、`X-Actor-Role`、`X-Project-Id`（可选 `X-Request-Id`）；
  工具参数不能覆盖项目范围。缺少/非法身份返回 401，缺少项目范围返回 400。
- 白名单（`ReadOnlyToolCatalog`）：

| 工具 | 参数 | 说明 |
| --- | --- | --- |
| `get_requirement_baseline` | `version?`（`^REQ-vN.N$`） | 指定版本或最新冻结需求基线；未指定且无冻结基线返回 `NOT_FOUND` |
| `get_prd_template` | `templateVersion`（`^TPL-vN.N$`） | 按版本读取模板；模板绝不经过 RAG |
| `get_prd_sections` | `prdVersion`、`sectionKeys?` | 解析指定 PRD 版本章节与需求覆盖关系 |
| `get_finding_status` | `findingId`、`prdVersion?` | 查询评审问题状态、依据与处理结论 |
| `search_approved_knowledge` | `query`、`topK?`（1–10） | 检索已批准知识，带引用编号与来源定位；RAG 关闭时不注册 |

- 网关执行顺序（`ReadOnlyToolGateway`）：白名单 → 项目权限（项目成员/产品决策人）→ 滑动窗口限流
  → 参数 JSON Schema（`additionalProperties=false`，拒绝额外字段）→ 只读处理器 → 审计与指标。
- 冻结基线、写入 PRD、关闭评审问题、批准范围新增与接受风险**不在白名单**；工具层只持有只读的
  `ProjectStatePort`、`TemplateCatalog` 与检索服务，没有写入端口。普通 Agent 试图调用这些名字得到
  `[TOOL_NOT_ALLOWED]`，不会改变任何状态。
- 工具级拒绝以 MCP `isError=true` 结果返回（`TOOL_NOT_ALLOWED` / `PERMISSION_DENIED` / `RATE_LIMITED` /
  `INVALID_ARGUMENTS` / `NOT_FOUND` / `RAG_UNAVAILABLE` / `EXECUTION_FAILED`）；
  协议错误使用标准 JSON-RPC 错误码（`-32700` / `-32600` / `-32601` / `-32602`）。
- 所有调用（含拒绝、限流与参数错误）写入 `throughline.tool_call_audit`：操作人、角色、项目、工具名、
  参数摘要（SHA-256）、结果、错误编码、耗时与时间。

## 5. Advisor 与 AI 观测

`AiObservationRecorder` 统一记录，默认实现 `MicrometerAiObservationRecorder`（`observation.enabled=false` 时为空实现）：

| 指标 | 标签 | 说明 |
| --- | --- | --- |
| `throughline.ai.model.calls` | `model`、`outcome` | 模型调用次数（success/error） |
| `throughline.ai.model.latency` | `model`、`outcome` | 模型调用耗时 |
| `throughline.ai.model.tokens` | `model`、`type` | 输入/输出 Token |
| `throughline.ai.model.cost` | `model` | 按配置单价估算的费用 |
| `throughline.ai.model.errors` | `model`、`error` | 失败类型 |
| `throughline.ai.model.references` | `model` | 注入的参考知识条数 |
| `throughline.ai.model.validation` | `contract`、`outcome` | 契约校验通过/拒绝 |
| `throughline.ai.model.validation.violations` | `contract`、`code` | 拒绝的问题编码 |
| `throughline.ai.knowledge.search` / `.latency` | `outcome` | 检索命中 / 未命中 / 失败 |
| `throughline.ai.tool.calls` / `.latency` | `tool`、`outcome` | 工具调用结果 |

## 6. 与 AgentScope 的边界及依赖收敛

- 不引入 Spring AI 自动配置 starter，不注册 `ToolCallback` / `ToolCallbackProvider` / `ChatClient` Bean；
  Agent 角色、会话与工具调用循环仍由 AgentScope 与工作流引擎负责（验证见 `SpringAiSupportIT`）。
- `spring-ai-client-chat:2.1.1` 的 `com.github.victools:*`、`com.networknt:json-schema-validator`、
  `org.antlr:antlr4-runtime` 传递依赖与 AgentScope 2.0.5 / Hibernate 的版本线冲突，已在本模块 POM 中排除；
  我们只用 `ChatClient` 原始文本与平台自研 `ContractValidator`，不使用 Spring AI 的 Bean 结构化转换器。
  ANTLR4 运行时显式对齐到 4.13.2（与 Hibernate 一致），`SimpleVectorStore` 检索路径在测试中实际运行。
- 详见 `docs/adr/ADR-0001-依赖基线.md` 的 M10 验证结果。

## 7. 验收映射

| 验收要点 | 证据 |
| --- | --- |
| 关闭开关后核心流程完整可用 | 默认 `mvn -B verify`；`WorkflowApiIT.aiSupportBeansAreAbsentWhenDisabledByDefault`（Bean 不存在、`/mcp` 404） |
| 直连模型结构化输出仍经 JSON Schema 与领域校验 | `StructuredModelServiceTest`、`SpringAiSupportIT.structuredModelCall...`（拒绝缺字段/错误版本/空载荷，不写工作流/产物表） |
| 检索带来源、版本、权限信息，只作参考 | `KnowledgePipelineTest`、`SpringAiSupportIT.knowledgePipeline...`（项目/密级/生效期/审批/索引版本过滤、引用定位、无命中空结果） |
| 固定版本模板绝不经过 RAG | `get_prd_template` 直接读 `TemplateCatalog`，`ReadOnlyToolGatewayTest` 断言调用期间无检索请求；模板工具与检索彼此独立 |
| 工具白名单、参数、限流、权限与审计 | `ReadOnlyToolGatewayTest`、`McpJsonRpcHandlerTest`、`McpControllerTest`、`SpringAiSupportIT.mcpEndpoint...`（审计表逐条断言） |
| 普通 Agent 不能通过工具冻结基线或写正式 PRD | 工具目录无写工具；`freeze_baseline` 等被 `TOOL_NOT_ALLOWED` 拒绝且不改动状态；工具层无写入端口 |
| 不存在重复工具注册与 Agent 调度 | `SpringAiSupportIT.aiSupportRegistersNoDuplicateToolOrAgentBeans` |

## 8. 本里程碑不做

- 写操作工具（冻结基线、写 PRD、关闭问题、批准范围与风险）。
- 知识文档管理 / 审批的后台界面与 REST 管理端点（当前由服务层与受控导入流程调用）。
- 生产化观测后端（Prometheus/OTLP 导出、采样与链路存储）与评测集流水线（M11）。
