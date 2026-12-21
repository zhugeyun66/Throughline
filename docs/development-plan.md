# 多 Agent PRD 协作平台 — 开发计划

| 项目 | 内容 |
| --- | --- |
| 计划版本 | v1.0 |
| 日期 | 2026-12-21 |
| 依据 | `docs/multi-agent-prd-workflow-technical-design.md` v0.3 |
| 状态 | 待确认（确认后进入 M0） |

## 1. 计划原则

1. **计划先行**：任何业务代码入库前，本计划必须先入库。
2. **小步交付**：一次只推进一个里程碑；里程碑完成后停止，输出验收摘要，等待确认后再进入下一个。
3. **领域优先**：先实现不依赖 Spring Web / AgentScope / Spring AI 的领域内核并用纯 JUnit 覆盖，再接基础设施与外部系统。
4. **契约优先**：先定义 Agent 端口与版本化输出契约，用可回放 Fake 适配器跑通闭环，最后才接真实 Codex / WorkBuddy。
5. **确定性优先**：状态机、门禁、模板校验、导出全部由 Java 确定性代码承担，不交给大模型。
6. **可追溯**：每个里程碑独立分支 + `--no-ff` 合并提交 + tag；提交信息遵循 Conventional Commits。
7. **可验证**：每个里程碑给出可执行验收命令与验收标准，未通过不进入下一里程碑。

## 2. 环境与依赖基线（已实测）

| 项 | 实测结果 | 结论 |
| --- | --- | --- |
| JDK | 本机有 17.0.2 / 21 / 25，`JAVA_HOME` 默认指向 25 | 构建统一使用 JDK 17（`--release 17`），与方案基线一致 |
| 构建工具 | Maven 3.9.16，无 Gradle | Maven 多模块 + BOM 锁版本 |
| Maven Central | 可达 | 依赖可正常下载 |
| Docker | 未安装 | 集成测试不使用 Testcontainers，改用 `io.zonky.test:embedded-postgres` |
| 本地 PostgreSQL | 未安装，5432 未监听 | 提供 `docker-compose.yml` 供本地开发；测试用 embedded-postgres |
| AgentScope Java | `io.agentscope` 存在；2.0.5 为 2.0 最新正式版；字节码 major=61（Java 17） | 采用 2.0.5 |
| AgentScope 持久化能力 | core 提供 `AgentStateStore` SPI、`SessionInfo`、`ConcurrentSessionModificationException`；`agentscope-extensions-postgresql` 提供 `PostgresAgentStateStore`、`PostgresDistributedStore`、`PostgresRemoteSnapshotClient`；`agentscope-extensions-jdbc` 提供 `JdbcStore` 与 Postgres/H2/MySQL/SQLite 方言 | 方案 §9.4 所述"正式持久化接口"确实存在；M6 优先基于官方 SPI，`agent-context-store` 只保存平台自管的会话元数据、检查点索引与归档策略 |
| Spring Boot | 3.x 末版 3.5.16；4.x 最新 4.2.1 | 见决策 D1 |
| Spring AI | 1.1.8（对应 Boot 3.x）；2.1.1（对应 Boot 4.x） | 见决策 D1 |
| AgentScope 依赖 BOM | `agentscope-dependencies-bom:2.0.5` 对齐 Spring Boot 4.0.4、Jackson 2.21.1、reactor-bom 2025.0.2；`agentscope-spring-boot-starter:2.0.5` 依赖 `spring-boot-autoconfigure:4.0.1`；`agentscope-core` 与 jdbc/postgresql 扩展本身不依赖 Spring | 与方案"Boot 3.x"基线存在偏差，需在 M0 做收敛验证（见 D1） |

## 3. 编码前需确认的决策

### D1 Spring Boot / Spring AI 基线（阻塞 M0）

