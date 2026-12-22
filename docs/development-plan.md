# Throughline（主线）— 开发计划

| 项目 | 内容 |
| --- | --- |
| 项目名称 | Throughline（主线）—— 覆盖需求、设计、开发、测试、运维部署的多 Agent 研发协作平台：让一条主线从原始需求贯穿到上线 |
| 计划版本 | v1.1 |
| 日期 | 2026-12-21 |
| 依据 | `docs/multi-agent-prd-workflow-technical-design.md` v0.3、`docs/adr/ADR-0001-依赖基线.md` |
| 状态 | 已确认，进入 M0 |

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
| JDK | 本机有 17.0.2 / 21 / 25，`JAVA_HOME` 默认指向 25 | 构建统一使用 JDK 17（`--release 17`） |
| 构建工具 | Maven 3.9.16，无 Gradle | Maven 多模块 + BOM 锁版本 |
| Maven Central | 可达 | 依赖可正常下载 |
| Docker | 未安装 | 集成测试不使用 Testcontainers，改用 `io.zonky.test:embedded-postgres`，PostgreSQL 二进制固定为 17.12.0（详见 ADR-0001） |
| 本地 PostgreSQL | 未安装，5432 未监听 | 提供 `docker-compose.yml` 供本地开发；测试用 embedded-postgres |
| Spring Boot | 4.x 正式版到 4.2.1；Spring AI 2.1.1 的 starter 直接依赖 Boot 4.2.1 | 采用 **4.2.1**（用户决策：Boot 4.0 以上） |
| Spring AI | 2.1.1（对应 Boot 4.2.1） | 采用 **2.1.1**（用户决策） |
| AgentScope Java | `io.agentscope` 存在；2.0.5 为 2.0 最新正式版；字节码 major=61（Java 17） | 采用 **2.0.5** |
| AgentScope 持久化能力 | core 提供 `AgentStateStore` SPI、`SessionInfo`、`ConcurrentSessionModificationException`；`agentscope-extensions-postgresql` 提供 `PostgresAgentStateStore`、`PostgresDistributedStore`、`PostgresRemoteSnapshotClient`；`agentscope-extensions-jdbc` 提供 `JdbcStore` 与 Postgres/H2/MySQL/SQLite 方言 | 方案 §9.4 所述"正式持久化接口"确实存在；M6 优先基于官方 SPI，`agent-context-store` 只保存平台自管的会话元数据、检查点索引与归档策略 |
| AgentScope 依赖 BOM | `agentscope-dependencies-bom:2.0.5` 对齐 Boot 4.0.4、Jackson 2.21.1、reactor-bom 2025.0.2；Boot 4.2.1 管理 Jackson 2.21.9、reactor-bom 2026.0.1 | 第三方版本以 Boot BOM 为准，AgentScope 模块版本由 `agentscope-bom` 锁定；运行期兼容性在 M6 验证（ADR-0001） |

## 3. 已确认决策

| 编号 | 决策 | 说明 |
| --- | --- | --- |
| D1 | Spring Boot 4.2.1 + Spring AI 2.1.1 + AgentScope 2.0.5，JDK 17 | 与 AgentScope 官方 BOM 同一大版本；BOM 导入顺序 `spring-ai-bom` → `agentscope-bom` → `spring-boot-dependencies`。M0 不引入 `agentscope-spring-boot-starter`，是否使用留到 M6 依据验证结果决定。技术方案 §4 的"Boot 3.x"基线由 ADR-0001 取代 |
| D2 | 远程仓库：https://github.com/zhugeyun66/Throughline.git | 已配置 `origin` 并推送 `main` 与 tag `M0`；后续里程碑合并后同步推送 |
| D3 | 前端工作台：React + TypeScript + Vite | M9 启动前最终确认，不影响后端里程碑 |
| D4 | Codex / WorkBuddy 接入形态待阶段一技术验证 | 结论前 M5 用 Fake 适配器 + 标准交接包跑通闭环 |
| D5 | 范围策略：先完成需求 → PRD 闭环（M1–M9），再扩展到设计 / 开发 / 测试 / 运维部署 | 现有里程碑范围不变；全流程扩展在 M9 之后单独立项，先补技术方案再排里程碑 |

