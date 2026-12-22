package io.throughline.application.step;

import io.throughline.application.agent.RequirementAnalystPort;
import io.throughline.application.context.ContextMaterial;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.contract.RequirementAnalysisResult;
import io.throughline.application.input.RequirementAnalysisInput;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowState;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 需求分析步骤（技术方案 §7.1）。
 *
 * <p>分析师产出候选需求清单与澄清问题：有问题时进入等待用户澄清，没有问题且满足冻结前置条件时提出基线候选。
 * 分析师不能代替用户冻结基线。
 */
final class RequirementAnalysisStep {

    private static final String TASK_DESCRIPTION = "梳理需求、识别缺口并提出当前最重要的一组澄清问题";

    private final StepDependencies deps;
    private final RequirementAnalystPort analyst;

    RequirementAnalysisStep(StepDependencies deps, RequirementAnalystPort analyst) {
        this.deps = Objects.requireNonNull(deps, "deps");
        this.analyst = Objects.requireNonNull(analyst, "analyst");
    }

    void execute(AgentTaskPayload payload) {
        StepContext context = StepContext.require(deps, payload, WorkflowState.REQUIREMENT_CLARIFYING);
        if (context == null) {
            return;
        }
        ContextMaterial material = context.material();
        RequirementAnalysisInput input = deps.assembler().assembleRequirementAnalysis(material, TASK_DESCRIPTION);
        ArtifactVersion version = nextBaselineVersion(material);
        Map<String, String> inputVersions = material.latestBaseline()
                .map(baseline -> Map.of("requirementBaseline", baseline.version().toString()))
                .orElse(Map.of());

        AtomicReference<RequirementAnalysisMapper.Mapped> mapped = new AtomicReference<>();
        var task = context.agentTask(AgentRun.Role.REQUIREMENT_ANALYST, inputVersions);
        StepOutcome<RequirementAnalysisResult> outcome = deps.executor().execute(
                task,
                ContractRef.REQUIREMENT_ANALYSIS,
                RequirementAnalysisResult.class,
                attempt -> analyst.analyze(attempt, input),
                result -> {
                    RequirementAnalysisMapper.Mapped value =
                            RequirementAnalysisMapper.map(result, version, context.now());
                    mapped.set(value);
                    return value.violations();
                });
        if (!outcome.succeeded()) {
            context.abort(AgentRun.Role.REQUIREMENT_ANALYST, inputVersions, TASK_DESCRIPTION, outcome);
            return;
        }

        RequirementAnalysisMapper.Mapped value = mapped.get();
        boolean askUser = !value.exchanges().isEmpty();
        AgentRun run = context.succeededRun(
                AgentRun.Role.REQUIREMENT_ANALYST,
                inputVersions,
                TASK_DESCRIPTION,
                "条目 " + value.baseline().items().size() + " 条，澄清问题 " + value.exchanges().size() + " 个",
                outcome);

        var commit = context.commit()
                .command(context.system(askUser
                        ? WorkflowCommandType.REQUEST_CLARIFICATION
                        : WorkflowCommandType.PROPOSE_BASELINE))
                .baseline(value.baseline())
                .agentRun(run);
        value.exchanges().forEach(commit::exchange);
        deps.commits().commit(commit.build(), deps.policy());
    }

    private static ArtifactVersion nextBaselineVersion(ContextMaterial material) {
        return material.latestBaseline()
                .map(baseline -> baseline.version().nextMinor())
                .orElseGet(() -> ArtifactVersion.of(ArtifactType.REQUIREMENT_BASELINE, 1, 0));
    }
}
