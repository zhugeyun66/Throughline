package io.throughline.application.command;

import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.StepCommitPort;
import io.throughline.workflow.WorkflowPolicy;
import java.time.Clock;
import java.util.Objects;

/**
 * 用户命令服务的共享依赖。
 *
 * @param state   只读状态端口
 * @param commits 原子提交端口
 * @param policy  工作流循环上限策略
 * @param clock   时钟
 */
public record CommandDependencies(
        ProjectStatePort state,
        StepCommitPort commits,
        WorkflowPolicy policy,
        Clock clock) {

    public CommandDependencies {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(commits, "commits");
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(clock, "clock");
    }
}
