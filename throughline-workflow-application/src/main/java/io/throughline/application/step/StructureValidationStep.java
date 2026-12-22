package io.throughline.application.step;

import io.throughline.application.context.ContextMaterial;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.RequirementItem;
import io.throughline.artifact.TemplateVersion;
import io.throughline.template.StructureIssue;
import io.throughline.template.StructureReport;
import io.throughline.template.StructureValidator;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowState;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 模板结构检查步骤（技术方案 §7.5）。
 *
 * <p>结构检查是确定性程序检查，不调用任何模型；通过后才交由独立评审。
 * 结构返工次数用尽时不静默通过，也不由系统继续返工，而是进入技术失败等待人工处理。
 */
final class StructureValidationStep {

    private static final String REVISION_PHASE = "REVISION";

    private final StepDependencies deps;
    private final StructureValidator validator = new StructureValidator();

    StructureValidationStep(StepDependencies deps) {
        this.deps = deps;
    }

    void execute(AgentTaskPayload payload) {
        StepContext context = StepContext.require(deps, payload, WorkflowState.TEMPLATE_VALIDATING);
        if (context == null) {
            return;
        }
        ContextMaterial material = context.material();
        TemplateVersion template = material.template();
        if (template == null) {
            context.failWorkflow("TEMPLATE_NOT_FOUND", "缺少工作流快照版本的模板包：" + context.instance().templateVersion());
            return;
        }
        RequirementBaseline baseline = material.boundBaseline().orElse(null);
        ArtifactRevision prd = material.latestPrd();
        if (baseline == null || prd == null) {
            context.failWorkflow("VALIDATION_INPUT_MISSING", "结构检查缺少冻结需求基线或 PRD 修订");
            return;
        }

        Set<String> requirementIds = baseline.items().stream()
                .map(RequirementItem::itemId)
                .collect(Collectors.toSet());
        StructureReport report = validator.validate(
                template, context.instance().templateVersion(), prd.content(), requirementIds);

        if (report.passed()) {
            deps.commits().commit(
                    context.commit()
                            .command(context.system(WorkflowCommandType.STRUCTURE_VALIDATION_PASSED))
                            .outboxTask(AgentTaskPayload.of(
                                            AgentTaskType.PRD_REVIEW,
                                            context.instance().id(),
                                            context.projectId(),
                                            "prd-review",
                                            context.taskKey("review"))
                                    .toOutboxRequest(context.now()))
                            .build(),
                    deps.policy());
            return;
        }

        boolean draftPhase = !REVISION_PHASE.equals(payload.phase());
        int used = draftPhase ? context.instance().draftFixAttempts() : context.instance().revisionFixAttempts();
        int max = draftPhase ? deps.policy().maxDraftFixAttempts() : deps.policy().maxRevisionFixAttempts();
        if (used >= max) {
            context.failWorkflow(
                    "STRUCTURE_FIX_LIMIT_REACHED",
                    "结构返工已达上限 " + max + " 次，剩余问题需要人工处理：" + describe(report));
            return;
        }

        List<String> issues = report.issues().stream()
                .map(issue -> issue.code() + "：" + issue.message())
                .toList();
        deps.commits().commit(
                context.commit()
                        .command(context.system(draftPhase
                                ? WorkflowCommandType.RETURN_DRAFT_FOR_STRUCTURE_FIX
                                : WorkflowCommandType.RETURN_REVISION_FOR_STRUCTURE_FIX))
                        .outboxTask(AgentTaskPayload.of(
                                        draftPhase ? AgentTaskType.PRD_DRAFTING : AgentTaskType.PRD_REVISION,
                                        context.instance().id(),
                                        context.projectId(),
                                        draftPhase ? "prd-drafting" : "prd-revision",
                                        context.taskKey("fix"))
                                .withContext(draftPhase ? "DRAFT" : REVISION_PHASE, null, null, issues)
                                .toOutboxRequest(context.now()))
                        .build(),
                deps.policy());
    }

    private static String describe(StructureReport report) {
        return report.errors().stream().map(StructureIssue::message).collect(Collectors.joining("；"));
    }
}