- **方案 A（推荐，遵循技术方案基线）**：Spring Boot 3.5.16 + Spring AI 1.1.8 + AgentScope 2.0.5，只使用 `agentscope-core` 与所需 extension，**不引入** `agentscope-spring-boot-starter`；显式锁定 Jackson 2.21.1 与 reactor 版本；在 M0 做依赖收敛与启动验证。
- **方案 B（与 AgentScope 官方对齐）**：升级到 Spring Boot 4.x + Spring AI 2.x + `agentscope-dependencies-bom`，需同步修订技术方案 §4 的技术基线。
- **决策规则**：M0 先验证方案 A；若出现无法收敛的冲突（Jackson / Reactor / 自动配置重复注册）或运行期不兼容，则切换方案 B，并在 `docs/adr/` 记录原因。

### D2 远程仓库

本地仓库先行。确认远程地址（GitHub / GitLab / 内网 Git）后再添加 `origin` 并推送。

### D3 前端工作台技术栈

技术方案未限定。建议 React + TypeScript + Vite，在 M9 启动前最终确认；不影响后端里程碑。

### D4 Codex / WorkBuddy 接入形态

待阶段一技术验证结论（API / SDK / CLI / 半自动导入）。结论前，M5 用 Fake 适配器 + 标准交接包定义保证流程可跑通。

## 4. 仓库与分支策略

- `main`：稳定分支，只接受里程碑分支合并。
- `milestone/Mx-短名`：每个里程碑一个分支，例如 `milestone/M1-workflow-domain`。
- 合并方式：`git merge --no-ff`，合并后打 tag `Mx`。
- 提交规范：Conventional Commits（`feat|fix|docs|test|refactor|chore|build`）。
- 不提交：构建产物、IDE 配置、本地密钥、数据库数据目录。

## 5. 工程结构（Maven 多模块，按里程碑增量加入）

```
agentscope-prd-platform/            父 POM：依赖管理、插件、版本锁定
├── workflow-domain                 状态机、聚合、守卫、领域事件（无 Spring Web / AgentScope 依赖）
├── artifact-domain                 产物、版本、模板包、评审、专家咨询、决策、AgentRun、Outbox
├── template-engine                 Markdown 解析、模板渲染、结构校验器、导出渲染
├── workflow-application            命令用例、Agent 结果应用、后台任务编排
├── persistence                     Flyway、JPA/JdbcClient 映射、查询模型
├── agentscope-adapter              Agent 定义、上下文组装、事件转换
├── agent-context-store             会话元数据、检查点、归档、恢复（平台自管部分）
├── codex-connector                 Codex 调用、隔离、超时取消
├── workbuddy-connector             PRD 编写/修订、专家咨询、半自动导入
├── spring-ai-support               直连模型、RAG、pgvector、只读 MCP（配置开关）
├── observability                   指标、链路、审计、脱敏
├── web-api                         REST、SSE、权限、DTO
└── platform-app                    可运行单体（装配各模块）
```

依赖方向：`web-api → workflow-application → {workflow-domain, artifact-domain, template-engine}`；`persistence`、`*-adapter`、`*-connector`、`spring-ai-support` 只实现领域端口，领域不反向依赖它们；`platform-app` 只做装配。模块在对应里程碑开始时才创建，避免空壳。

## 6. 里程碑

### M0 工程底座与依赖基线（方案阶段一：技术验证）

- 目标：建立可构建、可测试、版本锁定的工程骨架，并完成 D1 依赖基线验证。
- 范围：
  - git 仓库初始化、`.gitignore`、README、本计划与 `docs/adr/`。
  - 父 POM：Java 17（`--release 17`）、Spring Boot BOM、AgentScope BOM、Spring AI BOM、Jackson/Reactor 显式锁定、maven-enforcer 依赖收敛、JUnit 5、JaCoCo。
  - `platform-app` 空应用 + 健康检查端点。
  - embedded-postgres 冒烟测试（无 Docker 环境下的集成测试底座）。
  - D1 收敛验证结论写入 ADR-0001。
