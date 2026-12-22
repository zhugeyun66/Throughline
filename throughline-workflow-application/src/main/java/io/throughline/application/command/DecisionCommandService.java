package io.throughline.application.command;

import io.throughline.application.port.StepCommit;
import io.throughline.application.security.Actor;
import io.throughline.application.security.AuditEntry;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowCommand;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowState;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 用户决策命令用例：对需求、范围、争议或风险作出明确决定（技术方案 §5.1、§7.7、§15）。
 *
 * <p>基线变更、范围新增与风险接受属于高权限动作，只能由产品决策人决定（领域对象与权限端口双重强制），
 * 并写入审计记录。决策后：涉及基线或范围的进入需求澄清，由需求分析师形成基线变更；其余进入 PRD 修订。
 */
public final class DecisionCommandService {

    private static final String ACTION_DECIDE = "DECIDE";

    private final CommandDependencies deps;

    public DecisionCommandService(CommandDependencies deps) {
        this.deps = Objects.requireNonNull(deps, "deps");
    }

    /** 批准或拒绝一个待决策事项。 */
    public void decide(
            UUID workflowId,
            String decisionId,
            boolean approve,
            Actor actor,
            long expectedVersion,
            String idempotencyKey,
            Instant now) {
        WorkflowInstance instance = deps.state().workflow(workflowId)
                .orElseThrow(() -> new IllegalArgumentException("工作流不存在：" + workflowId));
        if (idempotencyKey.equals(instance.lastIdempotencyKey())) {
            // 幂等重放：同一命令已生效，不重复推进，也不重复审计。
            return;
        }
        if (instance.state() != WorkflowState.WAITING_USER_DECISION) {
            throw new IllegalStateException("当前没有等待用户决策的事项，状态：" + instance.state());
        }
        String projectId = instance.projectId();
        deps.permissions().requireRole(projectId, actor.actorId(), ActorRole.PRODUCT_DECISION_MAKER);
        Decision decision = deps.state().decisions(projectId).stream()
                .filter(candidate -> candidate.decisionId().equals(decisionId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("决策不存在：" + decisionId));
        Decision decided = approve
                ? decision.approve(actor.role(), actor.actorId(), now)
                : decision.reject(actor.role(), actor.actorId(), now);

        boolean noPrdYet = deps.state().latestRevision(projectId, ArtifactType.PRD).isEmpty();
        boolean modifyBaseline = decision.type() == Decision.Type.BASELINE_CHANGE
                || decision.type() == Decision.Type.SCOPE_ADDITION
                // 还没有 PRD 时无法进入修订，只能回到需求澄清，由需求分析师形成基线变更后重新冻结。
                || (decision.type() == Decision.Type.EXPERT_ADVICE && noPrdYet);
        StepCommit.Builder commit = StepCommit.builder(workflowId, projectId)
                .decision(decided)
                .command(WorkflowCommand.plain(
                        modifyBaseline
                                ? WorkflowCommandType.DECIDE_MODIFY_BASELINE
                                : WorkflowCommandType.DECIDE_ACCEPT_SUGGESTION,
                        actor.role(),
                        expectedVersion,
                        idempotencyKey,
                        now,
                        null))
                .outboxTask(modifyBaseline
                        ? AgentTaskPayload.of(
                                        AgentTaskType.REQUIREMENT_ANALYSIS,
                                        workflowId,
                                        projectId,
                                        "requirement-analysis",
                                        idempotencyKey + "-analysis")
                                .toOutboxRequest(now)
                        : AgentTaskPayload.of(
                                        AgentTaskType.PRD_REVISION,
                                        workflowId,
                                        projectId,
                                        "prd-revision",
                                        idempotencyKey + "-revision")
                                .toOutboxRequest(now));

        if (approve && decision.type() == Decision.Type.EXPERT_ADVICE && decision.relatedConsultationId() != null) {
            ExpertConsultation consultation = deps.state().consultations(projectId).stream()
                    .filter(candidate -> candidate.consultationId().equals(decision.relatedConsultationId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("决策关联的咨询不存在：" + decision.relatedConsultationId()));
            commit.consultation(consultation.adoptWithDecision(decided, "用户已批准专家意见", now));
        }
        deps.commits().commit(commit.build(), deps.policy());
        deps.audit().record(new AuditEntry(
                projectId,
                workflowId,
                ACTION_DECIDE,
                actor.actorId(),
                actor.role(),
                decisionId,
                idempotencyKey,
                now));
    }

    /** 当前待决策事项。 */
    public List<Decision> pendingDecisions(UUID workflowId) {
        WorkflowInstance instance = deps.state().workflow(workflowId)
                .orElseThrow(() -> new IllegalArgumentException("工作流不存在：" + workflowId));
        return deps.state().decisions(instance.projectId()).stream()
                .filter(decision -> decision.status() == Decision.Status.PENDING)
                .toList();
    }
}
