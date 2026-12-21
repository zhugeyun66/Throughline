# 工作流状态迁移表

定义见技术方案 §6；代码实现见 `throughline-workflow-domain` 的 `WorkflowTransition`。
本文档由 `StateMachineDocTest` 校验：每个状态与每条迁移的常量名都必须出现在下表中。

## 状态

| 状态 | 含义 | 终态 | 等待用户 |
| --- | --- | --- | --- |
| `REQUIREMENT_CLARIFYING` | 需求澄清中 | 否 | 否 |
| `WAITING_USER_CLARIFICATION` | 等待用户回答澄清问题 | 否 | 是 |
| `WAITING_BASELINE_CONFIRM` | 等待用户确认需求基线 | 否 | 是 |
| `PRD_DRAFTING` | PRD 编写中 | 否 | 否 |
| `EXPERT_CONSULTING` | 产品需求专家咨询中 | 否 | 否 |
| `TEMPLATE_VALIDATING` | 模板结构检查中 | 否 | 否 |
| `PRD_REVIEWING` | Codex 独立评审中 | 否 | 否 |
| `PRD_REVISING` | 按评审问题修订中 | 否 | 否 |
| `WAITING_USER_DECISION` | 等待用户决策 | 否 | 是 |
| `ACCEPTANCE_READY` | 满足验收条件，可导出 | 否 | 否 |
| `EXPORTED` | 已导出 Markdown | 是 | 否 |
| `FAILED` | 技术失败，可重试或人工恢复 | 否 | 否 |
| `CANCELLED` | 用户取消 | 是 | 否 |

## 迁移

| 迁移 | 命令 | 来源状态 | 目标状态 | 允许角色 | 守卫 | 后置动作 |
| --- | --- | --- | --- | --- | --- | --- |
| `CLARIFICATION_REQUESTED` | `REQUEST_CLARIFICATION` | `REQUIREMENT_CLARIFYING` | `WAITING_USER_CLARIFICATION` | SYSTEM | — | — |
| `CLARIFICATION_ANSWERED` | `SUBMIT_CLARIFICATION_ANSWERS` | `WAITING_USER_CLARIFICATION` | `REQUIREMENT_CLARIFYING` | 项目成员、产品决策人 | — | — |
| `BASELINE_PROPOSED` | `PROPOSE_BASELINE` | `REQUIREMENT_CLARIFYING` | `WAITING_BASELINE_CONFIRM` | SYSTEM、项目成员、产品决策人 | — | — |
| `BASELINE_REVISION_REQUESTED` | `REQUEST_BASELINE_REVISION` | `WAITING_BASELINE_CONFIRM` | `REQUIREMENT_CLARIFYING` | 项目成员、产品决策人 | — | — |
| `BASELINE_CONFIRMED` | `CONFIRM_BASELINE` | `WAITING_BASELINE_CONFIRM` | `PRD_DRAFTING` | 产品决策人 | 冻结就绪检查（§7.2） | 绑定基线版本并重置全部循环计数 |
| `EXPERT_CONSULTATION_REQUESTED` | `REQUEST_EXPERT_CONSULTATION` | `PRD_DRAFTING` | `EXPERT_CONSULTING` | SYSTEM、项目成员、产品决策人 | 触发类型与角色一致；咨询次数上限（§7.4） | 咨询计数 +1 |
| `EXPERT_CONSULTATION_COMPLETED` | `COMPLETE_EXPERT_CONSULTATION` | `EXPERT_CONSULTING` | `PRD_DRAFTING` | SYSTEM | — | — |
| `EXPERT_RAISED_USER_DECISION` | `RAISE_USER_DECISION` | `EXPERT_CONSULTING` | `WAITING_USER_DECISION` | SYSTEM | — | — |
| `PRD_DRAFT_SUBMITTED` | `SUBMIT_PRD_DRAFT` | `PRD_DRAFTING` | `TEMPLATE_VALIDATING` | SYSTEM | — | — |
| `DRAFT_RETURNED_FOR_STRUCTURE_FIX` | `RETURN_DRAFT_FOR_STRUCTURE_FIX` | `TEMPLATE_VALIDATING` | `PRD_DRAFTING` | SYSTEM、项目成员、产品决策人 | 初稿结构返工次数上限 | 返工计数 +1 |
| `REVISION_RETURNED_FOR_STRUCTURE_FIX` | `RETURN_REVISION_FOR_STRUCTURE_FIX` | `TEMPLATE_VALIDATING` | `PRD_REVISING` | SYSTEM、项目成员、产品决策人 | 修订稿结构返工次数上限 | 返工计数 +1 |
| `STRUCTURE_VALIDATION_SUCCEEDED` | `STRUCTURE_VALIDATION_PASSED` | `TEMPLATE_VALIDATING` | `PRD_REVIEWING` | SYSTEM | — | 重置初稿返工计数 |
| `REVIEW_REPORTED_DEFECTS` | `REVIEW_FOUND_DEFECTS` | `PRD_REVIEWING` | `PRD_REVISING` | SYSTEM | 自动修订轮次上限（§7.7） | 自动修订轮次 +1，重置修订返工计数 |
| `REVIEW_RAISED_USER_DECISION` | `REVIEW_RAISED_DECISION` | `PRD_REVIEWING` | `WAITING_USER_DECISION` | SYSTEM | — | — |
| `ACCEPTANCE_CONDITIONS_MET` | `REVIEW_ACCEPTED` | `PRD_REVIEWING` | `ACCEPTANCE_READY` | SYSTEM | 验收条件（§7.8） | — |
| `REVISION_SUBMITTED` | `SUBMIT_REVISION` | `PRD_REVISING` | `TEMPLATE_VALIDATING` | SYSTEM | — | — |
| `DECISION_MODIFY_BASELINE` | `DECIDE_MODIFY_BASELINE` | `WAITING_USER_DECISION` | `REQUIREMENT_CLARIFYING` | 产品决策人 | — | — |
| `DECISION_ACCEPT_SUGGESTION` | `DECIDE_ACCEPT_SUGGESTION` | `WAITING_USER_DECISION` | `PRD_REVISING` | 产品决策人 | — | 重置修订返工计数 |
| `PRD_EXPORTED` | `EXPORT_PRD` | `ACCEPTANCE_READY` | `EXPORTED` | 产品决策人 | — | 记录导出的 PRD 版本 |
| `WORKFLOW_FAILED` | `FAIL_WORKFLOW` | 任意非终态（不含 `FAILED`） | `FAILED` | SYSTEM | — | 记录失败来源状态与错误信息 |
| `FAILED_WORKFLOW_RETRIED` | `RETRY_FAILED_WORKFLOW` | `FAILED` | 失败来源状态 | SYSTEM、项目成员 | 存在失败来源状态；自动重试次数上限 | 清除失败信息；系统重试计数 +1（人工不计） |
| `WORKFLOW_CANCELLED` | `CANCEL_WORKFLOW` | 任意非终态 | `CANCELLED` | 项目成员、产品决策人 | 必须提供取消原因 | 记录取消原因 |

