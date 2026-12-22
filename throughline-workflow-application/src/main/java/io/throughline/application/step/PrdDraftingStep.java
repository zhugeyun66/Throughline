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
import io.throughline.workflow.ConsultationTrigger;
import io.throughline.workflow.WorkflowCommand;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * PRD 编写步骤（技术方案 §7.3、§7.4）。
 *
 * <p>流程：起草前会诊（自动）→ 编写初稿 → 提交前自检（自动）→ 提交结构检查。
 * 结构返工时按结构问题重新编写；作者不能自行扩大冻结范围，超出范围的建议只进入待批准区。
 */
final class PrdDraftingStep {

    private final StepDependencies deps;
    private final PrdAuthorPort author;

    PrdDraftingStep(StepDependencies deps, PrdAuthorPort author) {
        this.deps = Objects.requireNonNull(deps, "deps");
        this.author = Objects.requireNonNull(author, "author");
    }

    void execute(AgentTaskPayload payload) {
        StepContext context = StepContext.require(deps, payload, WorkflowState.PRD_DRAFTING);
        if (context == null) {
            return;
        }
        ContextMaterial material = context.material();
        if (material.template() == null) {
            context.failWorkflow("TEMPLATE_NOT_FOUND", "缺少工作流快照版本的模板包：" + context.instance().templateVersion());
            return;
        }
        RequirementBaseline baseline = material.boundBaseline().orElse(null);
        if (baseline == null) {
            context.failWorkflow("BASELINE_NOT_BOUND", "工作流尚未绑定冻结需求基线");
            return;
        }

        boolean fixStructure = !payload.structureIssues().isEmpty();
        boolean draftExists = material.latestPrd() != null;
        boolean autoBudget = context.instance().autoConsultations() < deps.policy().maxAutoConsultations();

        if (!fixStructure && autoBudget && !hasTrigger(material, ConsultationTrigger.PRE_DRAFT)) {
            commitConsultation(context, ConsultationTrigger.PRE_DRAFT, "起草前会诊", "检查产品结构、核心流程和应重点设计的部分");
            return;
        }

        ArtifactVersion version = nextPrdVersion(material);
        PrdDraftMapper.Mapped produced = null;
        AgentRun run = null;
        if (fixStructure || !draftExists) {
            List<ReviewFinding> findings = material.openFindings().stream().map(VersionedFinding::finding).toList();
            PrdAuthoringInput input = deps.assembler().assembleAuthoring(
                    material,
                    draftExists ? AuthoringMode.REVISE : AuthoringMode.DRAFT,
                    findings,
                    payload.structureIssues());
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
                context.abort(AgentRun.Role.PRD_AUTHOR, inputVersions, "编写 PRD", outcome);
                return;
            }
            produced = mapped.get();
            run = context.succeededRun(
                    AgentRun.Role.PRD_AUTHOR, inputVersions, "编写 PRD", "生成 " + version, outcome);
        }

        if (!fixStructure && autoBudget && !hasTrigger(material, ConsultationTrigger.PRE_SUBMIT)) {
            StepCommit.Builder commit = context.commit()
                    .command(consultationCommand(context, ConsultationTrigger.PRE_SUBMIT, "提交前自检"))
                    .outboxTask(consultationTask(context, ConsultationTrigger.PRE_SUBMIT, "提交前自检",
                            "检查流程完整性、规则一致性、异常场景和验收可测试性"));
            addProduced(commit, context, baseline, material, produced, version, run, fixStructure ? "结构返工" : "首次编写");
            deps.commits().commit(commit.build(), deps.policy());
            return;
        }

        StepCommit.Builder commit = context.commit()
                .command(context.system(WorkflowCommandType.SUBMIT_PRD_DRAFT))
                .outboxTask(AgentTaskPayload.of(
                                AgentTaskType.STRUCTURE_VALIDATION,
                                context.instance().id(),
                                context.projectId(),
                                "structure-validation",
                                context.taskKey("validation"))
                        .withContext("DRAFT", null, null, List.of())
                        .toOutboxRequest(context.now()));
        addProduced(commit, context, baseline, material, produced, version, run, fixStructure ? "结构返工" : "首次编写");
        deps.commits().commit(commit.build(), deps.policy());
    }

    private void commitConsultation(StepContext context, ConsultationTrigger trigger, String topic, String question) {
        deps.commits().commit(
                context.commit()
                        .command(consultationCommand(context, trigger, topic))
                        .outboxTask(consultationTask(context, trigger, topic, question))
                        .build(),
                deps.policy());
    }

    private static WorkflowCommand consultationCommand(StepContext context, ConsultationTrigger trigger, String topic) {
        return new WorkflowCommand.RequestExpertConsultation(
                io.throughline.workflow.ActorRole.SYSTEM,
                context.instance().version(),
                context.commandKey(),
                context.now(),
                null,
                trigger,
                topic);
    }

    private static io.throughline.application.port.OutboxTaskRequest consultationTask(
            StepContext context, ConsultationTrigger trigger, String topic, String question) {
        return AgentTaskPayload.of(
                        AgentTaskType.EXPERT_CONSULTATION,
                        context.instance().id(),
                        context.projectId(),
                        "expert-consultation",
                        context.taskKey("consultation"))
                .withContext(trigger.name(), topic, question, List.of())
                .toOutboxRequest(context.now());
    }

    private static void addProduced(
            StepCommit.Builder commit,
            StepContext context,
            RequirementBaseline baseline,
            ContextMaterial material,
            PrdDraftMapper.Mapped produced,
            ArtifactVersion version,
            AgentRun run,
            String changeReason) {
        if (produced != null) {
            commit.artifact(new ArtifactRevisionDraft(
                            context.projectId(),
                            ArtifactType.PRD,
                            version,
                            produced.markdown(),
                            inputVersions(context, baseline, material),
                            ArtifactAuthor.PRD_AUTHOR_AGENT,
                            changeReason,
                            context.now()))
                    .coverage(produced.coverage());
            produced.consultations().forEach(commit::consultation);
            produced.scopeDecisions().forEach(commit::decision);
        }
        if (run != null) {
            commit.agentRun(run);
        }
    }

    private static Map<String, String> inputVersions(
            StepContext context, RequirementBaseline baseline, ContextMaterial material) {
        Map<String, String> versions = new LinkedHashMap<>();
        versions.put("requirementBaseline", baseline.version().toString());
        versions.put("template", context.instance().templateVersion());
        if (material.latestPrd() != null) {
            versions.put("prd", material.latestPrd().version().toString());
        }
        return Map.copyOf(versions);
    }

    private static boolean hasTrigger(ContextMaterial material, ConsultationTrigger trigger) {
        return material.consultations().stream().anyMatch(consultation -> consultation.trigger() == trigger);
    }

    static ArtifactVersion nextPrdVersion(ContextMaterial material) {
        return material.latestPrd() == null
                ? ArtifactVersion.of(ArtifactType.PRD, 1, 0)
                : material.latestPrd().version().nextMinor();
    }
}
