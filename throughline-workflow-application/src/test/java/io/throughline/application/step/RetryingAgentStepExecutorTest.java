package io.throughline.application.step;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.agent.AgentInvocationException;
import io.throughline.application.agent.AgentRawResponse;
import io.throughline.application.agent.AgentTask;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.contract.ContractValidator;
import io.throughline.application.contract.ContractViolation;
import io.throughline.application.contract.RequirementAnalysisResult;
import io.throughline.application.fake.ClosedLoopScript;
import io.throughline.application.support.Json;
import io.throughline.artifact.AgentRun;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * 步骤执行器：契约不合格、超时与传输错误只重试当前步骤，取消不重试（技术方案 §5.3）。
 */
class RetryingAgentStepExecutorTest {

    private static final String VALID = Json.toJson(ClosedLoopScript.analysisReady());
    private static final String INVALID = "{\"contractVersion\":\"1.0.0\"}";

    private final ContractValidator validator = new ContractValidator();
    private final RetryingAgentStepExecutor executor = new RetryingAgentStepExecutor(validator);

    @Test
    void succeedsOnFirstAttempt() {
        List<Integer> attempts = new ArrayList<>();

        StepOutcome<RequirementAnalysisResult> outcome = execute(
                task -> {
                    attempts.add(task.attempt());
                    return response(VALID);
                },
                null);

        assertThat(outcome.succeeded()).isTrue();
        assertThat(outcome.attempts()).isEqualTo(1);
        assertThat(outcome.value().items()).hasSize(3);
        assertThat(attempts).containsExactly(1);
        assertThat(outcome.describe()).contains("成功");
    }

    @Test
    void retriesUntilContractIsValid() {
        List<Integer> attempts = new ArrayList<>();

        StepOutcome<RequirementAnalysisResult> outcome = execute(
                task -> {
                    attempts.add(task.attempt());
                    return response(attempts.size() == 1 ? INVALID : VALID);
                },
                null);

        assertThat(outcome.succeeded()).isTrue();
        assertThat(outcome.attempts()).isEqualTo(2);
        assertThat(attempts).containsExactly(1, 2);
    }

    @Test
    void givesUpAfterMaxAttemptsWithoutTouchingWorkflow() {
        StepOutcome<RequirementAnalysisResult> outcome = execute(task -> response(INVALID), null);

        assertThat(outcome.succeeded()).isFalse();
        assertThat(outcome.status()).isEqualTo(StepOutcome.Status.CONTRACT_INVALID);
        assertThat(outcome.attempts()).isEqualTo(RetryingAgentStepExecutor.DEFAULT_MAX_ATTEMPTS);
        assertThat(outcome.violations()).isNotEmpty();
        assertThat(outcome.errorCode()).isEqualTo("CONTRACT_INVALID");
    }

    @Test
    void semanticViolationsAreRetried() {
        List<Integer> attempts = new ArrayList<>();

        StepOutcome<RequirementAnalysisResult> outcome = execute(
                task -> {
                    attempts.add(task.attempt());
                    return response(VALID);
                },
                result -> attempts.size() == 1
                        ? List.of(ContractViolation.of("$.items", "SEMANTIC", "语义问题"))
                        : List.of());

        assertThat(outcome.succeeded()).isTrue();
        assertThat(attempts).containsExactly(1, 2);
    }

    @Test
    void declarationMismatchIsRejected() {
        StepOutcome<RequirementAnalysisResult> outcome = execute(
                task -> new AgentRawResponse("prd-draft", "1.0.0", VALID, 0, 0, null, null), null);

        assertThat(outcome.status()).isEqualTo(StepOutcome.Status.CONTRACT_INVALID);
        assertThat(outcome.violations()).anySatisfy(violation ->
                assertThat(violation.code()).isEqualTo("CONTRACT_DECLARATION_MISMATCH"));
    }

    @Test
    void timeoutIsRetriedAndThenReported() {
        StepOutcome<RequirementAnalysisResult> outcome = execute(
                task -> {
                    throw AgentInvocationException.timeout("超时");
                },
                null);

        assertThat(outcome.status()).isEqualTo(StepOutcome.Status.TIMED_OUT);
        assertThat(outcome.errorCode()).isEqualTo("AGENT_TIMEOUT");
        assertThat(outcome.attempts()).isEqualTo(RetryingAgentStepExecutor.DEFAULT_MAX_ATTEMPTS);
    }

    @Test
    void transportErrorIsRetriedThenReported() {
        StepOutcome<RequirementAnalysisResult> outcome = execute(
                task -> {
                    throw AgentInvocationException.transport("连接失败", null);
                },
                null);

        assertThat(outcome.status()).isEqualTo(StepOutcome.Status.TRANSPORT_ERROR);
        assertThat(outcome.errorCode()).isEqualTo("AGENT_TRANSPORT_ERROR");
    }

    @Test
    void cancellationIsNotRetried() {
        List<Integer> attempts = new ArrayList<>();

        StepOutcome<RequirementAnalysisResult> outcome = execute(
                task -> {
                    attempts.add(task.attempt());
                    throw AgentInvocationException.cancelled("取消");
                },
                null);

        assertThat(outcome.status()).isEqualTo(StepOutcome.Status.CANCELLED);
        assertThat(outcome.attempts()).isEqualTo(1);
        assertThat(attempts).containsExactly(1);
        assertThat(AgentInvocationException.cancelled("x").isRetryable()).isFalse();
        assertThat(AgentInvocationException.timeout("x").isRetryable()).isTrue();
    }

    @Test
    void payloadWithUnknownFieldIsRejected() {
        StepOutcome<RequirementAnalysisResult> outcome = execute(
                task -> new AgentRawResponse(
                        ContractRef.REQUIREMENT_ANALYSIS.contractId(),
                        ContractRef.REQUIREMENT_ANALYSIS.version(),
                        validJsonWithUnknownField(),
                        0,
                        0,
                        null,
                        null),
                null);

        assertThat(outcome.status()).isEqualTo(StepOutcome.Status.CONTRACT_INVALID);
        assertThat(outcome.violations()).anySatisfy(violation ->
                assertThat(violation.code()).isEqualTo("UNKNOWN_FIELD"));
    }

    @Test
    void maxAttemptsMustBePositive() {
        assertThatThrownBy(() -> new RetryingAgentStepExecutor(validator, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private StepOutcome<RequirementAnalysisResult> execute(
            Function<AgentTask, AgentRawResponse> invocation,
            Function<RequirementAnalysisResult, List<ContractViolation>> semanticCheck) {
        return executor.execute(
                task(),
                ContractRef.REQUIREMENT_ANALYSIS,
                RequirementAnalysisResult.class,
                invocation,
                semanticCheck);
    }

    private static AgentTask task() {
        return new AgentTask(
                "requirement-analysis",
                AgentRun.Role.REQUIREMENT_ANALYST,
                "role-spec/1.0.0",
                UUID.randomUUID(),
                "project-1",
                Map.of(),
                Duration.ofMinutes(1),
                "run-1",
                1);
    }

    private static AgentRawResponse response(String payload) {
        return new AgentRawResponse(
                ContractRef.REQUIREMENT_ANALYSIS.contractId(),
                ContractRef.REQUIREMENT_ANALYSIS.version(),
                payload,
                10,
                20,
                null,
                null);
    }

    private static String validJsonWithUnknownField() {
        return VALID.replace("{\"contractVersion\"", "{\"unknown\":1,\"contractVersion\"");
    }
}
