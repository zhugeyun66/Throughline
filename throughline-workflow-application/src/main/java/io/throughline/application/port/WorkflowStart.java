package io.throughline.application.port;

import io.throughline.application.context.ProjectBrief;
import io.throughline.workflow.ActorRole;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 创建工作流并提交原始需求。
 *
 * @param projectId       项目标识
 * @param templateVersion 项目当前的模板版本，创建时快照
 * @param actor           创建角色
 * @param idempotencyKey  幂等键
 * @param now             创建时间
 * @param brief           原始需求
 * @param outboxTasks     与创建同事务提交的异步任务
 */
public record WorkflowStart(
        String projectId,
        String templateVersion,
        ActorRole actor,
        String idempotencyKey,
        Instant now,
        ProjectBrief brief,
        List<OutboxTaskRequest> outboxTasks) {

    public WorkflowStart {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(templateVersion, "templateVersion");
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(brief, "brief");
        outboxTasks = outboxTasks == null ? List.of() : List.copyOf(outboxTasks);
    }
}
