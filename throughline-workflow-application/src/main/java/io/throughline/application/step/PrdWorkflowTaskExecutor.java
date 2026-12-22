package io.throughline.application.step;

import io.throughline.application.agent.PrdAuthorPort;
import io.throughline.application.agent.PrdReviewerPort;
import io.throughline.application.agent.ProductExpertPort;
import io.throughline.application.agent.RequirementAnalystPort;
import io.throughline.application.task.AgentTaskExecutor;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import java.util.Objects;

/**
 * 后台任务分发：按任务类型执行对应步骤（技术方案 §12）。
 *
 * <p>每个步骤都先校验来源状态，状态已推进时直接结束，因此同一任务重复投递不会重复推进工作流。
 * 投递次数超过上限时提交不可恢复失败，避免无限重试。
 */
public final class PrdWorkflowTaskExecutor implements AgentTaskExecutor {

    /** 默认最大投递次数。 */
    public static final int DEFAULT_MAX_DELIVERIES = 3;

    private final StepDependencies deps;
    private final RequirementAnalysisStep requirementAnalysis;
    private final ExpertConsultationStep expertConsultation;
    private final PrdDraftingStep drafting;
    private final StructureValidationStep structureValidation;
    private final PrdReviewStep review;
    private final PrdRevisionStep revision;
    private final int maxDeliveries;

    public PrdWorkflowTaskExecutor(
            StepDependencies deps,
            RequirementAnalystPort analyst,
            PrdAuthorPort author,
            PrdReviewerPort reviewer,
            ProductExpertPort expert) {
        this(deps, analyst, author, reviewer, expert, DEFAULT_MAX_DELIVERIES);
    }

    public PrdWorkflowTaskExecutor(
            StepDependencies deps,
            RequirementAnalystPort analyst,
            PrdAuthorPort author,
            PrdReviewerPort reviewer,
            ProductExpertPort expert,
            int maxDeliveries) {
        this.deps = Objects.requireNonNull(deps, "deps");
        Objects.requireNonNull(analyst, "analyst");
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(reviewer, "reviewer");
        Objects.requireNonNull(expert, "expert");
        if (maxDeliveries < 1) {
            throw new IllegalArgumentException("maxDeliveries 必须 >= 1");
        }
        this.maxDeliveries = maxDeliveries;
        this.requirementAnalysis = new RequirementAnalysisStep(deps, analyst);
        this.expertConsultation = new ExpertConsultationStep(deps, expert);
        this.drafting = new PrdDraftingStep(deps, author);
        this.structureValidation = new StructureValidationStep(deps);
        this.review = new PrdReviewStep(deps, reviewer);
        this.revision = new PrdRevisionStep(deps, author);
    }

    @Override
    public void execute(AgentTaskPayload payload) {
        Objects.requireNonNull(payload, "payload");
        if (payload.deliveryAttempt() > maxDeliveries) {
            StepContext context = StepContext.load(deps, payload);
            if (context != null) {
                context.failWorkflow(
                        "AGENT_STEP_EXHAUSTED",
                        "任务 " + payload.stepKey() + " 投递 " + payload.deliveryAttempt() + " 次仍未成功");
            }
            return;
        }
        AgentTaskType type = payload.type();
        switch (type) {
            case REQUIREMENT_ANALYSIS -> requirementAnalysis.execute(payload);
            case EXPERT_CONSULTATION -> expertConsultation.execute(payload);
            case PRD_DRAFTING -> drafting.execute(payload);
            case STRUCTURE_VALIDATION -> structureValidation.execute(payload);
            case PRD_REVIEW -> review.execute(payload);
            case PRD_REVISION -> revision.execute(payload);
            default -> throw new IllegalStateException("没有步骤处理器支持任务类型：" + type);
        }
    }
}