## 4. 仓库与分支策略

- `main`：稳定分支，只接受里程碑分支合并。
- `milestone/Mx-短名`：每个里程碑一个分支，例如 `milestone/M1-workflow-domain`。
- 合并方式：`git merge --no-ff`，合并后打 tag `Mx`。
- 提交规范：Conventional Commits（`feat|fix|docs|test|refactor|chore|build`）。
- 不提交：构建产物、IDE 配置、本地密钥、数据库数据目录。

## 5. 工程结构（Maven 多模块，按里程碑增量加入）

坐标：`io.throughline` / `throughline-parent` / 版本 `0.1.0-SNAPSHOT`；Java 包根 `io.throughline`。

```
throughline-parent/                     父 POM：依赖管理、插件、版本锁定
├── throughline-workflow-domain         状态机、聚合、守卫、领域事件（无 Spring Web / AgentScope 依赖）
├── throughline-artifact-domain         产物、版本、模板包、评审、专家咨询、决策、AgentRun、Outbox
├── throughline-template-engine         Markdown 解析、模板渲染、结构校验器、导出渲染
├── throughline-workflow-application    命令用例、Agent 结果应用、后台任务编排
├── throughline-persistence             Flyway、JPA/JdbcClient 映射、查询模型
├── throughline-agentscope-adapter      Agent 定义、上下文组装、事件转换
├── throughline-agent-context-store     会话元数据、检查点、归档、恢复（平台自管部分）
├── throughline-codex-connector         Codex 调用、隔离、超时取消
├── throughline-workbuddy-connector     PRD 编写/修订、专家咨询、半自动导入
├── throughline-spring-ai-support       直连模型、RAG、pgvector、只读 MCP（配置开关）
├── throughline-observability           指标、链路、审计、脱敏
├── throughline-web-api                 REST、SSE、权限、DTO
└── throughline-app                     可运行单体（装配各模块）
```

依赖方向：`web-api → workflow-application → {workflow-domain, artifact-domain, template-engine}`；`artifact-domain → workflow-domain`（复用冻结就绪与验收条件值对象）；`template-engine → artifact-domain`（复用模板包类型）；`persistence`、`*-adapter`、`*-connector`、`spring-ai-support` 只实现领域端口，领域不反向依赖它们；`throughline-app` 只做装配。模块在对应里程碑开始时才创建，避免空壳。

## 6. 里程碑

M1–M9 覆盖需求 → PRD 闭环；设计 / 开发 / 测试 / 运维部署的全流程扩展在 M9 之后单独立项（见 D5）。

### M0 工程底座与依赖基线（方案阶段一：技术验证）— 已完成，tag `M0`

- 目标：建立可构建、可测试、版本锁定的工程骨架，并验证依赖基线可收敛。
- 范围：
  - 父 POM：Java 17（`--release 17`）、BOM 导入（Spring AI、AgentScope、Spring Boot）、插件版本锁定、maven-enforcer（依赖收敛）、JaCoCo 报告。
  - `throughline-app` 空应用 + Actuator 健康检查。
  - Flyway 基线迁移（业务 schema `throughline`）。
  - embedded-postgres 集成测试底座（无 Docker 环境）。
  - `dependency-audit` profile：一次性解析 AgentScope 与 Spring AI 依赖树，验证 BOM 收敛。
  - `docker-compose.yml`：本地开发数据库。
  - ADR-0001 记录依赖基线决策。
- 验收：
  - `mvn -B verify` 在 JDK 17 下通过。
  - enforcer 依赖收敛规则通过。
  - 应用可启动，`/actuator/health` 返回 `UP`。
  - embedded-postgres 能启动并执行 Flyway 基线迁移。
- 不做：任何业务领域代码、业务表、Agent 接入。

### M1 工作流领域内核（阶段二）— 已完成，tag `M1`；补丁 tag `M1.1`

