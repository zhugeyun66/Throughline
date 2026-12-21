package io.throughline.workflow;

import java.util.UUID;

/**
 * 迁移守卫拒绝：门禁未通过，工作流不推进。
 */
public final class GuardViolationException extends WorkflowException {

    private final String code;

    public GuardViolationException(
            UUID workflowId, WorkflowState state, WorkflowCommandType command, String code, String message) {
        super(workflowId, "命令 " + command + " 在状态 " + state + " 被门禁 " + code + " 拒绝：" + message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}