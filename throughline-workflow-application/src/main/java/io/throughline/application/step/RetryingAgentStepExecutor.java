package io.throughline.application.step;

import io.throughline.application.agent.AgentInvocationException;
import io.throughline.application.agent.AgentRawResponse;
import io.throughline.application.agent.AgentTask;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.contract.ContractValidationResult;
import io.throughline.application.contract.ContractValidator;
import io.throughline.application.contract.ContractViolation;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * 带有限重试的步骤执行器（技术方案 §5.3、§11.1）。
 *
 * <p>契约不合格、超时与传输错误都只重试当前步骤；重试次数用尽后返回失败结果，
 * 由步骤处理器记录失败运行并让任务回到可重新领取状态，不推进工作流。
 * 取消不重试。
 */
public final class RetryingAgentStepExecutor implements AgentStepExecutor {

    /** 默认最大尝试次数。 */
    public static final int DEFAULT_MAX_ATTEMPTS = 3;

    private final ContractValidator validator;
    private final int maxAttempts;

    public RetryingAgentStepExecutor(ContractValidator validator) {
        this(validator, DEFAULT_MAX_ATTEMPTS);
    }

    public RetryingAgentStepExecutor(ContractValidator validator, int maxAttempts) {
        this.validator = Objects.requireNonNull(validator, "validator");
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts 必须 >= 1");
        }
        this.maxAttempts = maxAttempts;
    }

    @Override
    public <T> StepOutcome<T> execute(
            AgentTask task,
            ContractRef contract,
            Class<T> type,
            Function<AgentTask, AgentRawResponse> invocation,
            Function<T, List<ContractViolation>> semanticCheck) {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(contract, "contract");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(invocation, "invocation");

        StepOutcome.Status lastStatus = StepOutcome.Status.CONTRACT_INVALID;
        List<ContractViolation> lastViolations = List.of();
        AgentRawResponse lastRaw = null;
        String lastErrorCode = "CONTRACT_INVALID";
        String lastErrorMessage = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            AgentTask attemptTask = attempt == 1 ? task : task.nextAttempt();
            AgentRawResponse raw;
            try {
                raw = invocation.apply(attemptTask);
            } catch (AgentInvocationException e) {
                if (!e.isRetryable()) {
                    return new StepOutcome<>(
                            nonRetryableStatus(e.kind()), null, List.of(), attempt, null,
                            nonRetryableCode(e.kind()), e.getMessage());
                }
                lastStatus = e.kind() == AgentInvocationException.Kind.TIMEOUT
                        ? StepOutcome.Status.TIMED_OUT
                        : StepOutcome.Status.TRANSPORT_ERROR;
                lastErrorCode = lastStatus == StepOutcome.Status.TIMED_OUT ? "AGENT_TIMEOUT" : "AGENT_TRANSPORT_ERROR";
                lastErrorMessage = e.getMessage();
                lastViolations = List.of();
                lastRaw = null;
                continue;
            }

            lastRaw = raw;
            ContractValidationResult declaration =
                    validator.validateDeclaration(contract, raw.contractId(), raw.contractVersion());
            ContractValidationResult structure = validator.validate(contract, raw.payload());
            List<ContractViolation> violations = new ArrayList<>(declaration.violations());
            violations.addAll(structure.violations());
            if (!violations.isEmpty()) {
                lastStatus = StepOutcome.Status.CONTRACT_INVALID;
                lastViolations = List.copyOf(violations);
                lastErrorCode = "CONTRACT_INVALID";
                lastErrorMessage = "契约校验不合格";
                continue;
            }

            T value;
            try {
                value = validator.parse(contract, raw.payload(), type);
            } catch (RuntimeException e) {
                lastStatus = StepOutcome.Status.CONTRACT_INVALID;
                lastViolations = List.of(ContractViolation.of("$", "PAYLOAD_NOT_MAPPABLE", String.valueOf(e.getMessage())));
                lastErrorCode = "CONTRACT_INVALID";
                lastErrorMessage = "契约载荷无法映射";
                continue;
            }

            List<ContractViolation> semantic = semanticCheck == null ? List.of() : semanticCheck.apply(value);
            if (semantic != null && !semantic.isEmpty()) {
                lastStatus = StepOutcome.Status.CONTRACT_INVALID;
                lastViolations = List.copyOf(semantic);
                lastErrorCode = "SEMANTIC_INVALID";
                lastErrorMessage = "语义校验不合格";
                continue;
            }
            return new StepOutcome<>(StepOutcome.Status.SUCCEEDED, value, List.of(), attempt, raw, null, null);
        }

        return new StepOutcome<>(
                lastStatus, null, lastViolations, maxAttempts, lastRaw, lastErrorCode, lastErrorMessage);
    }

    private static StepOutcome.Status nonRetryableStatus(AgentInvocationException.Kind kind) {
        return switch (kind) {
            case CANCELLED -> StepOutcome.Status.CANCELLED;
            case MANUAL_REQUIRED -> StepOutcome.Status.MANUAL_REQUIRED;
            default -> StepOutcome.Status.UNRECOVERABLE;
        };
    }

    private static String nonRetryableCode(AgentInvocationException.Kind kind) {
        return switch (kind) {
            case CANCELLED -> "AGENT_CANCELLED";
            case MANUAL_REQUIRED -> "EXTERNAL_AGENT_MANUAL_REQUIRED";
            default -> "AGENT_UNRECOVERABLE";
        };
    }
}
