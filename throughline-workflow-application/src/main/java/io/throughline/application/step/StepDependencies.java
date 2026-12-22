package io.throughline.application.step;

import io.throughline.application.context.ContextAssembler;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.StepCommitPort;
import io.throughline.application.port.TemplateCatalog;
import io.throughline.workflow.WorkflowPolicy;
import java.time.Clock;
import java.util.Objects;

/**
 * 步骤处理器的共享依赖。
 *
 * @param state     只读状态端口
 * @param commits   原子提交端口
 * @param templates 模板目录
 * @param assembler 上下文组装器
 * @param executor  Agent 步骤执行器
 * @param policy    工作流循环上限策略
 * @param clock     时钟
 */
public record StepDependencies(
        ProjectStatePort state,
        StepCommitPort commits,
        TemplateCatalog templates,
        ContextAssembler assembler,
        AgentStepExecutor executor,
        WorkflowPolicy policy,
        Clock clock) {

    public StepDependencies {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(commits, "commits");
        Objects.requireNonNull(templates, "templates");
        Objects.requireNonNull(assembler, "assembler");
        Objects.requireNonNull(executor, "executor");
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(clock, "clock");
    }
}
