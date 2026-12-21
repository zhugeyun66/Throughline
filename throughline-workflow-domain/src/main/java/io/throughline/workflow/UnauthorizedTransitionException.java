package io.throughline.workflow;

import java.util.Set;
import java.util.UUID;

/**
 * 角色无权触发该迁移。
 */
public final class UnauthorizedTransitionException extends WorkflowException {

    private final ActorRole actor;
    private final Set<ActorRole> allowedRoles;

    public UnauthorizedTransitionException(
            UUID workflowId,
            WorkflowState state,
            WorkflowCommandType command,
            ActorRole actor,
            Set<ActorRole> allowedRoles) {
        super(workflowId, "角色 " + actor + " 无权在状态 " + state + " 执行命令 " + command + "，允许角色：" + allowedRoles);
        this.actor = actor;
        this.allowedRoles = Set.copyOf(allowedRoles);
    }

    public ActorRole actor() {
        return actor;
    }

    public Set<ActorRole> allowedRoles() {
        return allowedRoles;
    }
}