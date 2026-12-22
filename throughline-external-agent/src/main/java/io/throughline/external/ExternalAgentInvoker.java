package io.throughline.external;

import io.throughline.application.agent.AgentInvocationException;
import io.throughline.application.agent.AgentRawResponse;
import io.throughline.application.agent.AgentTask;
import io.throughline.application.contract.ContractRef;
import java.util.Map;
import java.util.Objects;

/**
 * 外部 Agent 调用装配：把角色端口的任务翻译成外部请求，把结果翻译回契约响应。
 *
 * <p>不做契约校验（由应用层步骤执行器负责），也不写任何业务状态。
 */
public final class ExternalAgentInvoker {

    private final String connectorId;
    private final ResilientExternalAgent agent;

    public ExternalAgentInvoker(String connectorId, ResilientExternalAgent agent) {
        if (connectorId == null || connectorId.isBlank()) {
            throw new IllegalArgumentException("connectorId 不能为空");
        }
        this.connectorId = connectorId;
        this.agent = Objects.requireNonNull(agent, "agent");
    }

    /** 构造外部请求。 */
    public ExternalAgentRequest request(AgentTask task, Object inputPackage, Map<String, String> runConfig) {
        return new ExternalAgentRequest(
                connectorId,
                task.projectId(),
                task.workflowId(),
                task.role(),
                task.taskId(),
                task.idempotencyKey(),
                task.timeout(),
                ExternalAgentJson.toJson(inputPackage),
                runConfig);
    }

    /** 执行调用。 */
    public ExternalAgentOutcome call(ExternalAgentRequest request) {
        return agent.call(request);
    }

    /** 把外部响应翻译成角色端口的原始响应。 */
    public AgentRawResponse toRawResponse(ContractRef contract, ExternalAgentResponse response) {
        return new AgentRawResponse(
                contract.contractId(),
                contract.version(),
                response.payload(),
                response.inputTokens(),
                response.outputTokens(),
                response.cost(),
                response.externalSessionId());
    }

    /** 把失败结果翻译成端口异常：只有超时与传输错误可重试。 */
    public static AgentInvocationException toInvocationException(ExternalAgentOutcome outcome) {
        String message = outcome.errorMessage() == null ? outcome.status().name() : outcome.errorMessage();
        return switch (outcome.status()) {
            case SUCCEEDED -> throw new IllegalStateException("成功结果不应转换为异常");
            case TIMED_OUT -> AgentInvocationException.timeout(message);
            case CANCELLED -> AgentInvocationException.cancelled(message);
            case FAILED_RETRYABLE -> AgentInvocationException.transport(message, null);
            case MANUAL_REQUIRED -> AgentInvocationException.manualRequired(message);
            case FAILED_UNRECOVERABLE, CIRCUIT_OPEN -> AgentInvocationException.unrecoverable(message, null);
        };
    }
}
