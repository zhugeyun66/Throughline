package io.throughline.application.command;

import io.throughline.application.port.StepCommit;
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
 * 导出命令：确认验收后导出 Markdown PRD（技术方案 §7.8）。
 *
 * <p>导出是高权限动作，只能由产品决策人触发。本里程碑只记录导出的 PRD 版本；
 * 干净的 Markdown 导出器与可追溯版本信息在 M9 落地。
 */
public final class ExportCommandService {

    private final CommandDependencies deps;

    public ExportCommandService(CommandDependencies deps) {
        this.deps = Objects.requireNonNull(deps, "deps");
    }

    /** 记录导出，返回导出的 PRD 版本。 */
    public String export(UUID workflowId, ActorRole actor, String idempotencyKey, Instant now) {
        WorkflowInstance instance = deps.state().workflow(workflowId)
                .orElseThrow(() -> new IllegalArgumentException("工作流不存在：" + workflowId));
        if (instance.state() != WorkflowState.ACCEPTANCE_READY) {
            throw new IllegalStateException("只有满足验收条件后才能导出，当前状态：" + instance.state());
        }
        ArtifactRevision prd = deps.state().latestRevision(instance.projectId(), ArtifactType.PRD)
                .orElseThrow(() -> new IllegalStateException("没有可导出的 PRD 修订"));
        String prdVersion = prd.version().toString();
        deps.commits().commit(
                StepCommit.builder(workflowId, instance.projectId())
                        .command(new WorkflowCommand.ExportPrd(
                                actor, instance.version(), idempotencyKey, now, null, prdVersion))
                        .build(),
                deps.policy());
        return prdVersion;
    }
}
