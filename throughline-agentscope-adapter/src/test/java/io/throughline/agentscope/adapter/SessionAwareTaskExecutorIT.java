package io.throughline.agentscope.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.agentcontext.AgentSession;
import io.throughline.agentcontext.AgentSessionService;
import io.throughline.agentcontext.ContextEntry;
import io.throughline.agentcontext.EntryStatus;
import io.throughline.application.task.AgentTaskExecutor;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ArtifactAuthor;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.FreezeReadiness;
import io.throughline.workflow.WorkflowCommand;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 会话生命周期编排：成功绑定产物并落检查点，失败作废孤立轮次，评审每轮独立会话（技术方案 §9.4）。
 */
class SessionAwareTaskExecutorIT extends AbstractAgentScopeIT {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final String PROJECT_ID = "project-1";
    private static final String TEMPLATE_VERSION = "TPL-v1.0";
    private static final WorkflowPolicy POLICY = WorkflowPolicy.defaults();

    @Autowired
    private AgentSessionService sessions;

    private final StubProjectState state = new StubProjectState();
    private final AtomicInteger delegateCalls = new AtomicInteger();
    private RuntimeException failure;
    private SessionAwareTaskExecutor executor;

    @BeforeEach
    void setUp() {
        delegateCalls.set(0);
        failure = null;
        AgentTaskExecutor delegate = payload -> {
            delegateCalls.incrementAndGet();
            if (failure != null) {
                throw failure;
            }
        };
        executor = new SessionAwareTaskExecutor(
                delegate, sessions, state, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void successfulRunBindsEntriesToArtifactsAndCreatesCheckpoint() {
        WorkflowInstance instance = drafting();
        state.addRevision(PROJECT_ID, prd("PRD-v1.0"));
        AgentTaskPayload payload = payload(AgentTaskType.PRD_DRAFTING, instance, "task-1");

        executor.execute(payload);

        AgentSession session = onlySession();
        List<ContextEntry> entries = sessions.restore(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR);
        assertThat(entries).singleElement().satisfies(entry -> {
            assertThat(entry.status()).isEqualTo(EntryStatus.COMMITTED);
            assertThat(entry.artifactVersion()).isEqualTo("PRD-v1.0");
        });
        assertThat(sessions.latestCheckpoint(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR))
                .get()
                .satisfies(checkpoint -> assertThat(checkpoint.artifactVersions())
                        .containsEntry("prd", "PRD-v1.0")
                        .containsEntry("requirementBaseline", "REQ-v1.0"));
        assertThat(delegateCalls.get()).isEqualTo(1);
    }

    @Test
    void failedRunInvalidatesOrphanTurnsAndPropagates() {
        WorkflowInstance instance = drafting();
        failure = new IllegalStateException("模拟步骤失败");
        AgentTaskPayload payload = payload(AgentTaskType.PRD_DRAFTING, instance, "task-2");

        assertThatThrownBy(() -> executor.execute(payload))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("模拟步骤失败");

        AgentSession session = onlySession();
        assertThat(sessions.latestCheckpoint(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR)).isEmpty();
        assertThat(sessions.restore(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR)).isEmpty();
        assertThat(jdbcTemplate.queryForList(
                "SELECT status FROM agentscope_runtime.agent_context_entry WHERE session_id = ?",
                String.class, session.sessionId())).containsOnly("ORPHANED");
    }

    @Test
    void structureValidationDoesNotCreateSession() {
        WorkflowInstance instance = drafting();

        executor.execute(payload(AgentTaskType.STRUCTURE_VALIDATION, instance, "task-3"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM agentscope_runtime.agent_session", Integer.class)).isZero();
        assertThat(delegateCalls.get()).isEqualTo(1);
    }

    @Test
    void reviewerGetsNewSessionPerRound() {
        WorkflowInstance instance = reviewing();
        state.addRevision(PROJECT_ID, prd("PRD-v1.0"));
        executor.execute(payload(AgentTaskType.PRD_REVIEW, instance, "review-1"));

        instance.apply(WorkflowCommand.plain(
                WorkflowCommandType.REVIEW_FOUND_DEFECTS, ActorRole.SYSTEM, instance.version(), "cmd-defect", NOW, null),
                POLICY);
        executor.execute(payload(AgentTaskType.PRD_REVIEW, instance, "review-2"));

        assertThat(jdbcTemplate.queryForList(
                "SELECT session_id FROM agentscope_runtime.agent_session ORDER BY session_id", String.class))
                .hasSize(2)
                .allSatisfy(sessionId -> assertThat(sessionId).startsWith("reviewer-"));
    }

    @Test
    void duplicateDeliveryIsIdempotent() {
        WorkflowInstance instance = drafting();
        state.addRevision(PROJECT_ID, prd("PRD-v1.0"));
        AgentTaskPayload payload = payload(AgentTaskType.PRD_DRAFTING, instance, "task-4");

        executor.execute(payload);
        executor.execute(payload);

        AgentSession session = onlySession();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM agentscope_runtime.agent_context_entry WHERE session_id = ?",
                Integer.class, session.sessionId())).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM agentscope_runtime.agent_checkpoint WHERE session_id = ?",
                Integer.class, session.sessionId())).isEqualTo(1);
        assertThat(delegateCalls.get()).isEqualTo(2);
    }

