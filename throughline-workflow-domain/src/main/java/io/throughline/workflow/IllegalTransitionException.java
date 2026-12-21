package io.throughline.workflow;

import java.util.UUID;

/**
 * 当前状态不允许执行该命令。
 */
public final class IllegalTransitionException extends WorkflowException {

    public IllegalTransitionException(UUID workflowId, WorkflowState state, WorkflowCommandType command) {
        super(workflowId, "状态 " + state + " 不允许执行命令 " + command);
    }
}