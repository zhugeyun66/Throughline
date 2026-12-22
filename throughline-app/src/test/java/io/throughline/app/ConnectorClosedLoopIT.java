package io.throughline.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.throughline.agentcontext.AgentSessionService;
import io.throughline.agentscope.adapter.SessionAwareTaskExecutor;
import io.throughline.application.command.CommandDependencies;
import io.throughline.application.command.RequirementCommandService;
import io.throughline.application.context.ContextAssembler;
import io.throughline.application.contract.ContractValidator;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.StepCommitPort;
import io.throughline.application.security.Actor;
import io.throughline.application.step.PrdWorkflowTaskExecutor;
import io.throughline.application.step.RetryingAgentStepExecutor;
import io.throughline.application.step.StepDependencies;
import io.throughline.application.template.InMemoryTemplateCatalog;
import io.throughline.application.template.StandardPrdTemplate;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.TemplateVersion;
import io.throughline.codex.CodexConnector;
import io.throughline.external.CircuitBreaker;
import io.throughline.external.ExternalAgentException;
import io.throughline.external.ExternalAgentInvoker;
import io.throughline.external.FileHandoffStore;
import io.throughline.external.HandoffService;
import io.throughline.external.ResilientExternalAgent;
import io.throughline.external.RetryPolicy;
import io.throughline.persistence.artifact.ArtifactRepository;
import io.throughline.persistence.outbox.AgentTaskOutboxHandler;
import io.throughline.persistence.outbox.OutboxRepository;
import io.throughline.persistence.outbox.OutboxWorker;
import io.throughline.persistence.support.JsonCodec;
import io.throughline.workbuddy.WorkBuddyConnector;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowPolicy;
import io.throughline.workflow.WorkflowState;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * M8 验收：真实连接器驱动闭环；超时或失败不留“运行中”伪状态；重试不产生重复产物。
 */
@SpringBootTest
class ConnectorClosedLoopIT {

    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String PROJECT_ID = "project-1";
    private static final WorkflowPolicy POLICY = WorkflowPolicy.defaults();
    private static final Actor OWNER = new Actor("owner-1", ActorRole.PRODUCT_DECISION_MAKER);
    private static final Actor MEMBER = new Actor("member-1", ActorRole.PROJECT_MEMBER);

    @Autowired
    private ProjectStatePort statePort;

    @Autowired
    private StepCommitPort commitPort;

    @Autowired
    private OutboxRepository outboxRepository;

    @Autowired
    private JsonCodec jsonCodec;

    @Autowired
    private AgentSessionService sessions;