- 目标：把方案 §6 状态机与 §6.1 迁移约束落成纯领域模型与测试。
- 范围：
  - `WorkflowState`（含 `FAILED`、`CANCELLED` 终态）、`WorkflowCommand`、`ActorRole`。
  - 迁移定义表：每条迁移声明触发命令、前置守卫、后置动作、允许角色。
  - `WorkflowInstance` 聚合：当前状态、当前输入版本、循环计数、乐观锁版本、失败与取消信息。
  - 守卫：三轮自动修订上限、冻结前置条件、验收门禁、非法迁移拒绝、版本冲突检测。
  - 只追加领域事件；"重启后可重建状态"的恢复方法。
- 交付物：`throughline-workflow-domain` 模块 + 单元测试 + 状态迁移表文档。
- 验收：
  - 测试覆盖全部合法迁移、全部非法迁移被拒绝、三轮上限、取消、失败与重试、乐观锁冲突。
  - 模块依赖中不出现 Spring Web / Spring Data / AgentScope / Spring AI。
  - 行覆盖率 ≥ 85%（JaCoCo check 从本里程碑启用）。
- 不做：持久化、API、Agent 调用。

### M2 产物与模板领域（阶段二）— 已完成，tag `M2`

- 目标：落地方案 §5 聚合、§5.2 版本规则、§7.2 冻结门禁与 §7.8 验收门禁。
- 范围：
  - `Artifact` / `ArtifactRevision`（不可变、`sha256`、输入版本引用、`REQ-vX.Y` / `PRD-vX.Y` 版本规则）。
  - 需求基线与 `RequirementItem`（未决项、是否阻塞冻结、用户确认/推测来源区分）。
  - `TemplateVersion`（模板包：骨架、结构规则、写作规范、示例、校验规则、`sha256`）。
  - `ReviewFinding`、`ExpertConsultation`（已采纳 / 未采纳并说明 / 待用户决定）、`Decision`、`AgentRun`、`OutboxEvent`。
  - 领域规则：冻结前置校验、验收条件判定、基线变更影响分析（受影响需求与 PRD 章节）。
- 验收：冻结与验收门禁正反例测试；版本不可变与哈希一致性测试；基线变更影响分析测试。
- 不做：Markdown 解析、数据库映射。

### M3 模板引擎与确定性校验（阶段二）— 已完成，tag `M3`

- 目标：方案 §8 模板包与 §7.5 结构检查的确定性实现。
- 范围：
  - Markdown 解析（标题、章节键、编号、引用；不执行文档内指令）。
  - 结构化模式渲染（平台外壳 + `sectionKey` 内容组装）与导入模式规范化。
  - 结构校验器：模板版本与哈希、必备章节齐全与顺序、条件章节"不适用 + 原因"、功能条目字段、编号重复与引用有效性、Markdown 可解析性与异常嵌入内容。
  - 金样测试。
- 验收：相同输入渲染结果逐字一致（哈希相同）；每类结构缺陷都有确定结果与可读定位；校验器不调用任何模型。
- 不做：内容质量判断。

### M4 持久化、Outbox 与事件流（阶段二）— 已完成，tag `M4`

- 目标：方案 §12"事务内迁移 + Outbox 异步"与 §14.2 事件序号补取。
- 范围：
  - Flyway 迁移（业务 schema `throughline` 的全部表；`agentscope_runtime` schema 已在 V2 创建，独立数据源与连接池配置随 M6 的上下文表一起落实）。
  - 聚合映射（Spring Data JPA）+ 查询模型（JdbcClient）；乐观锁。
  - `OutboxEvent` 表 + Worker 租约领取（租约超时回收、幂等键）。
  - 工作流事件表 + SSE 推送 + 断线按序号补取。
  - embedded-postgres 集成测试。
- 验收：迁移、产物版本与循环计数同事务提交；Worker 重复消费不产生重复产物；SSE 重连补取无缺口无重复；服务重启后循环计数与任务续跑正确。
- 不做：真实 Agent。

