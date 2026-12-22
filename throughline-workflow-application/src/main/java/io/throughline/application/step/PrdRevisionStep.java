package io.throughline.application.step;

import io.throughline.application.agent.PrdAuthorPort;
import io.throughline.application.context.ContextMaterial;
import io.throughline.application.context.VersionedFinding;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.contract.PrdDraftResult;
import io.throughline.application.input.AuthoringMode;
import io.throughline.application.input.PrdAuthoringInput;
import io.throughline.application.port.ArtifactRevisionDraft;
import io.throughline.application.port.StepCommit;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ArtifactAuthor;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.ReviewFinding;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * PRD 修订步骤（技术方案 §7.7）。
 *
 * <p>作者按评审问题或结构问题修订，产生新的不可变 PRD 版本；被处理的问题标记为已接受修订，
 * 是否关闭由复查确认。修订稿提交后重新进入结构检查。
 */
final class PrdRevisionStep {

    private final StepDependencies deps;
    private final PrdAuthorPort author;

    PrdRevisionStep(StepDependencies deps, PrdAuthorPort author) {
        this.deps = Objects.requireNonNull(deps, "deps");
        this.author = Objects.requireNonNull(author, "author");
    }

    void execute(AgentTaskPayload payload) {
        StepContext context = StepContext.require(deps, payload, WorkflowState.PRD_REVISING);
        if (context == null) {
            return;
        }
        ContextMaterial material = context.material();
        if (material.template() == null) {
            context.failWorkflow("TEMPLATE_NOT_FOUND", "缺少工作流快照版本的模板包：" + context.instance().templateVersion());
            return;
        }
        RequirementBaseline baseline = material.boundBaseline().orElse(null);
        if (baseline == null || material.latestPrd() == null) {
            context.failWorkflow("REVISION_INPUT_MISSING", "修订缺少冻结需求基线或当前 PRD 修订");
            return;
        }

        List<VersionedFinding> openFindings = material.openFindings();
        List<ReviewFinding> findings = openFindings.stream().map(VersionedFinding::finding).toList();
        PrdAuthoringInput input = deps.assembler()
                .assembleAuthoring(material, AuthoringMode.REVISE, findings, payload.structureIssues());
        ArtifactVersion version = PrdDraftingStep.nextPrdVersion(material);
        Map<String, String> inputVersions = inputVersions(context, baseline, material);

        AtomicReference<PrdDraftMapper.Mapped> mapped = new AtomicReference<>();
        var task = context.agentTask(AgentRun.Role.PRD_AUTHOR, inputVersions);
        StepOutcome<PrdDraftResult> outcome = deps.executor().execute(
                task,
                ContractRef.PRD_DRAFT,
                PrdDraftResult.class,
                attempt -> author.draft(attempt, input),
                result -> {
                    PrdDraftMapper.Mapped value = PrdDraftMapper.map(
                            result, material.template(), baseline, material.consultations(), version, context.now());
                    mapped.set(value);
                    return value.violations();
                });
        if (!outcome.succeeded()) {
            context.abort(AgentRun.Role.PRD_AUTHOR, inputVersions, "按评审意见修订 PRD", outcome);
            return;
        }

        PrdDraftMapper.Mapped produced = mapped.get();
        AgentRun run = context.succeededRun(
                AgentRun.Role.PRD_AUTHOR, inputVersions, "按评审意见修订 PRD", "生成 " + version, outcome);

        StepCommit.Builder commit = context.commit()
                .command(context.system(WorkflowCommandType.SUBMIT_REVISION))
                .artifact(new ArtifactRevisionDraft(
                        context.projectId(),
                        ArtifactType.PRD,
                        version,
                        produced.markdown(),
                        inputVersions,
                        ArtifactAuthor.PRD_AUTHOR_AGENT,
                        "按评审意见修订",
                        context.now()))
                .coverage(produced.coverage())
                .agentRun(run)
                .outboxTask(AgentTaskPayload.of(
                                AgentTaskType.STRUCTURE_VALIDATION,
                                context.instance().id(),
                                context.projectId(),
                                "structure-validation",
                                context.taskKey("validation"))
                        .withContext("REVISION", null, null, List.of())
                        .toOutboxRequest(context.now()));
        produced.consultations().forEach(commit::consultation);
        produced.scopeDecisions().forEach(commit::decision);
        openFindings.forEach(versioned ->
                commit.finding(new VersionedFinding(
                        versioned.prdVersion(), versioned.finding().acceptForRevision(context.now()))));
        deps.commits().commit(commit.build(), deps.policy());
    }

    private static Map<String, String> inputVersions(
            StepContext context, RequirementBaseline baseline, ContextMaterial material) {
        Map<String, String> versions = new LinkedHashMap<>();
        versions.put("requirementBaseline", baseline.version().toString());
        versions.put("template", context.instance().templateVersion());
        versions.put("prd", material.latestPrd().version().toString());
        return Map.copyOf(versions);
    }
}