- 验收：
  - `mvn -B verify` 在 JDK 17 下通过。
  - enforcer 依赖收敛规则通过，`dependency:tree` 无未声明的版本冲突。
  - 空应用可启动，健康检查测试通过。
  - embedded-postgres 能启动并执行一条 Flyway 迁移。
- 不做：任何业务领域代码、业务表、Agent 接入。

### M1 工作流领域内核（阶段二）

- 目标：把方案 §6 状态机与 §6.1 迁移约束落成纯领域模型与测试。
- 范围：
  - `WorkflowState`（含 `FAILED`、`CANCELLED` 终态）、`WorkflowCommand`、`ActorRole`。
  - 迁移定义表：每条迁移声明触发命令、前置守卫、后置动作、允许角色。
  - `WorkflowInstance` 聚合：当前状态、当前输入版本、循环计数、乐观锁版本、失败与取消信息。
  - 守卫：三轮自动修订上限、冻结前置条件、验收门禁、非法迁移拒绝、版本冲突检测。
  - 只追加领域事件；"重启后可重建状态"的恢复方法。
- 交付物：`workflow-domain` 模块 + 单元测试 + 状态迁移表文档。
- 验收：
  - 测试覆盖全部合法迁移、全部非法迁移被拒绝、三轮上限、取消、失败与重试、乐观锁冲突。
  - 模块依赖中不出现 Spring Web / Spring Data / AgentScope / Spring AI。
  - 行覆盖率 ≥ 85%。
- 不做：持久化、API、Agent 调用。

### M2 产物与模板领域（阶段二）

- 目标：落地方案 §5 聚合、§5.2 版本规则、§7.2 冻结门禁与 §7.8 验收门禁。
- 范围：
  - `Artifact` / `ArtifactRevision`（不可变、`sha256`、输入版本引用、`REQ-vX.Y` / `PRD-vX.Y` 版本规则）。
  - 需求基线与 `RequirementItem`（未决项、是否阻塞冻结、用户确认/推测来源区分）。
  - `TemplateVersion`（模板包：骨架、结构规则、写作规范、示例、校验规则、`sha256`）。
  - `ReviewFinding`、`ExpertConsultation`（已采纳 / 未采纳并说明 / 待用户决定）、`Decision`、`AgentRun`、`OutboxEvent`。
  - 领域规则：冻结前置校验、验收条件判定、基线变更影响分析（受影响需求与 PRD 章节）。
- 验收：冻结与验收门禁正反例测试；版本不可变与哈希一致性测试；基线变更影响分析测试。
- 不做：Markdown 解析、数据库映射。

### M3 模板引擎与确定性校验（阶段二）

- 目标：方案 §8 模板包与 §7.5 结构检查的确定性实现。
- 范围：
  - Markdown 解析（标题、章节键、编号、引用；不执行文档内指令）。
  - 结构化模式渲染（平台外壳 + `sectionKey` 内容组装）与导入模式规范化。
  - 结构校验器：模板版本与哈希、必备章节齐全与顺序、条件章节"不适用 + 原因"、功能条目字段、编号重复与引用有效性、Markdown 可解析性与异常嵌入内容。
  - 金样测试。
- 验收：相同输入渲染结果逐字一致（哈希相同）；每类结构缺陷都有确定结果与可读定位；校验器不调用任何模型。
- 不做：内容质量判断。

### M4 持久化、Outbox 与事件流（阶段二）

- 目标：方案 §12"事务内迁移 + Outbox 异步"与 §14.2 事件序号补取。
- 范围：
  - Flyway 迁移（业务 schema；`agentscope_runtime` 独立 schema、独立数据源与连接池配置）。
  - 聚合映射（Spring Data JPA）+ 查询模型（JdbcClient）；乐观锁。
  - `OutboxEvent` 表 + Worker 租约领取（租约超时回收、幂等键）。
  - 工作流事件表 + SSE 推送 + 断线按序号补取。
  - embedded-postgres 集成测试。
- 验收：迁移、产物版本与循环计数同事务提交；Worker 重复消费不产生重复产物；SSE 重连补取无缺口无重复；服务重启后循环计数与任务续跑正确。
- 不做：真实 Agent。

