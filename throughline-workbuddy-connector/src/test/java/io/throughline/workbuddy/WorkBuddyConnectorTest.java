package io.throughline.workbuddy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.agent.AgentInvocationException;
import io.throughline.application.agent.AgentRawResponse;
import io.throughline.application.agent.AgentTask;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.input.PrdAuthoringInput;
import io.throughline.application.security.Actor;
import io.throughline.artifact.AgentRun;
import io.throughline.external.CircuitBreaker;
import io.throughline.external.ExternalAgentInvoker;
import io.throughline.external.ExternalAgentRequest;
import io.throughline.external.ExternalAgentResponse;
import io.throughline.external.ExternalAgentTransport;
import io.throughline.external.FileHandoffStore;
import io.throughline.external.HandoffPackage;
import io.throughline.external.HandoffService;
import io.throughline.external.ManualOnlyTransport;
import io.throughline.external.ResilientExternalAgent;
import io.throughline.external.RetryPolicy;
import io.throughline.workflow.ActorRole;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * WorkBuddy 连接器：API 优先，没有稳定接口时退到交接包并复用人工导入结果（技术方案 §11.3）。
 */
class WorkBuddyConnectorTest {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final List<ExternalAgentRequest> sent = new ArrayList<>();

    private WorkBuddyConnector connector(ExternalAgentTransport transport, HandoffService handoff) {
        ResilientExternalAgent agent = new ResilientExternalAgent(
                transport,
                new RetryPolicy(1, Duration.ofMillis(1), 2.0, Duration.ofMillis(10)),
                new CircuitBreaker(5, Duration.ofSeconds(30)),
                CLOCK,
                duration -> {
                });
        return new WorkBuddyConnector(
                new ExternalAgentInvoker(WorkBuddyConnector.CONNECTOR_ID, agent), handoff, CLOCK);
    }

    private static AgentTask task() {
        return new AgentTask(
                "task-1", AgentRun.Role.PRD_AUTHOR, "role-spec/1.0.0", UUID.randomUUID(), "project-1",
                Map.of(), Duration.ofMinutes(1), "key-1", 1);
    }

    private static PrdAuthoringInput authoringInput() {
        return new PrdAuthoringInput(
                "role-spec/1.0.0",
                io.throughline.application.input.AuthoringMode.DRAFT,
                "REQ-v1.0",
                List.of(),
                null,
                List.of(),
                List.of(),
                List.of(),
                null,
                null,
                List.of(),
                ContractRef.PRD_DRAFT);
    }

    @Test
    void apiResultIsReturnedWhenAvailable(@TempDir Path root) {
        HandoffService handoff = new HandoffService(new FileHandoffStore(root), entry -> {
        });
        WorkBuddyConnector connector = connector(request -> {
            sent.add(request);
            return new ExternalAgentResponse("{\"mode\":\"STRUCTURED\"}", "wb-session", 5, 15, null, Duration.ZERO);
        }, handoff);

        AgentRawResponse response = connector.draft(task(), authoringInput());

        assertThat(response.contractId()).isEqualTo(ContractRef.PRD_DRAFT.contractId());
        assertThat(response.payload()).isEqualTo("{\"mode\":\"STRUCTURED\"}");
        assertThat(sent).singleElement().satisfies(request ->
                assertThat(request.runConfig()).containsEntry("profile", "prd-author"));
    }

    @Test
    void manualModeExportsHandoffAndWaits(@TempDir Path root) {
        FileHandoffStore store = new FileHandoffStore(root);
        HandoffService handoff = new HandoffService(store, entry -> {
        });
        WorkBuddyConnector connector = connector(new ManualOnlyTransport("无稳定接口"), handoff);

        assertThatThrownBy(() -> connector.draft(task(), authoringInput()))
                .isInstanceOf(AgentInvocationException.class)
                .satisfies(thrown -> assertThat(((AgentInvocationException) thrown).kind())
                        .isEqualTo(AgentInvocationException.Kind.MANUAL_REQUIRED));

        HandoffPackage exported = store.findPackage(FileHandoffStore.packageIdOf("key-1")).orElseThrow();
        assertThat(exported.role()).isEqualTo(AgentRun.Role.PRD_AUTHOR);
        assertThat(exported.instructions()).contains("WorkBuddy");
    }

    @Test
    void importedResultIsReusedWithoutCallingApi(@TempDir Path root) {
        FileHandoffStore store = new FileHandoffStore(root);
        HandoffService handoff = new HandoffService(store, entry -> {
        });
        WorkBuddyConnector connector = connector(new ManualOnlyTransport("无稳定接口"), handoff);
        connector = connector(new ManualOnlyTransport("无稳定接口"), handoff);

        try {
            connector.draft(task(), authoringInput());
        } catch (AgentInvocationException expected) {
            // 首次调用导出交接包
        }
        String packageId = FileHandoffStore.packageIdOf("key-1");
        handoff.importResult(packageId, "{\"mode\":\"IMPORT\"}", new Actor("operator-1", ActorRole.PROJECT_MEMBER), NOW);

        AgentRawResponse response = connector.draft(task(), authoringInput());

        assertThat(response.payload()).isEqualTo("{\"mode\":\"IMPORT\"}");
        assertThat(response.externalSessionId()).isEqualTo("handoff:" + packageId);
    }
}
