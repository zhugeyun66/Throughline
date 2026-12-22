package io.throughline.codex;

import io.throughline.application.agent.AgentRawResponse;
import io.throughline.application.agent.AgentTask;
import io.throughline.application.agent.PrdReviewerPort;
import io.throughline.application.agent.ProductDesignAdvisorPort;
import io.throughline.application.agent.RequirementAnalystPort;
import io.throughline.application.input.PrdReviewInput;
import io.throughline.application.input.ProductDesignInput;
import io.throughline.application.input.RequirementAnalysisInput;
import io.throughline.external.ExternalAgentInvoker;
import io.throughline.external.ExternalAgentOutcome;
import io.throughline.external.ExternalAgentRequest;
import io.throughline.external.ReviewIsolationGuard;
import java.util.Map;
import java.util.Objects;

/**
 * Codex 连接器（技术方案 §11.2）。
 *
 * <p>承担需求分析师、产品方案顾问与 PRD 评审员三个角色。需求分析与评审使用不同的运行配置档案；
 * 评审请求在出域前再核对一次隔离，禁止携带作者私有上下文、澄清问答与未批准专家意见。
 */
public final class CodexConnector
        implements RequirementAnalystPort, ProductDesignAdvisorPort, PrdReviewerPort {

    /** 连接器标识。 */
    public static final String CONNECTOR_ID = "codex";

    private final ExternalAgentInvoker invoker;

    public CodexConnector(ExternalAgentInvoker invoker) {
        this.invoker = Objects.requireNonNull(invoker, "invoker");
    }

    @Override
    public AgentRawResponse analyze(AgentTask task, RequirementAnalysisInput input) {
        return invoke(task, input, input.contract(), Map.of("profile", "requirement-analysis"));
    }

    @Override
    public AgentRawResponse advise(AgentTask task, ProductDesignInput input) {
        return invoke(task, input, input.contract(), Map.of("profile", "product-design-advice"));
    }

    @Override
    public AgentRawResponse review(AgentTask task, PrdReviewInput input) {
        ExternalAgentRequest request =
                invoker.request(task, input, Map.of("profile", "prd-review", "isolation", "review"));
        ReviewIsolationGuard.verify(request.inputPackage());
        return respond(request, input.contract());
    }

    private AgentRawResponse invoke(
            AgentTask task, Object inputPackage, io.throughline.application.contract.ContractRef contract,
            Map<String, String> runConfig) {
        return respond(invoker.request(task, inputPackage, runConfig), contract);
    }

    private AgentRawResponse respond(
            ExternalAgentRequest request, io.throughline.application.contract.ContractRef contract) {
        ExternalAgentOutcome outcome = invoker.call(request);
        if (!outcome.succeeded()) {
            throw ExternalAgentInvoker.toInvocationException(outcome);
        }
        return invoker.toRawResponse(contract, outcome.response());
    }
}
