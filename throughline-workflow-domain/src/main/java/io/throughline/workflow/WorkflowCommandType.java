package io.throughline.workflow;

/**
 * 触发工作流状态迁移的命令类型。
 *
 * <p>命令围绕业务动作设计，不提供“让 Agent 继续聊”的通用入口（技术方案 §14.1）。
 */
public enum WorkflowCommandType {

    REQUEST_CLARIFICATION,
    SUBMIT_CLARIFICATION_ANSWERS,
    PROPOSE_BASELINE,
    REQUEST_BASELINE_REVISION,

    /** 需要专用命令对象携带基线版本与冻结就绪检查结果。 */
    CONFIRM_BASELINE(true),
    REQUEST_EXPERT_CONSULTATION(true),
    REVIEW_ACCEPTED(true),
    FAIL_WORKFLOW(true),
    EXPORT_PRD(true),

    COMPLETE_EXPERT_CONSULTATION,
    RAISE_USER_DECISION,
    SUBMIT_PRD_DRAFT,
    RETURN_DRAFT_FOR_STRUCTURE_FIX,
    RETURN_REVISION_FOR_STRUCTURE_FIX,
    STRUCTURE_VALIDATION_PASSED,
    REVIEW_FOUND_DEFECTS,
    REVIEW_RAISED_DECISION,
    SUBMIT_REVISION,
    DECIDE_MODIFY_BASELINE,
    DECIDE_ACCEPT_SUGGESTION,
    RETRY_FAILED_WORKFLOW,
    CANCEL_WORKFLOW;

    private final boolean payloadRequired;

    WorkflowCommandType() {
        this(false);
    }

    WorkflowCommandType(boolean payloadRequired) {
        this.payloadRequired = payloadRequired;
    }

    /** 是否必须使用携带业务载荷的专用命令对象。 */
    public boolean requiresPayload() {
        return payloadRequired;
    }
}