### M5 Agent 端口、契约与假 Agent（阶段二）

- 目标：方案 §5.3 输出契约、§9.1 角色、§9.3 上下文组装的落地，并用 Fake 跑通闭环。
- 范围：
  - 五个角色端口（RequirementAnalyst / ProductDesignAdvisor / PrdAuthor / PrdReviewer / ProductExpert）与输入包、输出契约。
  - 版本化 JSON Schema 校验；不合格只重试当前步骤，不推进工作流。
  - 上下文组装器（最小必要输入；评审隔离）。
  - 可回放 Fake 适配器 + 端到端流程测试。
- 验收：Fake 端到端跑通 澄清 → 冻结 → 编写 → 专家咨询 → 校验 → 评审 → 修订 → 复查 → 验收 → 导出；契约测试覆盖缺字段、格式错误、超时、重复响应；评审输入包不含作者私有上下文与未批准专家意见。
- 不做：真实 Codex / WorkBuddy 调用。

### M6 AgentScope 适配与上下文存储（阶段二 / 三）

- 目标：方案 §9.2 / §9.4 的会话、上下文、检查点、恢复与隔离。
- 范围：
  - 基于 AgentScope 2.0.5 正式持久化接口（`AgentStateStore` / `PostgresAgentStateStore`）实现上下文持久化；`agent-context-store` 保存会话元数据、检查点索引、归档策略。
  - 会话边界与复用规则：分析师多轮复用、作者绑定基线与模板、评审每次新会话、专家按主题有界会话。
  - 检查点与孤立轮次回退（上下文不得领先于正式产物）。
  - 运行事件转换、超时与取消。
- 验收：换 Worker 从安全检查点恢复；检查点幂等；并发追加冲突被检测；评审会话无法恢复作者 / 分析师 / 专家会话；跨项目读取被拒绝；产物未提交时孤立轮次作废或回退。
- 不做：真实模型调用（用 Fake 模型 / 适配器）。

### M7 应用层与 Web API（阶段三）

- 目标：方案 §14.1 业务动作接口与权限骨架。
- 范围：
  - 命令用例（幂等键、期望工作流版本、权限与资源版本校验）与查询用例。
  - REST API + DTO（不暴露领域实体）+ 统一错误模型。
  - 权限骨架：项目成员 / 产品决策人 / 模板管理员；高权限动作审计。
  - SSE 端点与事件序号。
- 验收：API 契约测试；重复提交（幂等键）不重复推进；过期版本号命令被拒绝；无权限命令被拒绝。
- 不做：前端。

### M8 Codex / WorkBuddy 真实连接器（阶段三）

- 目标：方案 §11 端口与适配器落地。
- 范围：
  - Codex 连接器（调用方式待阶段一结论；独立工作目录与运行配置；评审隔离；进程回收）。
  - WorkBuddy 连接器（编写 / 修订、专家咨询；API 优先；半自动交接包 + 导入兜底）。
  - 幂等键、有限重试、退避、熔断、超时取消、计费与错误记录；密钥仅服务端保存。
- 验收：超时或崩溃不留"运行中"伪状态；重试不产生重复产物；半自动导入保留输入摘要与人工操作审计；外部 Agent 无数据库写权限。
- 不做：RAG、MCP。

### M9 导出与三栏工作台（阶段三）

- 目标：方案 §7.8 导出与 §14.3 工作台。
- 范围：
  - Markdown 导出器（允许列表渲染、可追溯版本信息、不含内部过程产物）；评审摘要单独导出。
  - 三栏工作台前端：阶段流程、中栏产物与对话、决策收件箱；SSE 去重与补取。
- 验收：导出文件干净且记录需求版本、模板版本、PRD 版本、导出时间；不含内部讨论与未批准意见；前端断线重连后状态一致；"自动处理 / 等待用户 / 技术失败"三种状态可区分。
- 不做：Spring AI 能力。

