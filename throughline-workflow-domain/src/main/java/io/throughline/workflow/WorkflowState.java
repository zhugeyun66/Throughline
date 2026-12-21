package io.throughline.workflow;

/**
 * 工作流状态，定义见技术方案 §6。
 *
 * <p>{@link #FAILED} 表示技术失败，可重试或人工恢复；用户取消是独立的 {@link #CANCELLED} 终态。
 */
public enum WorkflowState {

    REQUIREMENT_CLARIFYING,
    WAITING_USER_CLARIFICATION,
    WAITING_BASELINE_CONFIRM,
    PRD_DRAFTING,
    EXPERT_CONSULTING,
    TEMPLATE_VALIDATING,
    PRD_REVIEWING,
    PRD_REVISING,
    WAITING_USER_DECISION,
    ACCEPTANCE_READY,
    EXPORTED,
    FAILED,
    CANCELLED;

    /** 终态：不再接受任何命令。 */
    public boolean isTerminal() {
        return this == EXPORTED || this == CANCELLED;
    }

    /** 等待用户处理的状态（界面右栏决策收件箱）。 */
    public boolean isWaitingForUser() {
        return this == WAITING_USER_CLARIFICATION
                || this == WAITING_BASELINE_CONFIRM
                || this == WAITING_USER_DECISION;
    }

    /** 技术失败状态。 */
    public boolean isFailed() {
        return this == FAILED;
    }
}