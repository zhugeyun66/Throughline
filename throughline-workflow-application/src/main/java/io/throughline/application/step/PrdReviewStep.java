package io.throughline.application.step;

import io.throughline.application.agent.PrdReviewerPort;
import io.throughline.application.context.ContextMaterial;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.contract.PrdReviewResult;
import io.throughline.application.input.PrdReviewInput;
import io.throughline.application.port.ArtifactRevisionDraft;
import io.throughline.application.support.Json;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import io.throughline.artifact.AcceptanceEvaluator;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ArtifactAuthor;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.Decision;
import io.throughline.artifact.PrdCoverage;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.ReviewFinding;
import io.throughline.workflow.AcceptanceReadiness;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowCommand;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * PRD 独立评审与复查步骤（技术方案 §7.6、§7.7、§7.8）。
 *
 * <p>评审在隔离输入包中执行：只读冻结需求、指定模板、PRD 正文、已批准决策与显式携带的上一轮问题。
 * 评审员只写评审报告与问题，不修改 PRD。
 *
 * <p>结论完全由确定性规则决定：是否需要用户决策、验收条件是否满足、是否存在阻塞问题、
 * 自动修订轮次是否用尽；不采信模型自报的“通过”。
 */
final class PrdReviewStep {

    private final StepDependencies deps;
    private final PrdReviewerPort reviewer;

    PrdReviewStep(StepDependencies deps, PrdReviewerPort reviewer) {
        this.deps = Objects.requireNonNull(deps, "deps");
        this.reviewer = Objects.requireNonNull(reviewer, "reviewer");
    }

    void execute(AgentTaskPayload payload) {
        StepContext context = StepContext.require(deps, payload, WorkflowState.PRD_REVIEWING);
        if (context == null) {
            return;
        }
        ContextMaterial material = context.material();
        if (material.template() == null) {
            context.failWorkflow("TEMPLATE_NOT_FOUND", "缺少工作流快照版本的模板包：" + context.instance().templateVersion());
            return;
        }
        RequirementBaseline baseline = material.boundBaseline().orElse(null);
        ArtifactRevision prd = material.latestPrd();
        if (baseline == null || prd == null) {
            context.failWorkflow("REVIEW_INPUT_MISSING", "评审缺少冻结需求基线或 PRD 修订");
            return;
        }

        int round = context.instance().autoRevisionRounds() + 1;
        PrdReviewInput input = deps.assembler().assembleReview(material, round);
        ArtifactVersion prdVersion = prd.version();
        Map<String, String> inputVersions = inputVersions(context, baseline, prdVersion);

        AtomicReference<PrdReviewMapper.Mapped> mapped = new AtomicReference<>();
        var task = context.agentTask(AgentRun.Role.PRD_REVIEWER, inputVersions);
        StepOutcome<PrdReviewResult> outcome = deps.executor().execute(
                task,
                ContractRef.PRD_REVIEW,
                PrdReviewResult.class,
                attempt -> reviewer.review(attempt, input),
                result -> {
                    PrdReviewMapper.Mapped value = PrdReviewMapper.map(
                            result, material.openFindings(), prdVersion, baseline, context.now());
                    mapped.set(value);
                    return value.violations();
                });
        if (!outcome.succeeded()) {
            context.abort(AgentRun.Role.PRD_REVIEWER, inputVersions, "第 " + round + " 轮评审", outcome);
            return;
        }

        PrdReviewResult result = outcome.value();
        PrdReviewMapper.Mapped value = mapped.get();
        PrdCoverage coverage = deps.state().coverage(context.projectId(), prdVersion)
                .orElseGet(() -> PrdCoverage.empty(prdVersion));
        AcceptanceReadiness readiness = AcceptanceEvaluator.evaluate(
                baseline, coverage, value.openAfter(), deps.state().decisions(context.projectId()));
        boolean blocking = value.openAfter().stream().anyMatch(finding ->
                finding.severity() == ReviewFinding.Severity.BLOCKER
                        || finding.severity() == ReviewFinding.Severity.MAJOR);

        AgentRun run = context.succeededRun(
                AgentRun.Role.PRD_REVIEWER,
                inputVersions,
                "第 " + round + " 轮评审",
                "未关闭问题 " + value.openAfter().size() + " 个",
                outcome);

        var commit = context.commit()
                .artifact(new ArtifactRevisionDraft(
                        context.projectId(),
                        ArtifactType.REVIEW_REPORT,
                        nextReportVersion(context),
                        Json.toJson(result),
                        inputVersions,
                        ArtifactAuthor.PRD_REVIEWER_AGENT,
                        "第 " + round + " 轮评审",
                        context.now()))
                .agentRun(run);
        value.findings().forEach(commit::finding);

        PrdReviewResult.DecisionRequest request = result.userDecisionRequest();
        if (request != null) {
            commit.command(context.system(WorkflowCommandType.REVIEW_RAISED_DECISION))
                    .decision(escalation(context, request.summary(), request.rationale(),
                            Set.copyOf(request.relatedRequirementIds())));
        } else if (readiness.isReady()) {
            commit.command(new WorkflowCommand.ReviewAccepted(
                    ActorRole.SYSTEM, context.instance().version(), context.commandKey(), context.now(), null, readiness));
        } else if (blocking && context.instance().autoRevisionRounds() < deps.policy().maxAutoRevisionRounds()) {
            commit.command(context.system(WorkflowCommandType.REVIEW_FOUND_DEFECTS))
                    .outboxTask(AgentTaskPayload.of(
                                    AgentTaskType.PRD_REVISION,
                                    context.instance().id(),
                                    context.projectId(),
                                    "prd-revision",
                                    context.taskKey("revision"))
                            .toOutboxRequest(context.now()));
        } else {
            String summary = blocking ? "自动修订已达上限，剩余问题需要人工决策" : "验收条件未满足，需要人工决策";
            commit.command(context.system(WorkflowCommandType.REVIEW_RAISED_DECISION))
                    .decision(escalation(
                            context,
                            summary,
                            String.join("；", readiness.blockingReasons()),
                            relatedRequirementIds(value.openAfter())));
        }
        deps.commits().commit(commit.build(), deps.policy());
    }

    private Decision escalation(StepContext context, String summary, String rationale, Set<String> relatedIds) {
        return Decision.pending(
                "DEC-REV-" + context.instance().id() + "-" + context.instance().version(),
                Decision.Type.DISPUTE_RULING,
                summary,
                rationale,
                relatedIds,
                null,
                context.now());
    }

    private static Set<String> relatedRequirementIds(List<ReviewFinding> findings) {
        return findings.stream()
                .flatMap(finding -> finding.relatedRequirementIds().stream())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private ArtifactVersion nextReportVersion(StepContext context) {
        return deps.state().latestRevision(context.projectId(), ArtifactType.REVIEW_REPORT)
                .map(revision -> revision.version().nextMinor())
                .orElseGet(() -> ArtifactVersion.of(ArtifactType.REVIEW_REPORT, 1, 0));
    }

    private static Map<String, String> inputVersions(
            StepContext context, RequirementBaseline baseline, ArtifactVersion prdVersion) {
        Map<String, String> versions = new LinkedHashMap<>();
        versions.put("requirementBaseline", baseline.version().toString());
        versions.put("template", context.instance().templateVersion());
        versions.put("prd", prdVersion.toString());
        return Map.copyOf(versions);
    }
}
