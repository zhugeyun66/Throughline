package io.throughline.application.command;

import io.throughline.application.export.ExportDocuments;
import io.throughline.application.port.StepCommit;
import io.throughline.application.security.Actor;
import io.throughline.application.security.AuditEntry;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowCommand;
import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowState;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 导出命令用例：确认验收后导出 Markdown PRD（技术方案 §7.8、§15）。
 *
 * <p>导出是高权限动作，只能由产品决策人触发，并写入审计记录。提交迁移前先用确定性导出器渲染
 * 干净的 PRD Markdown；渲染失败时任务抛错、事务不提交，状态保持 {@code ACCEPTANCE_READY}。
 */
public final class ExportCommandService {

    private static final String ACTION_EXPORT = "EXPORT_PRD";

    private final CommandDependencies deps;

    public ExportCommandService(CommandDependencies deps) {
        this.deps = Objects.requireNonNull(deps, "deps");
    }

    /** 记录导出，返回导出的 PRD 版本。 */
    public String export(UUID workflowId, Actor actor, long expectedVersion, String idempotencyKey, Instant now) {
        WorkflowInstance instance = deps.state().workflow(workflowId)
                .orElseThrow(() -> new IllegalArgumentException("工作流不存在：" + workflowId));
        boolean replay = idempotencyKey.equals(instance.lastIdempotencyKey());
        if (!replay && instance.state() != WorkflowState.ACCEPTANCE_READY) {
            throw new IllegalStateException("只有满足验收条件后才能导出，当前状态：" + instance.state());
        }
        ArtifactRevision prd = deps.state().latestRevision(instance.projectId(), ArtifactType.PRD)
                .orElseThrow(() -> new IllegalStateException("没有可导出的 PRD 修订"));
        String prdVersion = prd.version().toString();
        if (replay) {
            // 幂等重放：导出已记录，不重复推进，也不重复审计。
            return instance.exportedPrdVersion() == null ? prdVersion : instance.exportedPrdVersion();
        }
        deps.permissions().requireRole(
                instance.projectId(), actor.actorId(), ActorRole.PRODUCT_DECISION_MAKER);
        // 先在事务外完成渲染校验：导出文件必须干净且带可追溯版本信息，渲染失败不得推进状态。
        ExportDocuments.renderPrd(instance, prd, now);
        deps.commits().commit(
                StepCommit.builder(workflowId, instance.projectId())
                        .command(new WorkflowCommand.ExportPrd(
                                actor.role(), expectedVersion, idempotencyKey, now, null, prdVersion))
                        .build(),
                deps.policy());
        deps.audit().record(new AuditEntry(
                instance.projectId(),
                workflowId,
                ACTION_EXPORT,
                actor.actorId(),
                actor.role(),
                prdVersion,
                idempotencyKey,
                now));
        return prdVersion;
    }
}