### M5 Agent 端口、契约与假 Agent（阶段二）— 已完成，tag `M5`

- 目标：方案 §5.3 输出契约、§9.1 角色、§9.3 上下文组装的落地，并用 Fake 跑通闭环。
- 范围：
  - 五个角色端口（RequirementAnalyst / ProductDesignAdvisor / PrdAuthor / PrdReviewer / ProductExpert）与输入包、输出契约。
  - 版本化 JSON Schema 校验；不合格只重试当前步骤，不推进工作流。
  - 上下文组装器（最小必要输入；评审隔离）。
  - 可回放 Fake 适配器 + 端到端流程测试。
- 验收：Fake 端到端跑通 澄清 → 冻结 → 编写 → 专家咨询 → 校验 → 评审 → 修订 → 复查 → 验收 → 导出；契约测试覆盖缺字段、格式错误、超时、重复响应；评审输入包不含作者私有上下文与未批准专家意见。
- 不做：真实 Codex / WorkBuddy 调用。

### M6 AgentScope 适配与上下文存储（阶段二 / 三）— 已完成，tag `M6`

- 目标：方案 §9.2 / §9.4 的会话、上下文、检查点、恢复与隔离。
- 范围：
  - 基于 AgentScope 2.0.5 正式持久化接口（`AgentStateStore` / `PostgresAgentStateStore`）实现上下文持久化；`agent-context-store` 保存会话元数据、检查点索引、归档策略。
  - 会话边界与复用规则：分析师多轮复用、作者绑定基线与模板、评审每次新会话、专家按主题有界会话。
  - 检查点与孤立轮次回退（上下文不得领先于正式产物）。
  - 运行事件转换、超时与取消。
- 验收：换 Worker 从安全检查点恢复；检查点幂等；并发追加冲突被检测；评审会话无法恢复作者 / 分析师 / 专家会话；跨项目读取被拒绝；产物未提交时孤立轮次作废或回退。
- 不做：真实模型调用（用 Fake 模型 / 适配器）。

### M7 应用层与 Web API（阶段三）— 已完成，tag `M7`

- 目标：方案 §14.1 业务动作接口与权限骨架。
- 范围：
  - 命令用例（幂等键、期望工作流版本、权限与资源版本校验）与查询用例。
  - REST API + DTO（不暴露领域实体）+ 统一错误模型。
  - 权限骨架：项目成员 / 产品决策人 / 模板管理员；高权限动作审计。
  - SSE 端点与事件序号。
- 验收：API 契约测试；重复提交（幂等键）不重复推进；过期版本号命令被拒绝；无权限命令被拒绝。
- 不做：前端。

### M8 Codex / WorkBuddy 真实连接器（阶段三）— 已完成，tag `M8`

- 目标：方案 §11 端口与适配器落地。
- 范围：
  - Codex 连接器（调用方式待阶段一结论；独立工作目录与运行配置；评审隔离；进程回收）。
  - WorkBuddy 连接器（编写 / 修订、专家咨询；API 优先；半自动交接包 + 导入兜底）。
  - 幂等键、有限重试、退避、熔断、超时取消、计费与错误记录；密钥仅服务端保存。
- 验收：超时或崩溃不留"运行中"伪状态；重试不产生重复产物；半自动导入保留输入摘要与人工操作审计；外部 Agent 无数据库写权限。
- 不做：RAG、MCP。

### M9 导出与三栏工作台（阶段三）— 已完成，tag `M9`

- 目标：方案 §7.8 导出与 §14.3 工作台。
- 范围：
  - Markdown 导出器（允许列表渲染、可追溯版本信息、不含内部过程产物）；评审摘要单独导出。
  - 三栏工作台前端（React + TypeScript + Vite）：阶段流程、中栏产物与对话、决策收件箱；SSE 去重与补取。
- 验收：导出文件干净且记录需求版本、模板版本、PRD 版本、导出时间；不含内部讨论与未批准意见；前端断线重连后状态一致；"自动处理 / 等待用户 / 技术失败"三种状态可区分。
- 不做：Spring AI 能力。