    @Autowired
    private ArtifactRepository artifactRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private TemplateVersion template;
    private ScriptedExternalTransport transport;
    private OutboxWorker worker;
    private RequirementCommandService requirementCommands;
    private Path handoffRoot;

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        String url = POSTGRES.getJdbcUrl("postgres", "postgres");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("throughline.agent-context.url", () -> url);
        registry.add("throughline.agent-context.username", () -> "postgres");
        registry.add("throughline.agent-context.password", () -> "postgres");
    }

    @AfterAll
    static void stopPostgres() throws IOException {
        POSTGRES.close();
    }

    @BeforeEach
    void setUp() throws IOException {
        jdbcTemplate.execute("""
                TRUNCATE TABLE throughline.workflow_event, throughline.artifact_revision, throughline.artifact,
                               throughline.outbox_event, throughline.requirement_item, throughline.requirement_baseline,
                               throughline.review_finding, throughline.expert_consultation, throughline.decision,
                               throughline.agent_run, throughline.workflow_instance, throughline.audit_log,
                               throughline.project_brief, throughline.clarification_exchange, throughline.prd_coverage,
                               agentscope_runtime.agent_context_entry, agentscope_runtime.agent_checkpoint,
                               agentscope_runtime.agent_session, agentscope_runtime.agentscope_sessions
                CASCADE
                """);
        template = StandardPrdTemplate.publish(NOW);
        transport = new ScriptedExternalTransport(template);
        handoffRoot = Files.createTempDirectory("handoff-");

        ResilientExternalAgent codexAgent = resilient(transport);
        ResilientExternalAgent workBuddyAgent = resilient(transport);
        CodexConnector codex = new CodexConnector(new ExternalAgentInvoker(CodexConnector.CONNECTOR_ID, codexAgent));
        WorkBuddyConnector workBuddy = new WorkBuddyConnector(
                new ExternalAgentInvoker(WorkBuddyConnector.CONNECTOR_ID, workBuddyAgent),
                new HandoffService(new FileHandoffStore(handoffRoot), entry -> {
                }),
                CLOCK);

        StepDependencies dependencies = new StepDependencies(
                statePort,
                commitPort,
                new InMemoryTemplateCatalog(template),
                new ContextAssembler(),
                new RetryingAgentStepExecutor(new ContractValidator()),
                POLICY,
                CLOCK);
        PrdWorkflowTaskExecutor steps = new PrdWorkflowTaskExecutor(dependencies, codex, workBuddy, codex, workBuddy);
        worker = new OutboxWorker(
                outboxRepository,
                List.of(new AgentTaskOutboxHandler(
                        jsonCodec, new SessionAwareTaskExecutor(steps, sessions, statePort, CLOCK))),
                Duration.ofMinutes(5),
                CLOCK);
        requirementCommands = new RequirementCommandService(new CommandDependencies(
                statePort, commitPort, POLICY, CLOCK, (projectId, actorId, roles) -> {
                }, entry -> {
                }));
    }

    @Test
    void connectorsDriveClosedLoopWithoutLeavingRunningState() {
        UUID workflowId = startAndClarify();
        requirementCommands.confirmBaseline(workflowId, OWNER, version(workflowId), "confirm-1", NOW);
        drain(50);

        assertThat(state(workflowId)).isEqualTo(WorkflowState.ACCEPTANCE_READY);
        assertThat(artifactRepository.findRevisions(PROJECT_ID, ArtifactType.PRD))
                .extracting(revision -> revision.version().toString())
                .containsExactly("PRD-v1.0", "PRD-v1.1");
        assertThat(agentRunStatuses()).doesNotContain("RUNNING", "PENDING");
    }

    @Test
    void retriedCallDoesNotCreateDuplicateArtifacts() {
        transport.failTimes(io.throughline.artifact.AgentRun.Role.PRD_AUTHOR, 1, ExternalAgentException.Kind.TRANSPORT);

        UUID workflowId = startAndClarify();
        requirementCommands.confirmBaseline(workflowId, OWNER, version(workflowId), "confirm-1", NOW);
        drain(50);

        assertThat(state(workflowId)).isEqualTo(WorkflowState.ACCEPTANCE_READY);
        assertThat(artifactRepository.findRevisions(PROJECT_ID, ArtifactType.PRD)).hasSize(2);
        assertThat(agentRunStatuses()).doesNotContain("RUNNING");
    }

    @Test
    void timeoutLeavesTerminalRunStateAndDoesNotAdvanceWorkflow() {
        transport.failTimes(io.throughline.artifact.AgentRun.Role.PRD_REVIEWER, 1000, ExternalAgentException.Kind.TIMEOUT);

        UUID workflowId = startAndClarify();
        requirementCommands.confirmBaseline(workflowId, OWNER, version(workflowId), "confirm-1", NOW);
        drainUntil(workflowId, WorkflowState.PRD_REVIEWING);
        worker.processNext("worker-1");

        assertThat(state(workflowId)).isEqualTo(WorkflowState.PRD_REVIEWING);
        assertThat(agentRunStatuses()).contains("TIMED_OUT").doesNotContain("RUNNING", "PENDING");
    }

    private ResilientExternalAgent resilient(ScriptedExternalTransport scripted) {
        return new ResilientExternalAgent(
                scripted,
                new RetryPolicy(2, Duration.ofMillis(1), 2.0, Duration.ofMillis(10)),
                new CircuitBreaker(10, Duration.ofSeconds(30)),
                CLOCK,
                duration -> {
                });
    }

    private UUID startAndClarify() {
        UUID workflowId = requirementCommands.startWorkflow(
                PROJECT_ID, template.version(), "原始需求", OWNER, "start-1", NOW);
        drain(50);
        String exchangeId = jdbcTemplate.queryForObject(
                "SELECT exchange_id FROM throughline.clarification_exchange LIMIT 1", String.class);
        requirementCommands.submitClarificationAnswers(
                workflowId, Map.of(exchangeId, "锁定 15 分钟"), MEMBER, version(workflowId), "answer-1", NOW);
        drain(50);
        return workflowId;
    }

    private void drain(int maxEvents) {
        for (int attempt = 0; attempt < maxEvents; attempt++) {
            if (worker.processNext("worker-1").isEmpty()) {
                return;
            }
        }
    }

    private void drainUntil(UUID workflowId, WorkflowState target) {
        for (int attempt = 0; attempt < 30 && state(workflowId) != target; attempt++) {
            if (worker.processNext("worker-1").isEmpty()) {
                return;
            }
        }
        assertThat(state(workflowId)).isEqualTo(target);
    }

    private WorkflowState state(UUID workflowId) {
        return statePort.workflow(workflowId).orElseThrow().state();
    }

    private long version(UUID workflowId) {
        return statePort.workflow(workflowId).orElseThrow().version();
    }

    private List<String> agentRunStatuses() {
        return jdbcTemplate.queryForList("SELECT status FROM throughline.agent_run", String.class);
    }

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException e) {
            throw new UncheckedIOException("无法启动 embedded-postgres", e);
        }
    }
}
