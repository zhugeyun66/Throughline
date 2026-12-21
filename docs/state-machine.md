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
| `BASELINE_CONFIRMED` | `CONFIRM_BASELINE` | `WAITING_BASELINE_CONFIRM` | `PRD_DRAFTING` | 产品决策人 | 冻结就绪检查（§7.2） | 绑定基线版本并重置循环计数 |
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
| `DRAFTING_FAILED` | `FAIL_WORKFLOW` | `PRD_DRAFTING` | `FAILED` | SYSTEM | — | 记录失败来源状态与错误信息 |
| `REVIEW_FAILED` | `FAIL_WORKFLOW` | `PRD_REVIEWING` | `FAILED` | SYSTEM | — | 记录失败来源状态与错误信息 |
| `FAILED_WORKFLOW_RETRIED` | `RETRY_FAILED_WORKFLOW` | `FAILED` | 失败来源状态 | SYSTEM、项目成员 | 存在失败来源状态 | 清除失败信息 |
| `WORKFLOW_CANCELLED` | `CANCEL_WORKFLOW` | 任意非终态 | `CANCELLED` | 项目成员、产品决策人 | 必须提供取消原因 | 记录取消原因 |

## 循环上限（`WorkflowPolicy`）

| 策略 | 默认值 | 依据 |
| --- | --- | --- |
| 自动修订轮次 `maxAutoRevisionRounds` | 3 | 方案 §7.7 |
| 自动咨询次数 `maxAutoConsultations` | 2 | 方案 §7.4 |
| 按需咨询次数 `maxOnDemandConsultations` | 5 | 方案要求项目级上限，未给数值，取默认值 |
| 初稿结构返工次数 `maxDraftFixAttempts` | 3 | 方案未定义，按 §2.2"所有自动循环必须有最大轮次"补充 |
| 修订稿结构返工次数 `maxRevisionFixAttempts` | 3 | 同上 |

超限后的行为：

- 自动修订达到上限：拒绝继续自动修订，必须进入 `WAITING_USER_DECISION`（方案 §7.7）。
- 咨询达到上限：拒绝发起咨询，编写流程继续（不构成死锁）。
- 结构返工达到上限：拒绝 SYSTEM 继续返工；人工可以显式越过，事件记录 `manualOverrideCode` 留痕（方案 §2.2 不允许静默通过）。

## 对方案的补充与待确认项

1. **取消边**：方案只说明 `CANCELLED` 是独立终态，未画出迁移边；本实现允许从任意非终态（含 `FAILED`）取消。
2. **失败重试**：方案要求 `FAILED` 支持重试或人工恢复；本实现回到失败来源状态，并保留失败信息直到重试成功。
3. **结构返工上限**：方案状态图未定义 `TEMPLATE_VALIDATING` 往返循环的上限，本实现按 §2.2 补充计数与上限。
4. **用户决定的修订不计入自动三轮**：`DECIDE_ACCEPT_SUGGESTION` 不消耗自动修订预算，否则人工决策后无路可走。
5. **待确认**：方案状态图只允许 `PRD_DRAFTING` 与 `PRD_REVIEWING` 进入 `FAILED`；其他阶段（如专家咨询、模板校验、修订）的技术失败是否也进入 `FAILED`，需要确认。
6. **待确认**：模板版本在项目启动时绑定；模板升级后循环计数如何重置，需要在 M3 / M7 明确。