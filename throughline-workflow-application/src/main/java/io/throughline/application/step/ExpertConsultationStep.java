package io.throughline.application.step;

import io.throughline.application.agent.ProductExpertPort;
import io.throughline.application.context.ContextMaterial;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.contract.ContractViolation;
import io.throughline.application.contract.ExpertConsultationResult;
import io.throughline.application.input.ExpertConsultationInput;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.RequirementItem;
import io.throughline.artifact.TemplateVersion;
import io.throughline.workflow.ConsultationTrigger;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowState;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 产品需求专家咨询步骤（技术方案 §7.4、§11.4）。
 *
 * <p>专家意见是建议而不是事实源：涉及新增功能、规则变化、范围变化或关键假设时，
 * 必须产生用户决策并进入等待用户决策状态，不允许作者自行补全。
 */
final class ExpertConsultationStep {

    private final StepDependencies deps;
    private final ProductExpertPort expert;

    ExpertConsultationStep(StepDependencies deps, ProductExpertPort expert) {
        this.deps = Objects.requireNonNull(deps, "deps");
        this.expert = Objects.requireNonNull(expert, "expert");
    }

    void execute(AgentTaskPayload payload) {
        StepContext context = StepContext.require(deps, payload, WorkflowState.EXPERT_CONSULTING);
        if (context == null) {
            return;
        }
        ConsultationTrigger trigger = ConsultationTrigger.valueOf(payload.phase());
        ContextMaterial material = context.material();
        ExpertConsultationInput input =
                deps.assembler().assembleConsultation(material, trigger, payload.topic(), payload.question());
        Map<String, String> inputVersions = Map.of(
                "requirementBaseline", input.baselineVersion(),
                "template", context.instance().templateVersion());

        var task = context.agentTask(AgentRun.Role.PRODUCT_EXPERT, inputVersions);
        StepOutcome<ExpertConsultationResult> outcome = deps.executor().execute(
                task,
                ContractRef.EXPERT_CONSULTATION,
                ExpertConsultationResult.class,
                attempt -> expert.consult(attempt, input),
                result -> semantics(result, material));
        if (!outcome.succeeded()) {
            context.abort(AgentRun.Role.PRODUCT_EXPERT, inputVersions, payload.topic(), outcome);
            return;
        }

        ExpertConsultationResult result = outcome.value();
        String consultationId = "CONS-" + context.instance().id() + "-" + context.instance().version();
        ExpertConsultation consultation = ExpertConsultation.create(
                consultationId,
                trigger,
                payload.topic(),
                payload.question(),
                result.advice(),
                result.rationale(),
                result.risks(),
                Set.copyOf(result.relatedRequirementIds()),
                Set.copyOf(result.relatedSectionKeys()),
                result.introducesNewDecision(),
                context.now());
        AgentRun run = context.succeededRun(
                AgentRun.Role.PRODUCT_EXPERT,
                inputVersions,
                payload.topic(),
                result.introducesNewDecision() ? "专家意见引出用户决策" : "专家意见已记录",
                outcome);

        var commit = context.commit().agentRun(run);
        if (result.introducesNewDecision()) {
            consultation = consultation.needsUserDecision("涉及新增功能、规则变化、范围变化或关键假设", context.now());
            ExpertConsultationResult.DecisionRequest request = result.decisionRequest();
            commit.command(context.system(WorkflowCommandType.RAISE_USER_DECISION))
                    .decision(Decision.pending(
                            "DEC-" + consultationId,
                            Decision.Type.EXPERT_ADVICE,
                            request.summary(),
                            request.rationale(),
                            Set.copyOf(request.relatedRequirementIds()),
                            consultationId,
                            context.now()));
        } else {
            commit.command(context.system(WorkflowCommandType.COMPLETE_EXPERT_CONSULTATION))
                    .outboxTask(AgentTaskPayload.of(
                                    AgentTaskType.PRD_DRAFTING,
                                    context.instance().id(),
                                    context.projectId(),
                                    "prd-drafting",
                                    context.taskKey("drafting"))
                            .toOutboxRequest(context.now()));
        }
        commit.consultation(consultation);
        deps.commits().commit(commit.build(), deps.policy());
    }

    private static List<ContractViolation> semantics(ExpertConsultationResult result, ContextMaterial material) {
        List<ContractViolation> violations = new ArrayList<>();
        if (result.introducesNewDecision() && result.decisionRequest() == null) {
            violations.add(ContractViolation.of(
                    "$.decisionRequest", "DECISION_REQUEST_REQUIRED", "引出新决策时必须给出决策摘要与依据"));
        }
        if (!result.introducesNewDecision() && result.decisionRequest() != null) {
            violations.add(ContractViolation.of(
                    "$.decisionRequest", "DECISION_REQUEST_NOT_ALLOWED", "未引出新决策时不能附带用户决策请求"));
        }
        RequirementBaseline baseline = material.boundBaseline().orElse(null);
        if (baseline != null) {
            Set<String> requirementIds = baseline.items().stream()
                    .map(RequirementItem::itemId)
                    .collect(Collectors.toSet());
            for (String requirementId : result.relatedRequirementIds()) {
                if (!requirementIds.contains(requirementId)) {
                    violations.add(ContractViolation.of(
                            "$.relatedRequirementIds",
                            "UNKNOWN_REQUIREMENT",
                            "关联了冻结需求中不存在的编号：" + requirementId));
                }
            }
        }
        TemplateVersion template = material.template();
        if (template != null) {
            for (String sectionKey : result.relatedSectionKeys()) {
                if (!template.sectionKeys().contains(sectionKey)) {
                    violations.add(ContractViolation.of(
                            "$.relatedSectionKeys", "UNKNOWN_SECTION", "关联了模板不包含的章节：" + sectionKey));
                }
            }
        }
        return violations;
    }
}
