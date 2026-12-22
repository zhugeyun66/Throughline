# Agent 端口与输出契约

M5 交付物说明。代码在 `throughline-workflow-application`，实现对应技术方案 §5.3、§9.1、§9.3 与 §11.1。

## 1. 五个角色端口

| 端口 | 角色 | 输入包 | 输出契约 | 禁止 |
| --- | --- | --- | --- | --- |
| `RequirementAnalystPort` | 需求分析师 | `RequirementAnalysisInput` | `requirement-analysis:1.0.0` | 代替用户冻结基线 |
| `ProductDesignAdvisorPort` | 产品方案顾问（可选） | `ProductDesignInput` | `product-design-advice:1.0.0` | 改 PRD、覆盖评审结论 |
| `PrdAuthorPort` | PRD 作者 | `PrdAuthoringInput` | `prd-draft:1.0.0` | 自行扩大冻结范围 |
| `PrdReviewerPort` | PRD 评审员 | `PrdReviewInput` | `prd-review:1.0.0` | 改 PRD、读作者私有上下文 |
| `ProductExpertPort` | 产品需求专家 | `ExpertConsultationInput` | `expert-consultation:1.0.0` | 改基线、直接写最终 PRD |

端口只返回 `AgentRawResponse`（原始 JSON + 计费与会话元数据）。原始结果一律视为不可信数据，
必须先通过契约校验与领域校验才能形成候选产物或推进工作流。

## 2. 版本化契约

- Schema 资源：`throughline-workflow-application/src/main/resources/contracts/<contractId>-<version>.json`。
- 契约引用：`ContractRef`（如 `ContractRef.PRD_REVIEW`）；版本不支持时报告 `CONTRACT_VERSION_UNSUPPORTED`。
- 结构校验：`JsonSchemaValidator` 支持 `type`（含类型数组）、`required`、`properties`、
  `additionalProperties: false`、`items`、`enum`、`minItems`、`minLength`、`pattern`。
- 校验顺序：契约版本是否受支持 → 载荷是否为 JSON → Schema 结构校验 → 声明版本是否一致 → 步骤语义校验。

语义校验（确定性 Java，不调用模型）：

| 契约 | 语义校验要点 |
| --- | --- |
| `requirement-analysis` | 条目与问题编号唯一；枚举取值有效；未提问时基线必须满足冻结前置条件 |
| `prd-draft` | 接入方式与内容一致；章节键与模板一致；覆盖关系引用冻结需求与模板章节；专家意见可处置 |
| `prd-review` | 上一轮每个未关闭问题必须被关闭、撤回或重新提出；BLOCKER/MAJOR 必须带依据；关联需求有效 |
| `expert-consultation` | 引出新决策时必须给出决策请求；关联需求与章节有效 |
| `product-design-advice` | 至少一个备选方案 |

契约不合格只重试当前 Agent 步骤，不推进工作流；重试次数用尽后记录失败运行并让任务回到可重新领取状态。

## 3. 上下文隔离

`ContextAssembler` 从 `ContextMaterial`（全部可用材料）生成各角色的最小输入包：

- 需求分析：原始需求、澄清问答、当前候选条目、已批准决策。
- PRD 作者：冻结需求、指定模板、已批准决策、作者侧专家意见、待处理问题与结构问题。
- PRD 评审：冻结需求、指定模板、PRD 正文、已批准决策、显式携带的上一轮未关闭问题；
  **不含**作者私有上下文、澄清问答与未经批准的专家意见。
- 产品需求专家：冻结需求、指定模板、当前草稿、已批准决策。
- 模板按工作流快照版本读取；版本不一致直接拒绝，不按项目当前版本兜底。

## 4. 步骤与任务

`AgentTaskType` → 步骤处理器（`PrdWorkflowTaskExecutor` 分发）：

| 任务 | 来源状态 | 产出 |
| --- | --- | --- |
| `REQUIREMENT_ANALYSIS` | `REQUIREMENT_CLARIFYING` | 候选基线 + 澄清问题；提问则等待用户，否则提出基线候选 |
| `EXPERT_CONSULTATION` | `EXPERT_CONSULTING` | 咨询记录；引出新决策则进入等待用户决策 |
| `PRD_DRAFTING` | `PRD_DRAFTING` | 起草前会诊 → 初稿 → 提交前自检 → 提交结构检查 |
| `STRUCTURE_VALIDATION` | `TEMPLATE_VALIDATING` | 确定性结构检查；不合格按阶段返回编写或修订 |
| `PRD_REVIEW` | `PRD_REVIEWING` | 评审报告与问题；结论由验收条件与轮次上限确定性决定 |
| `PRD_REVISION` | `PRD_REVISING` | 新 PRD 版本 + 覆盖关系 + 问题接受修订 |

幂等：每个步骤先校验来源状态，状态已推进时直接结束；命令、任务与运行幂等键由
`工作流 + 步骤键 + 乐观锁版本` 组成，重复投递不会重复推进或重复写入产物。

## 5. 本里程碑不做

- 真实 Codex / WorkBuddy 调用（M8）。
- AgentScope 会话与上下文持久化（M6）；作者私有上下文由会话承载，应用层不落库。
- 干净的 Markdown 导出器与三栏工作台（M9）；本里程碑的导出命令只记录导出的 PRD 版本。
- 模板包的持久化与模板管理权限；当前由 `TemplateCatalog` 端口提供（M5 用内存目录）。
