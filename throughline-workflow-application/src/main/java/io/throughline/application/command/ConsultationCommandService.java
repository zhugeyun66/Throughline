package io.throughline.application.command;

import io.throughline.application.port.StepCommit;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.ConsultationTrigger;
import io.throughline.workflow.WorkflowCommand;
import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowState;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 专家咨询的用户命令：编写过程中按需发起咨询（技术方案 §7.4）。
 *
 * <p>按需咨询只能由人工发起，并受项目级次数上限约束；自动咨询由工作流服务在步骤内发起。
 */
public final class ConsultationCommandService {

    private final CommandDependencies deps;

    public ConsultationCommandService(CommandDependencies deps) {
        this.deps = Objects.requireNonNull(deps, "deps");
    }

    /** 人工按需发起一次专家咨询。 */
    public void requestOnDemandConsultation(
            UUID workflowId,
            String topic,
            String question,
            ActorRole actor,
            String idempotencyKey,
            Instant now) {
        WorkflowInstance instance = deps.state().workflow(workflowId)
                .orElseThrow(() -> new IllegalArgumentException("工作流不存在：" + workflowId));
        if (instance.state() != WorkflowState.PRD_DRAFTING) {
            throw new IllegalStateException("按需咨询只能在 PRD 编写中发起，当前状态：" + instance.state());
        }
        deps.commits().commit(
                StepCommit.builder(workflowId, instance.projectId())
                        .command(new WorkflowCommand.RequestExpertConsultation(
                                actor, instance.version(), idempotencyKey, now, null,
                                ConsultationTrigger.ON_DEMAND, topic))
                        .outboxTask(AgentTaskPayload.of(
                                        AgentTaskType.EXPERT_CONSULTATION,
                                        workflowId,
                                        instance.projectId(),
                                        "expert-consultation",
                                        idempotencyKey + "-consultation")
                                .withContext(ConsultationTrigger.ON_DEMAND.name(), topic, question, List.of())
                                .toOutboxRequest(now))
                        .build(),
                deps.policy());
    }
}