### M10 Spring AI 增强（阶段四）

- 目标：方案 §10 的可选增强，全部通过配置开关隔离。
- 范围：
  - 直连模型与结构化输出（仍经 JSON Schema 与领域校验）。
  - 知识 ETL + pgvector 检索（来源、版本、权限过滤、引用编号）。
  - 只读 MCP 工具网关（白名单、参数校验、限流、审计）。
  - Advisor 与 AI 观测。
- 验收：关闭开关后核心流程完整可用；检索结果只作参考，不替代固定事实文档；不存在重复工具注册与 Agent 调度；普通 Agent 不能通过工具冻结基线或写正式 PRD。
- 不做：写操作工具。

### M11 生产化（阶段五）

- 范围：审计与合规、限流熔断、上下文归档与分区、指标与链路、评测集、CI 流水线、部署与运维手册；按并发决定是否拆 Worker / 上下文库 / 引入消息队列。
- 验收：方案 §20 验收要点逐条可演示；关键指标可观测；故障恢复演练通过。

## 7. 里程碑依赖

```mermaid
flowchart LR
    M0[M0 工程底座] --> M1[M1 工作流领域]
    M1 --> M2[M2 产物与模板领域]
    M2 --> M3[M3 模板引擎]
    M1 --> M4[M4 持久化与 Outbox]
    M2 --> M4
    M3 --> M5[M5 Agent 端口与假 Agent]
    M4 --> M5
    M5 --> M6[M6 AgentScope 与上下文存储]
    M4 --> M7[M7 应用层与 Web API]
    M5 --> M7
    M6 --> M8[M8 真实连接器]
    M7 --> M9[M9 导出与工作台]
    M8 --> M9
    M9 --> M10[M10 Spring AI 增强]
    M10 --> M11[M11 生产化]
```

## 8. 每个里程碑的统一流程

1. 从 `main` 切出 `milestone/Mx-短名`。
2. 按本计划范围实现，超出范围的需求记入待办，不在当前里程碑实现。
3. `mvn -B verify` 通过。
4. 逐条自检验收标准，必要时补测试或文档。
5. 合并回 `main`（`--no-ff`）并打 tag `Mx`。
6. 输出变更摘要与验收自检结果，**停止并等待确认**。

## 9. 开发期风险登记

| 风险 | 影响 | 应对 |
| --- | --- | --- |
| Spring Boot 3.x 与 AgentScope BOM（Boot 4 / Jackson 2.21）不一致 | 依赖冲突或运行期不兼容 | M0 收敛验证；不引入 agentscope starter；必要时切 Boot 4 并修订方案（D1） |
| 无 Docker | 无法用 Testcontainers | embedded-postgres 做集成测试；pgvector 相关测试延后到 M10，必要时用专用镜像或测试替身 |
| Codex / WorkBuddy 接口未知 | 影响自动化程度 | 端口 + Fake + 标准交接包；连接器隔离（M5、M8） |
| 需求范围大、里程碑多 | 交付周期长 | 严格一次一个里程碑，先闭环再增强 |
| 上下文领先于正式产物 | 恢复出错误内容 | 检查点绑定产物版本、孤立轮次回退（M6） |
| 前端工作量 | 拖慢整体 | 独立里程碑，后端先行（M9） |

## 10. 下一步（M0 任务清单）

1. 初始化 git 仓库、`.gitignore`、README、本计划入库。
2. 父 POM：Java 17、Spring Boot BOM、AgentScope BOM、Spring AI BOM、Jackson/Reactor 锁定、enforcer、JaCoCo。
3. `platform-app` 空应用与健康检查测试。
4. embedded-postgres 冒烟测试与 Flyway 基线迁移。
5. D1 依赖收敛验证，结论写入 `docs/adr/ADR-0001-依赖基线.md`。
6. 合并并打 tag `M0`。

## 11. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| v1.0 | 2026-12-21 | 初版，依据技术方案 v0.3 与本机环境实测结果编制 |