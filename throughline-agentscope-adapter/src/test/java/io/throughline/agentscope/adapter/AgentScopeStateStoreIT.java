package io.throughline.agentscope.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agentscope.core.state.AgentStateStore;
import io.agentscope.core.state.VersionedState;
import io.throughline.agentcontext.AgentSession;
import io.throughline.agentcontext.AgentSessionService;
import io.throughline.agentcontext.CrossProjectAccessException;
import io.throughline.agentcontext.SessionClosedException;
import io.throughline.agentcontext.SessionNotFoundException;
import io.throughline.agentcontext.SessionRequest;
import io.throughline.artifact.AgentRun;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 官方 {@code PostgresAgentStateStore} 在平台运行期数据源上的接入验证（ADR-0001 运行期兼容性）。
 *
 * <p>同时验证项目作用域隔离：跨项目读写一律拒绝。
 */
class AgentScopeStateStoreIT extends AbstractAgentScopeIT {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final String PROJECT_ID = "project-1";
    private static final String OTHER_PROJECT_ID = "project-2";
    private static final UUID WORKFLOW_ID = UUID.randomUUID();

    @Autowired
    private AgentStateStore stateStore;

    @Autowired
    private AgentSessionService sessions;

    @Test
    void officialStorePersistsSingleAndListState() {
        String sessionId = open(PROJECT_ID, AgentRun.Role.PRD_AUTHOR, "REQ-v1.0--TPL-v1.0").sessionId();

        stateStore.save(PROJECT_ID, sessionId, "agent_state", new NoteState("v1"));
        stateStore.save(PROJECT_ID, sessionId, "memory_messages", List.of(new NoteState("m1"), new NoteState("m2")));

        assertThat(stateStore.get(PROJECT_ID, sessionId, "agent_state", NoteState.class))
                .get()
                .extracting(NoteState::note)
                .isEqualTo("v1");
        assertThat(stateStore.getList(PROJECT_ID, sessionId, "memory_messages", NoteState.class))
                .extracting(NoteState::note)
                .containsExactly("m1", "m2");
        assertThat(stateStore.exists(PROJECT_ID, sessionId)).isTrue();
    }

    @Test
    void versionedSaveDetectsConflicts() {
        String sessionId = open(PROJECT_ID, AgentRun.Role.PRD_AUTHOR, "REQ-v1.0--TPL-v1.0").sessionId();
        stateStore.save(PROJECT_ID, sessionId, "agent_state", new NoteState("v1"));

        assertThat(stateStore.supportsVersioning()).isTrue();
        VersionedState<NoteState> first = stateStore.getVersioned(PROJECT_ID, sessionId, "agent_state", NoteState.class);
        long updated = stateStore.saveIfVersion(PROJECT_ID, sessionId, "agent_state", new NoteState("v2"), first.version());

        assertThat(updated).isGreaterThan(first.version());
        assertThat(stateStore.saveIfVersion(PROJECT_ID, sessionId, "agent_state", new NoteState("v3"), first.version()))
                .isEqualTo(AgentStateStore.UNVERSIONED);
        assertThat(stateStore.get(PROJECT_ID, sessionId, "agent_state", NoteState.class))
                .get()
                .extracting(NoteState::note)
                .isEqualTo("v2");
    }

    @Test
    void crossProjectAccessIsRejected() {
        String sessionId = open(PROJECT_ID, AgentRun.Role.PRD_AUTHOR, "REQ-v1.0--TPL-v1.0").sessionId();

        assertThatThrownBy(() -> stateStore.get(OTHER_PROJECT_ID, sessionId, "agent_state", NoteState.class))
                .isInstanceOf(CrossProjectAccessException.class);
        assertThatThrownBy(() -> stateStore.save(OTHER_PROJECT_ID, sessionId, "agent_state", new NoteState("x")))
                .isInstanceOf(CrossProjectAccessException.class);
        assertThatThrownBy(() -> stateStore.listSessionIds(null))
                .isInstanceOf(CrossProjectAccessException.class);
    }

    @Test
    void sessionListingIsProjectScoped() {
        open(PROJECT_ID, AgentRun.Role.PRD_AUTHOR, "REQ-v1.0--TPL-v1.0");
        open(PROJECT_ID, AgentRun.Role.PRD_REVIEWER, "PRD-v1.0--round-1");
        open(OTHER_PROJECT_ID, AgentRun.Role.PRD_AUTHOR, "REQ-v1.0--TPL-v1.0");

        assertThat(stateStore.listSessionIds(PROJECT_ID)).hasSize(2);
        assertThat(stateStore.listSessionIds(OTHER_PROJECT_ID)).hasSize(1);
    }

    @Test
    void unknownAndArchivedSessionsAreRejected() {
        assertThatThrownBy(() -> stateStore.get(
                        PROJECT_ID, "author-project-1-" + WORKFLOW_ID + "-missing", "agent_state", NoteState.class))
                .isInstanceOf(SessionNotFoundException.class);

        AgentSession session = open(PROJECT_ID, AgentRun.Role.PRODUCT_EXPERT, "topic-1");
        sessions.archive(session.sessionId(), PROJECT_ID, AgentRun.Role.PRODUCT_EXPERT, NOW);

        assertThatThrownBy(() -> stateStore.get(PROJECT_ID, session.sessionId(), "agent_state", NoteState.class))
                .isInstanceOf(SessionClosedException.class);
    }

    private AgentSession open(String projectId, AgentRun.Role role, String binding) {
        return sessions.openOrResume(
                new SessionRequest("default", projectId, WORKFLOW_ID, role, "适配层验收", binding),
                "role-spec/1.0.0",
                Map.of(),
                NOW);
    }
}
