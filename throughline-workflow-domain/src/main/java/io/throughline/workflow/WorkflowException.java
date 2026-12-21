package io.throughline.workflow;

import java.util.UUID;

/**
 * 工作流领域异常基类。
 */
public abstract class WorkflowException extends RuntimeException {

    private final UUID workflowId;

    protected WorkflowException(UUID workflowId, String message) {
        super(message);
        this.workflowId = workflowId;
    }

    public UUID workflowId() {
        return workflowId;
    }
}