### M10 Spring AI 增强（阶段四）— 已完成，tag `M10`

- 目标：方案 §10 的可选增强，全部通过配置开关隔离。
- 范围：
  - 直连模型与结构化输出（仍经 JSON Schema 与领域校验）。
  - 知识 ETL + pgvector 检索（来源、版本、权限过滤、引用编号）。
  - 只读 MCP 工具网关（白名单、参数校验、限流、审计）。
  - Advisor 与 AI 观测。
- 验收：关闭开关后核心流程完整可用；检索结果只作参考，不替代固定事实文档；不存在重复工具注册与 Agent 调度；普通 Agent 不能通过工具冻结基线或写正式 PRD。
- 不做：写操作工具。

### M11 生产化（阶段五）— 已完成，tag `M11`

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
| AgentScope 2.0.5 与 Boot 4.2.1 / reactor 2026.0.1 的运行期兼容性 | Agent 运行或上下文持久化异常 | M0 只锁版本并做依赖树审计；M6 用真实用例验证，不通过则固定 reactor 版本或升级 AgentScope |
| 无 Docker | 无法用 Testcontainers，也无法本地验证 pgvector | embedded-postgres 做集成测试；pgvector 相关测试延后到 M10，用专用镜像或测试替身 |
| Codex / WorkBuddy 接口未知 | 影响自动化程度 | 端口 + Fake + 标准交接包；连接器隔离（M5、M8） |
| 需求范围大、里程碑多 | 交付周期长 | 严格一次一个里程碑，先闭环再增强 |
| 上下文领先于正式产物 | 恢复出错误内容 | 检查点绑定产物版本、孤立轮次回退（M6） |
| Boot 4 的自动配置模块化与 Jackson 3 默认 | 依赖或序列化行为与经验不同 | 以 Boot BOM 为准；需要 Jackson 2 的组件显式确认；M0 建立依赖审计手段 |
| 前端工作量 | 拖慢整体 | 独立里程碑，后端先行（M9） |

## 10. 后续（D5 全流程扩展立项）

M1–M11 已完成需求 → PRD 闭环与生产化基线。按 D5 范围策略，后续设计、开发、测试、运维部署阶段需单独立项，
先补充技术方案再排里程碑：

1. 设计阶段：设计稿/接口契约产物、设计评审角色与质量门禁。
2. 开发阶段：代码任务拆解、受控仓库/分支工作区、代码评审与合并门禁。
3. 测试阶段：测试用例/自动化测试生成、缺陷闭环与发布准入。
4. 运维部署阶段：发布单、环境配置、灰度与回滚、线上观测与事故复盘。
5. 持续演进：独立 Worker / 上下文实例 / 消息队列拆分、分区启用与评测集接入真实历史需求。

