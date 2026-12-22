package io.throughline.application.command;

import io.throughline.application.context.ClarificationExchange;
import io.throughline.application.context.ProjectBrief;
import io.throughline.application.port.StepCommit;
import io.throughline.application.port.WorkflowStart;
import io.throughline.application.security.Actor;
import io.throughline.application.security.AuditEntry;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.FreezeReadiness;
import io.throughline.workflow.WorkflowCommand;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowEvent;
import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowState;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 需求阶段的用户命令用例：创建工作流、回答澄清问题、要求继续修改、确认冻结需求基线
 * （技术方案 §7.1、§7.2、§14.1）。
 *
 * <p>所有写操作校验项目权限与期望版本：版本过期由领域乐观锁拒绝，权限不足在改变状态之前拒绝。
 * 冻结是高权限动作，除领域门禁外还必须留审计记录。
 */
public final class RequirementCommandService {

    private static final String ACTION_CONFIRM_BASELINE = "CONFIRM_BASELINE";

    private final CommandDependencies deps;

    public RequirementCommandService(CommandDependencies deps) {
        this.deps = Objects.requireNonNull(deps, "deps");
    }

    /**
     * 创建工作流、提交原始需求并排入首轮需求分析。
     *
     * @return 工作流标识
     */
    public UUID startWorkflow(
            String projectId,
            String templateVersion,
            String rawRequirement,
            Actor actor,
            String idempotencyKey,
            Instant now) {
        Objects.requireNonNull(actor, "actor");
        deps.permissions().requireRole(projectId, actor.actorId(),
                ActorRole.PROJECT_MEMBER, ActorRole.PRODUCT_DECISION_MAKER);
        ProjectBrief brief = new ProjectBrief(projectId, rawRequirement, now);
        List<WorkflowEvent> events = deps.commits().start(new WorkflowStart(
                projectId, templateVersion, actor.role(), idempotencyKey, now, brief, List.of()));
        UUID workflowId = events.get(0).workflowId();
        deps.commits().commit(
                StepCommit.builder(workflowId, projectId)
                        .outboxTask(AgentTaskPayload.of(
                                        AgentTaskType.REQUIREMENT_ANALYSIS,
                                        workflowId,
                                        projectId,
                                        "requirement-analysis",
                                        idempotencyKey + "-analysis")
                                .toOutboxRequest(now))
                        .build(),
                deps.policy());
        return workflowId;
    }

    /** 用户回答澄清问题，回到需求澄清并触发下一轮分析。 */
    public void submitClarificationAnswers(
            UUID workflowId,
            Map<String, String> answersByExchangeId,
            Actor actor,
            long expectedVersion,
            String idempotencyKey,
            Instant now) {
        WorkflowInstance instance = require(workflowId, WorkflowState.WAITING_USER_CLARIFICATION, idempotencyKey);
        if (instance == null) {
            return;
        }
        deps.permissions().requireRole(instance.projectId(), actor.actorId(),
                ActorRole.PROJECT_MEMBER, ActorRole.PRODUCT_DECISION_MAKER);
        List<ClarificationExchange> exchanges = deps.state().clarificationExchanges(instance.projectId());
        List<ClarificationExchange> answered = new ArrayList<>();
        for (ClarificationExchange exchange : exchanges) {
            String answer = answersByExchangeId.get(exchange.exchangeId());
            if (answer != null && !answer.isBlank()) {
                answered.add(exchange.answer(answer, actor.actorId(), now));
            }
        }
        if (answered.isEmpty()) {
            throw new IllegalArgumentException("至少需要回答一个澄清问题");
        }
        StepCommit.Builder commit = StepCommit.builder(workflowId, instance.projectId())
                .command(WorkflowCommand.plain(
                        WorkflowCommandType.SUBMIT_CLARIFICATION_ANSWERS,
                        actor.role(),
                        expectedVersion,
                        idempotencyKey,
                        now,
                        null))
                .outboxTask(AgentTaskPayload.of(
                                AgentTaskType.REQUIREMENT_ANALYSIS,
                                workflowId,
                                instance.projectId(),
                                "requirement-analysis",
                                idempotencyKey + "-analysis")
                        .toOutboxRequest(now));
        answered.forEach(commit::exchange);
        deps.commits().commit(commit.build(), deps.policy());
    }

