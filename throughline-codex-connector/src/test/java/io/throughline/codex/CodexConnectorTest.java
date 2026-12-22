package io.throughline.codex;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.agent.AgentInvocationException;
import io.throughline.application.agent.AgentRawResponse;
import io.throughline.application.agent.AgentTask;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.input.PrdReviewInput;
import io.throughline.application.input.RequirementAnalysisInput;
import io.throughline.artifact.AgentRun;
import io.throughline.external.CircuitBreaker;
import io.throughline.external.ExternalAgentException;
import io.throughline.external.ExternalAgentInvoker;
import io.throughline.external.ExternalAgentRequest;
import io.throughline.external.ExternalAgentResponse;
import io.throughline.external.ExternalAgentTransport;
import io.throughline.external.ResilientExternalAgent;
import io.throughline.external.RetryPolicy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * Codex 连接器：角色端口映射、运行配置档案、评审隔离与失败语义（技术方案 §11.2）。
 */
class CodexConnectorTest {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");

    private final List<ExternalAgentRequest> sent = new ArrayList<>();
    private final AtomicReference<ExternalAgentException> failure = new AtomicReference<>();

    private CodexConnector connector(ExternalAgentTransport transport) {
        ResilientExternalAgent agent = new ResilientExternalAgent(
                transport,
                new RetryPolicy(1, Duration.ofMillis(1), 2.0, Duration.ofMillis(10)),
                new CircuitBreaker(5, Duration.ofSeconds(30)),
                Clock.fixed(NOW, ZoneOffset.UTC),
                duration -> {
                });
        return new CodexConnector(new ExternalAgentInvoker(CodexConnector.CONNECTOR_ID, agent));
    }

    private CodexConnector recordingConnector() {
        return connector(request -> {
            sent.add(request);
            ExternalAgentException e = failure.get();
            if (e != null) {
                throw e;
            }
            return new ExternalAgentResponse("{\"ok\":true}", "codex-session", 10, 20, null, Duration.ZERO);
        });
    }

    private static AgentTask task(AgentRun.Role role) {
        return new AgentTask(
                "task-1", role, "role-spec/1.0.0", UUID.randomUUID(), "project-1",
                Map.of(), Duration.ofMinutes(1), "key-1", 1);
    }

    private static RequirementAnalysisInput analysisInput() {
        return new RequirementAnalysisInput(
                "role-spec/1.0.0", "梳理需求", "原始需求", List.of(), null, List.of(), List.of(),
                ContractRef.REQUIREMENT_ANALYSIS);
    }

    @Test
    void analyzeSendsProfileAndReturnsContractResponse() {
        AgentRawResponse response = recordingConnector().analyze(task(AgentRun.Role.REQUIREMENT_ANALYST), analysisInput());

        assertThat(response.contractId()).isEqualTo(ContractRef.REQUIREMENT_ANALYSIS.contractId());
        assertThat(response.contractVersion()).isEqualTo("1.0.0");
        assertThat(response.externalSessionId()).isEqualTo("codex-session");
        assertThat(sent).singleElement().satisfies(request -> {
            assertThat(request.connectorId()).isEqualTo("codex");
            assertThat(request.role()).isEqualTo(AgentRun.Role.REQUIREMENT_ANALYST);
            assertThat(request.runConfig()).containsEntry("profile", "requirement-analysis");
            assertThat(request.inputPackage()).contains("原始需求");
        });
    }

    @Test
    void reviewUsesIsolatedProfile() {
        PrdReviewInput input = new PrdReviewInput(
                "role-spec/1.0.0", 1, "REQ-v1.0", List.of(), null, "PRD-v1.0", "# PRD",
                List.of(), List.of(), ContractRef.PRD_REVIEW);

        recordingConnector().review(task(AgentRun.Role.PRD_REVIEWER), input);

        assertThat(sent).singleElement().satisfies(request -> {
            assertThat(request.runConfig()).containsEntry("profile", "prd-review").containsEntry("isolation", "review");
            assertThat(request.inputPackage()).doesNotContain("authorPrivateNotes").doesNotContain("expertAdvice");
        });
    }

    @Test
    void timeoutMapsToRetryableInvocationFailure() {
        failure.set(new ExternalAgentException(ExternalAgentException.Kind.TIMEOUT, "超时"));

        assertThatThrownBy(() -> recordingConnector().analyze(task(AgentRun.Role.REQUIREMENT_ANALYST), analysisInput()))
                .isInstanceOf(AgentInvocationException.class)
                .satisfies(thrown -> {
                    AgentInvocationException e = (AgentInvocationException) thrown;
                    assertThat(e.kind()).isEqualTo(AgentInvocationException.Kind.TIMEOUT);
                    assertThat(e.isRetryable()).isTrue();
                });
    }

    @Test
    void authFailureMapsToUnrecoverable() {
        failure.set(new ExternalAgentException(ExternalAgentException.Kind.AUTH, "鉴权失效"));

        assertThatThrownBy(() -> recordingConnector().analyze(task(AgentRun.Role.REQUIREMENT_ANALYST), analysisInput()))
                .isInstanceOf(AgentInvocationException.class)
                .satisfies(thrown -> assertThat(((AgentInvocationException) thrown).kind())
                        .isEqualTo(AgentInvocationException.Kind.UNRECOVERABLE));
    }

    @Test
    void manualTransportRequiresHandoff() {
        CodexConnector connector = connector(new io.throughline.external.ManualOnlyTransport("无接口"));

        assertThatThrownBy(() -> connector.analyze(task(AgentRun.Role.REQUIREMENT_ANALYST), analysisInput()))
                .isInstanceOf(AgentInvocationException.class)
                .satisfies(thrown -> assertThat(((AgentInvocationException) thrown).kind())
                        .isEqualTo(AgentInvocationException.Kind.MANUAL_REQUIRED));
    }
}
