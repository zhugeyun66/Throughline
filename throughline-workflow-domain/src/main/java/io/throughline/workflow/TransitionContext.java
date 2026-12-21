package io.throughline.workflow;

import java.util.Objects;

/**
 * 一次迁移的上下文：聚合、命令与策略。
 */
public record TransitionContext(WorkflowInstance instance, WorkflowCommand command, WorkflowPolicy policy) {

    public TransitionContext {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(policy, "policy");
    }
}