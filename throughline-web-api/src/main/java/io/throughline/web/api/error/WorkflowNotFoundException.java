package io.throughline.web.api.error;

import java.util.UUID;

/**
 * 工作流不存在。
 */
public final class WorkflowNotFoundException extends RuntimeException {

    public WorkflowNotFoundException(UUID workflowId) {
        super("工作流不存在：" + workflowId);
    }
}
