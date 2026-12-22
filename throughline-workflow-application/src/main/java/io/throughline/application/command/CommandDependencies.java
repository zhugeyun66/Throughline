package io.throughline.application.command;

import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.StepCommitPort;
import io.throughline.application.security.AuditRecorder;
import io.throughline.application.security.ProjectPermissionChecker;
import io.throughline.workflow.WorkflowPolicy;
import java.time.Clock;
import java.util.Objects;

/**
 * 用户命令用例的共享依赖。
 *
 * @param state       只读状态端口
 * @param commits     原子提交端口
 * @param policy      工作流循环上限策略
 * @param clock       时钟
 * @param permissions 项目权限端口
 * @param audit       高权限动作审计端口
 */
public record CommandDependencies(
        ProjectStatePort state,
        StepCommitPort commits,
        WorkflowPolicy policy,
        Clock clock,
        ProjectPermissionChecker permissions,
        AuditRecorder audit) {

    public CommandDependencies {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(commits, "commits");
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(clock, "clock");
        Objects.requireNonNull(permissions, "permissions");
        Objects.requireNonNull(audit, "audit");
    }
}
