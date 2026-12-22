package io.throughline.workbuddy;

import io.throughline.application.agent.AgentRawResponse;
import io.throughline.application.agent.AgentTask;
import io.throughline.application.agent.PrdAuthorPort;
import io.throughline.application.agent.ProductExpertPort;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.input.ExpertConsultationInput;
import io.throughline.application.input.PrdAuthoringInput;
import io.throughline.external.ExternalAgentInvoker;
import io.throughline.external.ExternalAgentOutcome;
import io.throughline.external.ExternalAgentRequest;
import io.throughline.external.HandoffService;
import io.throughline.external.ImportedHandoff;
import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * WorkBuddy 连接器（技术方案 §11.3）。
 *
 * <p>API 优先：存在稳定接口时自动调用并回收结构化结果。
 * 没有稳定接口时导出标准交接包，等待人工导入；导入结果按幂等键复用，
 * 保留输入摘要与人工操作审计。
 */
public final class WorkBuddyConnector implements PrdAuthorPort, ProductExpertPort {

    /** 连接器标识。 */
    public static final String CONNECTOR_ID = "workbuddy";

    private static final String HANDOFF_INSTRUCTIONS =
            "请在 WorkBuddy 中按交接包输入完成编写或咨询，把契约 JSON 结果写入 result.json 后导入。";

    private final ExternalAgentInvoker invoker;
    private final HandoffService handoff;
    private final Clock clock;

    public WorkBuddyConnector(ExternalAgentInvoker invoker, HandoffService handoff, Clock clock) {
        this.invoker = Objects.requireNonNull(invoker, "invoker");
        this.handoff = Objects.requireNonNull(handoff, "handoff");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public AgentRawResponse draft(AgentTask task, PrdAuthoringInput input) {
        return invoke(task, input, input.contract(), "prd-author");
    }

    @Override
    public AgentRawResponse consult(AgentTask task, ExpertConsultationInput input) {
        return invoke(task, input, input.contract(), "product-expert");
    }

    private AgentRawResponse invoke(AgentTask task, Object inputPackage, ContractRef contract, String profile) {
        Optional<ImportedHandoff> imported = handoff.findImported(task.idempotencyKey());
        if (imported.isPresent()) {
            ImportedHandoff handoffResult = imported.get();
            return new AgentRawResponse(
                    contract.contractId(),
                    contract.version(),
                    handoffResult.payload(),
                    0,
                    0,
                    null,
                    "handoff:" + handoffResult.packageId());
        }

        ExternalAgentRequest request = invoker.request(task, inputPackage, Map.of("profile", profile));
        ExternalAgentOutcome outcome = invoker.call(request);
        if (outcome.status() == ExternalAgentOutcome.Status.MANUAL_REQUIRED) {
            handoff.export(request, HANDOFF_INSTRUCTIONS, clock.instant());
            throw io.throughline.application.agent.AgentInvocationException.manualRequired(
                    "WorkBuddy 没有稳定接口，已导出交接包，等待人工导入：" + outcome.errorMessage());
        }
        if (!outcome.succeeded()) {
            throw ExternalAgentInvoker.toInvocationException(outcome);
        }
        return invoker.toRawResponse(contract, outcome.response());
    }
}