## 循环上限（`WorkflowPolicy`）

| 策略 | 默认值 | 依据 |
| --- | --- | --- |
| 自动修订轮次 `maxAutoRevisionRounds` | 3 | 方案 §7.7 |
| 自动咨询次数 `maxAutoConsultations` | 2 | 方案 §7.4 |
| 按需咨询次数 `maxOnDemandConsultations` | 5 | 方案要求项目级上限，未给数值，取默认值 |
| 初稿结构返工次数 `maxDraftFixAttempts` | 3 | 方案未定义，按 §2.2 补充 |
| 修订稿结构返工次数 `maxRevisionFixAttempts` | 3 | 方案未定义，按 §2.2 补充 |
| 自动失败重试次数 `maxFailureRetries` | 3 | 方案未定义，按 §2.2 补充；设为 0 即禁止系统自动重试 |

超限后的行为：

- 自动修订达到上限：拒绝继续自动修订，必须进入 `WAITING_USER_DECISION`（方案 §7.7）。
- 咨询达到上限：拒绝发起咨询，编写流程继续（不构成死锁）。
- 结构返工达到上限：拒绝 SYSTEM 继续返工；人工可以显式越过，事件记录 `manualOverrideCode` 留痕。
- 自动失败重试达到上限：拒绝 SYSTEM 自动重试；人工可以恢复，事件记录 `manualOverrideCode` 留痕。人工重试不消耗自动预算。

所有循环计数在确认新的需求基线（`CONFIRM_BASELINE`）时重置。

## 对方案的补充

1. **取消边**：方案只说明 `CANCELLED` 是独立终态，未画出迁移边；本实现允许从任意非终态（含 `FAILED`）取消。
2. **失败边放宽**：方案状态图只画了 `PRD_DRAFTING`、`PRD_REVIEWING` 两条失败边。需求澄清、专家咨询、模板校验、修订、验收就绪等阶段同样可能发生不可恢复错误，界面又必须区分“正在自动处理 / 等待用户 / 技术失败”（§14.3），因此改为任意非终态都可进入 `FAILED`（已在 `FAILED` 的流程不重复置失败）。仅 `SYSTEM` 可触发失败，人工通过重试恢复或取消结束。
3. **失败与重试的语义**：
   - 可恢复错误（超时、抖动、Worker 崩溃、租约过期、Agent 输出契约不合格）不改变工作流状态，由 Worker 幂等重试或从安全检查点恢复（§5.3、§11.1、§12、§9.4）。
   - 不可恢复错误（重试耗尽、鉴权或配置失效、模板包哈希不匹配或缺失、上下文检查点损坏、数据库不可写）进入 `FAILED`。
   - 命令被拒绝（非法迁移、越权、门禁不通过、版本冲突）不是技术失败，状态不变。
   - 失败不消耗修订、咨询与返工计数；重试回到失败来源状态。
4. **导出失败**：导出是用户命令，渲染失败时事务回滚，状态保持 `ACCEPTANCE_READY`，幂等键保证可重试，不进入 `FAILED`。若将来导出改为异步任务，再按统一规则处理（M9 最终确认）。
5. **结构返工上限**：方案状态图未定义 `TEMPLATE_VALIDATING` 往返循环的上限，本实现按 §2.2 补充计数与上限。
6. **用户决定的修订不计入自动三轮**：`DECIDE_ACCEPT_SUGGESTION` 不消耗自动修订预算，否则人工决策后无路可走。
7. **模板版本不可变**：模板版本在工作流创建时快照，整个流程内不可变，没有任何命令可以修改它；循环计数不会因模板变化重置，只在确认新需求基线时重置。
   - 模板升级只新增 `TemplateVersion`，不修改旧版本；进行中的工作流继续使用它快照的版本。
   - 项目要换模板：必须等当前工作流结束（`EXPORTED` / `CANCELLED`），再用新模板版本新建工作流；已冻结的需求基线可沿用，PRD 按新模板重新编写与校验。
   - 校验器必须按工作流快照的模板版本取模板，不能按项目当前版本，否则升级会悄悄改变在途流程的校验标准（违反 §8.1）。