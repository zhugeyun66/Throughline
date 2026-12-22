package io.throughline.application.step;

import io.throughline.application.context.ContextAssembler;
import io.throughline.application.context.ContextMaterial;
import io.throughline.application.context.ContextMaterialLoader;
import io.throughline.application.port.StepCommit;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.artifact.AgentRun;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowCommand;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowState;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 步骤执行上下文：当前工作流实例、任务载荷与确定性幂等键。
 *
 * <p>幂等键由 {@code 工作流 + 步骤键 + 乐观锁版本} 组成：同一任务重复投递时键相同，
 * 状态守卫会先拦截已推进的流程；未推进时重试也会复用同一键，不会产生重复产物。
 */
final class StepContext {

    /** Agent 调用默认超时。 */
    private static final Duration DEFAULT_TIMEOUT = Duration.ofMinutes(10);

    private final StepDependencies deps;
    private final AgentTaskPayload payload;
    private final WorkflowInstance instance;
    private final Instant now;

    private StepContext(StepDependencies deps, AgentTaskPayload payload, WorkflowInstance instance, Instant now) {
        this.deps = deps;
        this.payload = payload;
        this.instance = instance;
        this.now = now;
    }

    /**
     * 校验当前状态是否为步骤期望的来源状态。
     *
     * @return 上下文；状态已经推进时返回 {@code null}，表示本次投递无需再处理（幂等）
     */
    static StepContext require(StepDependencies deps, AgentTaskPayload payload, WorkflowState expected) {
        Objects.requireNonNull(payload, "payload");
        WorkflowInstance instance = deps.state().workflow(payload.workflowId())
                .orElseThrow(() -> new IllegalStateException("工作流不存在：" + payload.workflowId()));
        if (instance.state() != expected) {
            return null;
        }
        return new StepContext(deps, payload, instance, deps.clock().instant());
    }

    /**
     * 加载上下文，不校验来源状态。
     *
     * @return 上下文；工作流已处于终态或失败状态时返回 {@code null}
     */
    static StepContext load(StepDependencies deps, AgentTaskPayload payload) {
        Objects.requireNonNull(payload, "payload");
        WorkflowInstance instance = deps.state().workflow(payload.workflowId()).orElse(null);
        if (instance == null || instance.state().isTerminal() || instance.state().isFailed()) {
            return null;
        }
        return new StepContext(deps, payload, instance, deps.clock().instant());
    }

    StepDependencies deps() {
        return deps;
    }

    AgentTaskPayload payload() {
        return payload;
    }

    WorkflowInstance instance() {
        return instance;
    }

    String projectId() {
        return instance.projectId();
    }

    Instant now() {
        return now;
    }

    /** 命令幂等键。 */
    String commandKey() {
        return "wf-" + instance.id() + "-" + payload.stepKey() + "-v" + instance.version();
    }

    /** 后续任务的幂等键。 */
    String taskKey(String suffix) {
        return commandKey() + "-task-" + suffix;
    }

    /** Agent 运行幂等键。 */
    String runKey() {
        return commandKey() + "-run";
    }

    /** 由工作流服务以 SYSTEM 身份发起的命令。 */
    WorkflowCommand system(WorkflowCommandType type) {
        return WorkflowCommand.plain(type, ActorRole.SYSTEM, instance.version(), commandKey(), now, null);
    }

    /** 构造 Agent 任务描述。 */
    io.throughline.application.agent.AgentTask agentTask(AgentRun.Role role, Map<String, String> inputVersions) {
        return new io.throughline.application.agent.AgentTask(
                payload.stepKey(),
                role,
                ContextAssembler.ROLE_SPEC_VERSION,
                instance.id(),
                instance.projectId(),
                inputVersions,
                DEFAULT_TIMEOUT,
                runKey(),
                1);
    }

    /** 读取上下文组装材料。 */
    ContextMaterial material() {
        return ContextMaterialLoader.load(deps.state(), deps.templates(), instance);
    }

    StepCommit.Builder commit() {
        return StepCommit.builder(instance.id(), instance.projectId());
    }

    /** 记录成功的 Agent 运行。 */
    AgentRun succeededRun(
            AgentRun.Role role,
            Map<String, String> inputVersions,
            String inputSummary,
            String outputSummary,
            StepOutcome<?> outcome) {
        return AgentRun.pending(runId(), role, runKey(), inputVersions, inputSummary, now)
                .start(now)
                .succeed(outputSummary, tokens(outcome, true), tokens(outcome, false), outcome.rawResponse().cost(), now);
    }

    /** 记录失败的 Agent 运行：只落数据，不推进工作流。 */
    AgentRun failedRun(
            AgentRun.Role role, Map<String, String> inputVersions, String inputSummary, StepOutcome<?> outcome) {
        AgentRun running = AgentRun.pending(runId(), role, runKey(), inputVersions, inputSummary, now).start(now);
        if (outcome.status() == StepOutcome.Status.TIMED_OUT) {
            return running.timeout(now);
        }
        return running.fail(
                outcome.errorCode() == null ? "AGENT_STEP_FAILED" : outcome.errorCode(),
                outcome.describe(),
                now);
    }

    /** 提交不可恢复的技术失败（技术方案 §6.1）。 */
    void failWorkflow(String errorCode, String message) {
        deps.commits().commit(
                commit().command(new WorkflowCommand.FailWorkflow(
                                ActorRole.SYSTEM, instance.version(), commandKey(), now, null, errorCode, message))
                        .build(),
                deps.policy());
    }

    /** 把失败的步骤结果落库并抛出可重试异常。 */
    void abort(
            AgentRun.Role role,
            Map<String, String> inputVersions,
            String inputSummary,
            StepOutcome<?> outcome) {
        deps.commits().commit(
                commit().agentRun(failedRun(role, inputVersions, inputSummary, outcome)).build(),
                deps.policy());
        throw new AgentStepFailedException(
                outcome.errorCode() == null ? "AGENT_STEP_FAILED" : outcome.errorCode(),
                outcome.describe(),
                outcome.violations());
    }

    private UUID runId() {
        return UUID.nameUUIDFromBytes(runKey().getBytes(StandardCharsets.UTF_8));
    }

    private static long tokens(StepOutcome<?> outcome, boolean input) {
        if (outcome.rawResponse() == null) {
            return 0;
        }
        return input ? outcome.rawResponse().inputTokens() : outcome.rawResponse().outputTokens();
    }
}
