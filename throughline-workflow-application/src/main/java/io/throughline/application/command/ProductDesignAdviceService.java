package io.throughline.application.command;

import io.throughline.application.agent.AgentTask;
import io.throughline.application.agent.ProductDesignAdvisorPort;
import io.throughline.application.context.ContextAssembler;
import io.throughline.application.context.ContextMaterial;
import io.throughline.application.context.ContextMaterialLoader;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.contract.ProductDesignAdviceResult;
import io.throughline.application.input.ProductDesignInput;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.TemplateCatalog;
import io.throughline.application.step.AgentStepExecutor;
import io.throughline.application.step.AgentStepFailedException;
import io.throughline.application.step.StepOutcome;
import io.throughline.artifact.AgentRun;
import io.throughline.workflow.WorkflowInstance;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 产品方案顾问按需咨询（技术方案 §9.1，可选角色）。
 *
 * <p>顾问只提供带依据的建议，不修改 PRD、不覆盖评审结论，也不写任何正式产物；
 * 建议是否采纳由用户决策流程处理。
 */
public final class ProductDesignAdviceService {

    private static final Duration TIMEOUT = Duration.ofMinutes(10);

    private final ProjectStatePort state;
    private final TemplateCatalog templates;
    private final ContextAssembler assembler;
    private final AgentStepExecutor executor;
    private final ProductDesignAdvisorPort advisor;

    public ProductDesignAdviceService(
            ProjectStatePort state,
            TemplateCatalog templates,
            ContextAssembler assembler,
            AgentStepExecutor executor,
            ProductDesignAdvisorPort advisor) {
        this.state = Objects.requireNonNull(state, "state");
        this.templates = Objects.requireNonNull(templates, "templates");
        this.assembler = Objects.requireNonNull(assembler, "assembler");
        this.executor = Objects.requireNonNull(executor, "executor");
        this.advisor = Objects.requireNonNull(advisor, "advisor");
    }

    /** 就一个主题取得方案建议；契约不合格时抛出可重试异常，不改变任何状态。 */
    public ProductDesignAdviceResult advise(UUID workflowId, String topic, String question, Instant now) {
        WorkflowInstance instance = state.workflow(workflowId)
                .orElseThrow(() -> new IllegalArgumentException("工作流不存在：" + workflowId));
        ContextMaterial material = ContextMaterialLoader.load(state, templates, instance);
        ProductDesignInput input = assembler.assembleProductDesign(material, topic, question);

        AgentTask task = new AgentTask(
                "product-design-advice",
                AgentRun.Role.PRODUCT_DESIGN_ADVISOR,
                ContextAssembler.ROLE_SPEC_VERSION,
                workflowId,
                instance.projectId(),
                Map.of("requirementBaseline", instance.boundBaselineVersion() == null
                        ? ""
                        : instance.boundBaselineVersion()),
                TIMEOUT,
                "advice-" + workflowId + "-" + instance.version(),
                1);

        StepOutcome<ProductDesignAdviceResult> outcome = executor.execute(
                task,
                ContractRef.PRODUCT_DESIGN_ADVICE,
                ProductDesignAdviceResult.class,
                attempt -> advisor.advise(attempt, input),
                null);
        if (!outcome.succeeded()) {
            throw new AgentStepFailedException(
                    outcome.errorCode() == null ? "AGENT_STEP_FAILED" : outcome.errorCode(),
                    outcome.describe(),
                    outcome.violations());
        }
        return outcome.value();
    }
}