## 11. 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| v1.0 | 2026-12-21 | 初版，依据技术方案 v0.3 与本机环境实测结果编制 |
| v1.1 | 2026-12-21 | 确认 D1–D4：Boot 4.2.1 + Spring AI 2.1.1 + AgentScope 2.0.5、本地仓库先行、前端 React + TS + Vite；项目当时定名 PrdLoom（织需） |
| v1.2 | 2026-12-21 | M0 完成：工程骨架、依赖基线与审计结论记录到 ADR-0001；下一步进入 M1 |
| v1.3 | 2026-12-21 | 项目更名为 Throughline（主线），范围从 PRD 协作扩展到软件研发全流程（需求 → 设计 → 开发 → 测试 → 运维部署）；坐标与包名统一为 `throughline-*` / `io.throughline`；配置 GitHub 远程仓库。现有里程碑范围需按新范围复核（待确认） |
| v1.4 | 2026-12-21 | 确认 D5 范围策略（先 PRD 闭环、后全流程扩展）；开始 M1 工作流领域内核 |
| v1.5 | 2026-12-21 | M1 完成：工作流状态机、迁移表、守卫与循环上限、快照重建，78 个单元测试、行覆盖率 99.22%；状态迁移表文档 `docs/state-machine.md` 与代码由测试保持一致；下一步进入 M2 |
| v1.6 | 2026-12-21 | M1.1 补丁：失败边放宽为任意非终态（仅 SYSTEM），新增自动失败重试上限（默认 3，人工可越过留痕），确认模板版本在工作流内不可变、导出失败保持 ACCEPTANCE_READY；90 个单元测试 |
| v1.7 | 2026-12-21 | M2 完成：产物与版本、需求基线与条目、模板包、评审问题、专家咨询、决策、AgentRun、Outbox，以及冻结就绪 / 验收条件 / 基线变更影响分析；99 个单元测试、行覆盖率 99.68%；下一步进入 M3 |
| v1.8 | 2026-12-21 | M3 完成：Markdown 解析、结构化渲染、导入外壳规范化、确定性结构校验（25 类问题编码）与金样测试；56 个单元测试、行覆盖率 99.75%；约定写入 `docs/prd-markdown-conventions.md`；下一步进入 M4 |
| v1.9 | 2026-12-21 | M4 完成：业务 schema V2 迁移（11 张表 + `agentscope_runtime` schema）、工作流 JPA 乐观锁与行锁、产物/事件/Outbox/其余聚合仓库、事务内迁移+Outbox+产物版本、租约 Worker、按序号补取；28 个集成测试；新增 `.gitattributes` 统一 LF；下一步进入 M5 |
| v1.10 | 2026-12-22 | M5 完成：新增 `throughline-workflow-application`（五个角色端口、版本化 JSON Schema 契约与校验、上下文组装器与评审隔离、六个步骤处理器、用户命令服务、可回放 Fake）；持久化新增 V3 迁移（原始需求、澄清问答、PRD 覆盖关系）、端口适配器与 Outbox 桥接；64 个单元测试（行覆盖率 86.20%）与端到端落库集成测试；契约说明写入 `docs/agent-contracts.md`；下一步进入 M6 |
| v1.11 | 2026-12-22 | M6 完成：新增 `throughline-agent-context-store`（`agentscope_runtime` 独立数据源与迁移、会话元数据、有序上下文条目、检查点、孤立轮次作废与回退、归档脱敏、会话复用策略与项目/角色隔离）与 `throughline-agentscope-adapter`（官方 `PostgresAgentStateStore` 接入、项目作用域装饰器、运行事件转换、会话感知任务执行器）；用脚本化假模型真实跑通 AgentScope 2.0.5 运行期，ADR-0001 兼容性结论为通过；上下文存储 5 个单元测试 + 9 个集成测试，适配层 3 个单元测试 + 13 个集成测试；说明写入 `docs/agent-context-store.md`；下一步进入 M7 |
| v1.12 | 2026-12-22 | M7 完成：命令用例接受客户端期望版本（领域乐观锁强制）、接入项目权限端口与高权限审计端口；持久化新增 V4 审计表；新增 `throughline-web-api`（REST 命令与查询、DTO、统一错误模型、基于配置的权限骨架、SSE 与按序号补取）；`throughline-app` 装配持久化、上下文存储、AgentScope 适配与 Web API；API 契约测试覆盖幂等重放、过期版本拒绝、无权限拒绝、事件补取与 SSE 订阅；说明写入 `docs/web-api.md`；下一步进入 M8 |
| v1.13 | 2026-12-22 | M8 完成：新增 `throughline-external-agent`（HTTP / 受限进程 / 仅人工交接三种传输、有限重试与退避、熔断、交接包与导入审计、评审隔离守卫）与 `throughline-codex-connector`、`throughline-workbuddy-connector`（分别实现分析师 / 顾问 / 评审员与作者 / 专家端口）；连接器模块构建期禁止数据库依赖；应用在连接器启用时装配真实工作流执行器；验收测试覆盖超时与失败不留运行中伪状态、重试不产生重复产物、交接导入保留输入摘要与人工审计；说明写入 `docs/external-connectors.md`；下一步进入 M9 |
| v1.14 | 2026-12-22 | M9 完成：模板引擎新增干净的 PRD Markdown 导出器（允许列表清洗、标题后写入 PRD / 需求基线 / 模板版本、导出时间与内容哈希、渲染失败不推进状态）与评审摘要单独导出；Web API 新增导出下载、交接包导入端点、澄清问答查询、产物按版本查询、含已关闭问题的评审对照与 SSE `Last-Event-ID` 补取；新增独立前端 `throughline-workbench`（React 19 + TypeScript + Vite 三栏工作台，阶段流程 / 产物与对话 / 决策收件箱，SSE 去重补取与断线重连一致，自动处理 / 等待用户 / 技术失败三态区分）；后端 383 个测试（template-engine 行覆盖率 98.36%、workflow-application 85.51%），前端 15 个 vitest 用例与生产构建通过；说明写入 `docs/export-and-workbench.md`；下一步进入 M10 |
| v1.15 | 2026-12-22 | M10 完成：新增 `throughline-spring-ai-support`（全部经总开关 `throughline.ai.enabled` 与子开关隔离）：直连模型经 Spring AI `ChatClient` + `AiObservationAdvisor`/`KnowledgeReferenceAdvisor`，输出仍由自研 `ContractValidator` 校验且不写状态；知识 ETL（审批门禁、确定性切片、索引版本、引用编号）+ Spring AI `VectorStore`（PgVectorStore / SimpleVectorStore 测试替身）检索与项目/密级/生效期/版本过滤；只读 MCP 工具网关（`POST /mcp` JSON-RPC、5 个白名单工具、参数 Schema、滑动窗口限流、权限校验、调用审计）；Micrometer AI 指标；Flyway V5 新增知识文档/切片与工具审计表；解决 Spring AI 与 AgentScope/Hibernate 的 victools/networknt/antlr4 依赖冲突（ADR-0001 M10 结果）；关闭开关时核心流程完整可用且无 AI Bean；新增 45 个模块单元测试（行覆盖率 86.41%）与 4 个应用集成测试，全仓 433 个测试通过；说明写入 `docs/spring-ai-support.md`；下一步进入 M11 |
| v1.16 | 2026-12-22 | M11 完成：新增 `throughline-observability`（traceId/MDC 与 `X-Trace-Id`、HTTP API 滑动窗口限流 429 `RATE_LIMITED`、敏感信息脱敏、请求/限流指标）；持久化新增 V6 生产索引与上下文 V2 归档索引；新增上下文定时归档脱敏（`AgentContextRetentionService` / `ContextRetentionScheduler`，超期关闭或过期会话归档）；新增产品决策人审计查询端点 `GET /api/projects/{projectId}/audit`；`/actuator/prometheus` 接入 Micrometer Prometheus 并绑定工作流/Agent/评审/决策/知识/上下文/SSE 指标；新增离线评测集 4 个案例与确定性不变量运行器（`EvaluationSetTest`）；新增 Worker 崩溃租约回收故障恢复演练测试；补齐 GitHub Actions CI（后端 verify + 依赖审计 + 前端测试构建）与 `docs/deployment-and-operations.md`、`docs/evaluation-set.md` 运维手册；全仓 449 个测试通过（observability 行覆盖率 85.71%）；说明写入 `docs/deployment-and-operations.md` 与 `docs/evaluation-set.md`；下一步进入 D5 全流程扩展立项 |
| v1.17 | 2026-12-22 | 补充启动操作流程与部署流程：新增 `docs/startup-and-deployment-guide.md`、数据库建库/初始化/校验 SQL（`scripts/db/`）、Windows 本地启动脚本 `scripts/start-local.ps1`、systemd/Nginx/env 部署模板（`deploy/`）与发布打包脚本 `scripts/package-release.sh`；修复 `throughline-app` 未绑定 Spring Boot `repackage` 的问题，使用 `exec` classifier 生成可执行 fat jar（保留原始 thin jar 供测试），并用 embedded-postgres 实测 fat jar 自动完成业务库 V1–V6 与上下文库 V1–V2 迁移 |