    /** 用户要求继续修改需求基线。 */
    public void requestBaselineRevision(
            UUID workflowId, Actor actor, long expectedVersion, String idempotencyKey, Instant now) {
        WorkflowInstance instance = require(workflowId, WorkflowState.WAITING_BASELINE_CONFIRM, idempotencyKey);
        if (instance == null) {
            return;
        }
        deps.permissions().requireRole(instance.projectId(), actor.actorId(),
                ActorRole.PROJECT_MEMBER, ActorRole.PRODUCT_DECISION_MAKER);
        deps.commits().commit(
                StepCommit.builder(workflowId, instance.projectId())
                        .command(WorkflowCommand.plain(
                                WorkflowCommandType.REQUEST_BASELINE_REVISION,
                                actor.role(),
                                expectedVersion,
                                idempotencyKey,
                                now,
                                null))
                        .outboxTask(AgentTaskPayload.of(
                                        AgentTaskType.REQUIREMENT_ANALYSIS,
                                        workflowId,
                                        instance.projectId(),
                                        "requirement-analysis",
                                        idempotencyKey + "-analysis")
                                .toOutboxRequest(now))
                        .build(),
                deps.policy());
    }

    /**
     * 确认冻结需求基线（高权限动作）。
     *
     * <p>冻结前置条件不满足时命令被门禁拒绝，整体回滚；冻结成功后旧的绑定基线标记为已被取代。
     */
    public void confirmBaseline(
            UUID workflowId, Actor actor, long expectedVersion, String idempotencyKey, Instant now) {
        WorkflowInstance instance = require(workflowId, WorkflowState.WAITING_BASELINE_CONFIRM, idempotencyKey);
        if (instance == null) {
            return;
        }
        deps.permissions().requireRole(
                instance.projectId(), actor.actorId(), ActorRole.PRODUCT_DECISION_MAKER);
        List<RequirementBaseline> baselines = deps.state().baselines(instance.projectId());
        RequirementBaseline candidate = baselines.isEmpty() ? null : baselines.get(baselines.size() - 1);
        if (candidate == null || candidate.status() != RequirementBaseline.Status.CANDIDATE) {
            throw new IllegalStateException("没有可冻结的候选需求基线");
        }

        FreezeReadiness readiness = candidate.freezeReadiness();
        StepCommit.Builder commit = StepCommit.builder(workflowId, instance.projectId())
                .command(new WorkflowCommand.ConfirmBaseline(
                        actor.role(),
                        expectedVersion,
                        idempotencyKey,
                        now,
                        null,
                        candidate.version().toString(),
                        readiness))
                .outboxTask(AgentTaskPayload.of(
                                AgentTaskType.PRD_DRAFTING,
                                workflowId,
                                instance.projectId(),
                                "prd-drafting",
                                idempotencyKey + "-drafting")
                        .toOutboxRequest(now));
        if (readiness.isReady()) {
            commit.baseline(candidate.freeze());
            supersedeBoundBaseline(instance, baselines, candidate).ifPresent(commit::baseline);
        }
        deps.commits().commit(commit.build(), deps.policy());
        deps.audit().record(new AuditEntry(
                instance.projectId(),
                workflowId,
                ACTION_CONFIRM_BASELINE,
                actor.actorId(),
                actor.role(),
                candidate.version().toString(),
                idempotencyKey,
                now));
    }

    private java.util.Optional<RequirementBaseline> supersedeBoundBaseline(
            WorkflowInstance instance, List<RequirementBaseline> baselines, RequirementBaseline candidate) {
        if (instance.boundBaselineVersion() == null
                || instance.boundBaselineVersion().equals(candidate.version().toString())) {
            return java.util.Optional.empty();
        }
        return baselines.stream()
                .filter(baseline -> baseline.version().toString().equals(instance.boundBaselineVersion()))
                .findFirst()
                .map(RequirementBaseline::superseded);
    }

    private WorkflowInstance require(UUID workflowId, WorkflowState expected, String idempotencyKey) {
        WorkflowInstance instance = deps.state().workflow(workflowId)
                .orElseThrow(() -> new IllegalArgumentException("工作流不存在：" + workflowId));
        if (idempotencyKey != null && idempotencyKey.equals(instance.lastIdempotencyKey())) {
            // 幂等重放：同一命令已生效，不重复推进，也不重复审计。
            return null;
        }
        if (instance.state() != expected) {
            throw new IllegalStateException("命令要求状态 " + expected + "，当前状态：" + instance.state());
        }
        return instance;
    }
}