    @Test
    void unknownWorkflowIsRejected() {
        AgentTaskPayload payload = AgentTaskPayload.of(
                AgentTaskType.PRD_DRAFTING, UUID.randomUUID(), PROJECT_ID, "prd-drafting", "task-5");

        assertThatThrownBy(() -> executor.execute(payload)).isInstanceOf(IllegalArgumentException.class);
    }

    private AgentSession onlySession() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT session_id, project_id, agent_role FROM agentscope_runtime.agent_session");
        assertThat(rows).hasSize(1);
        return sessions.requireProject((String) rows.get(0).get("session_id"), PROJECT_ID);
    }

    private AgentTaskPayload payload(AgentTaskType type, WorkflowInstance instance, String key) {
        return AgentTaskPayload.of(type, instance.id(), PROJECT_ID, "step-" + key, key);
    }

    private WorkflowInstance drafting() {
        WorkflowInstance instance = WorkflowInstance.start(
                PROJECT_ID, TEMPLATE_VERSION, ActorRole.SYSTEM, "start-" + UUID.randomUUID(), NOW);
        instance.apply(WorkflowCommand.plain(
                WorkflowCommandType.PROPOSE_BASELINE, ActorRole.SYSTEM, instance.version(), "propose", NOW, null), POLICY);
        instance.apply(new WorkflowCommand.ConfirmBaseline(
                ActorRole.PRODUCT_DECISION_MAKER, instance.version(), "confirm", NOW, null,
                "REQ-v1.0", FreezeReadiness.ready()), POLICY);
        state.addWorkflow(instance);
        return instance;
    }

    private WorkflowInstance reviewing() {
        WorkflowInstance instance = drafting();
        instance.apply(WorkflowCommand.plain(
                WorkflowCommandType.SUBMIT_PRD_DRAFT, ActorRole.SYSTEM, instance.version(), "submit", NOW, null), POLICY);
        instance.apply(WorkflowCommand.plain(
                WorkflowCommandType.STRUCTURE_VALIDATION_PASSED, ActorRole.SYSTEM, instance.version(), "passed", NOW, null),
                POLICY);
        return instance;
    }

    private static ArtifactRevision prd(String version) {
        return ArtifactRevision.create(
                ArtifactType.PRD,
                ArtifactVersion.parse(version),
                "# PRD",
                Map.of("requirementBaseline", "REQ-v1.0"),
                ArtifactAuthor.PRD_AUTHOR_AGENT,
                "测试",
                NOW);
    }
}
