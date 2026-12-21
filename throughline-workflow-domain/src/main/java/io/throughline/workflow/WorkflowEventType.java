package io.throughline.workflow;

/**
 * 工作流领域事件类型。事件只追加，不修改。
 */
public enum WorkflowEventType {

    /** 工作流创建。 */
    WORKFLOW_STARTED,

    /** 一次状态迁移。 */
    STATE_TRANSITIONED
}