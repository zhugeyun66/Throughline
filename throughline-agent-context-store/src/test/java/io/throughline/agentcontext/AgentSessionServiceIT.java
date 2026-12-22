package io.throughline.agentcontext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.artifact.AgentRun;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * 会话、上下文、检查点与隔离的验收（技术方案 §9.4、开发计划 M6）。
 */
class AgentSessionServiceIT extends AbstractAgentContextIT {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final String PROJECT_ID = "project-1";
    private static final String OTHER_PROJECT_ID = "project-2";
    private static final String TENANT_ID = "tenant-1";
    private static final UUID WORKFLOW_ID = UUID.randomUUID();
    private static final String ROLE_SPEC = "role-spec/1.0.0";

    @Test
    void analystSessionIsReusedAcrossClarificationRounds() {
        SessionRequest request = request(AgentRun.Role.REQUIREMENT_ANALYST, "clarify");

        AgentSession first = service.openOrResume(request, ROLE_SPEC, Map.of(), NOW);
        service.append(first.sessionId(), PROJECT_ID, AgentRun.Role.REQUIREMENT_ANALYST,
                EntryType.USER_MESSAGE, "{\"text\":\"第一轮\"}", "round-1", NOW);
        AgentSession second = service.openOrResume(request, ROLE_SPEC, Map.of(), NOW.plusSeconds(60));

        assertThat(second.sessionId()).isEqualTo(first.sessionId());
        assertThat(second.lastSequence()).isEqualTo(1);

        AgentSession restarted = service.openOrResume(
                request(AgentRun.Role.REQUIREMENT_ANALYST, "clarify-restart"), ROLE_SPEC, Map.of(), NOW.plusSeconds(120));
        assertThat(restarted.sessionId()).isNotEqualTo(first.sessionId());
    }

    @Test
    void appendIsIdempotentByKey() {
        AgentSession session = open(AgentRun.Role.PRD_AUTHOR, "REQ-v1.0--TPL-v1.0");

        ContextEntry first = service.append(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                EntryType.AGENT_OUTPUT, "{\"text\":\"草稿\"}", "draft-1", NOW);
        ContextEntry replay = service.append(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                EntryType.AGENT_OUTPUT, "{\"text\":\"草稿\"}", "draft-1", NOW.plusSeconds(30));

        assertThat(replay.sequence()).isEqualTo(first.sequence());
        assertThat(service.require(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR).lastSequence())
                .isEqualTo(1);
    }

    @Test
    void concurrentAppendWithSameVersionIsDetected() throws Exception {
        AgentSession session = open(AgentRun.Role.PRD_AUTHOR, "REQ-v1.0--TPL-v1.0");
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<String> first = concurrentAppend(session.sessionId(), "entry-a", barrier);
            Callable<String> second = concurrentAppend(session.sessionId(), "entry-b", barrier);
            List<Future<String>> futures = List.of(pool.submit(first), pool.submit(second));

            assertThat(List.of(futures.get(0).get(20, TimeUnit.SECONDS), futures.get(1).get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("ok", "conflict");
        } finally {
            pool.shutdownNow();
        }
        assertThat(service.require(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR).lastSequence())
                .isEqualTo(1);
    }

    @Test
    void checkpointIsIdempotentAndRestoresFromSafePosition() {
        AgentSession session = open(AgentRun.Role.PRD_AUTHOR, "REQ-v1.0--TPL-v1.0");
        service.append(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                EntryType.AGENT_OUTPUT, "{\"text\":\"第一版\"}", "turn-1", NOW);
        service.append(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                EntryType.ARTIFACT_REFERENCE, "{\"prd\":\"PRD-v1.0\"}", "turn-2", NOW);

        SessionCheckpoint checkpoint = service.checkpoint(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                Map.of("prd", "PRD-v1.0"), "checkpoint-1", NOW);
        SessionCheckpoint replay = service.checkpoint(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                Map.of("prd", "PRD-v1.0"), "checkpoint-1", NOW.plusSeconds(30));

        assertThat(replay.checkpointSequence()).isEqualTo(checkpoint.checkpointSequence());
        assertThat(checkpoint.safeSequence()).isEqualTo(2);
        assertThat(service.latestCheckpoint(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR))
                .get()
                .satisfies(latest -> assertThat(latest.checkpointSequence()).isEqualTo(1));
        assertThat(service.restore(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR))
                .extracting(ContextEntry::sequence)
                .containsExactly(1L, 2L);
    }

    @Test
    void orphanTurnsAreInvalidatedWhenArtifactIsNotCommitted() {
        AgentSession session = open(AgentRun.Role.PRD_AUTHOR, "REQ-v1.0--TPL-v1.0");
        service.append(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                EntryType.AGENT_OUTPUT, "{\"text\":\"已提交\"}", "turn-1", NOW);
        service.commitEntries(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR, 1, "PRD-v1.0");
        service.checkpoint(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                Map.of("prd", "PRD-v1.0"), "checkpoint-1", NOW);

        service.append(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                EntryType.AGENT_OUTPUT, "{\"text\":\"未提交的轮次\"}", "turn-2", NOW);
        service.append(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                EntryType.TOOL_CALL, "{\"tool\":\"render\"}", "turn-3", NOW);
        int invalidated = service.invalidateOrphans(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR);

        assertThat(invalidated).isEqualTo(2);
        assertThat(service.restore(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR))
                .extracting(ContextEntry::sequence)
                .containsExactly(1L);
        assertThat(entryStatuses(session.sessionId())).containsEntry(2L, "ORPHANED").containsEntry(3L, "ORPHANED");
    }

    @Test
    void reviewerCannotRestoreAuthorAnalystOrExpertSessions() {
        AgentSession author = open(AgentRun.Role.PRD_AUTHOR, "REQ-v1.0--TPL-v1.0");
        AgentSession analyst = open(AgentRun.Role.REQUIREMENT_ANALYST, "clarify");
        AgentSession expert = open(AgentRun.Role.PRODUCT_EXPERT, "topic-1");

        for (AgentSession session : List.of(author, analyst, expert)) {
            assertThatThrownBy(() -> service.restore(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_REVIEWER))
                    .isInstanceOf(SessionRoleViolationException.class);
            assertThatThrownBy(() -> service.append(session.sessionId(), PROJECT_ID, AgentRun.Role.PRD_REVIEWER,
                            EntryType.AGENT_OUTPUT, "{}", "x", NOW))
                    .isInstanceOf(SessionRoleViolationException.class);
        }
    }

    @Test
    void crossProjectAccessIsRejected() {
        AgentSession session = open(AgentRun.Role.PRD_AUTHOR, "REQ-v1.0--TPL-v1.0");

        assertThatThrownBy(() -> service.require(session.sessionId(), OTHER_PROJECT_ID, AgentRun.Role.PRD_AUTHOR))
                .isInstanceOf(CrossProjectAccessException.class);
        assertThatThrownBy(() -> service.restore(session.sessionId(), OTHER_PROJECT_ID, AgentRun.Role.PRD_AUTHOR))
                .isInstanceOf(CrossProjectAccessException.class);
        assertThatThrownBy(() -> service.append(session.sessionId(), OTHER_PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                        EntryType.AGENT_OUTPUT, "{}", "x", NOW))
                .isInstanceOf(CrossProjectAccessException.class);
    }

    @Test
    void closedSessionRejectsAppendAndArchivedSessionIsRedacted() {
        AgentSession session = open(AgentRun.Role.PRODUCT_EXPERT, "topic-1");
        service.append(session.sessionId(), PROJECT_ID, AgentRun.Role.PRODUCT_EXPERT,
                EntryType.AGENT_OUTPUT, "{\"advice\":\"敏感建议\"}", "turn-1", NOW);
        service.close(session.sessionId(), PROJECT_ID, AgentRun.Role.PRODUCT_EXPERT, NOW);

        assertThatThrownBy(() -> service.append(session.sessionId(), PROJECT_ID, AgentRun.Role.PRODUCT_EXPERT,
                        EntryType.AGENT_OUTPUT, "{}", "turn-2", NOW))
                .isInstanceOf(SessionClosedException.class);

        service.archive(session.sessionId(), PROJECT_ID, AgentRun.Role.PRODUCT_EXPERT, NOW.plusSeconds(60));

        assertThatThrownBy(() -> service.restore(session.sessionId(), PROJECT_ID, AgentRun.Role.PRODUCT_EXPERT))
                .isInstanceOf(SessionClosedException.class);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT payload FROM agentscope_runtime.agent_context_entry WHERE session_id = ?",
                String.class, session.sessionId())).isEqualTo(ContextEntryRepository.REDACTED_PAYLOAD);
    }

    @Test
    void unknownSessionIsReported() {
        assertThatThrownBy(() -> service.require("analyst-project-1-" + WORKFLOW_ID + "-missing", PROJECT_ID,
                        AgentRun.Role.REQUIREMENT_ANALYST))
                .isInstanceOf(SessionNotFoundException.class);
    }

    private Callable<String> concurrentAppend(String sessionId, String key, CyclicBarrier barrier) {
        return () -> {
            barrier.await(5, TimeUnit.SECONDS);
            try {
                service.append(sessionId, PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                        EntryType.AGENT_OUTPUT, "{\"key\":\"" + key + "\"}", key, NOW);
                return "ok";
            } catch (ConcurrentAppendException e) {
                return "conflict";
            }
        };
    }

    private Map<Long, String> entryStatuses(String sessionId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT sequence, status FROM agentscope_runtime.agent_context_entry WHERE session_id = ?", sessionId);
        Map<Long, String> statuses = new java.util.LinkedHashMap<>();
        rows.forEach(row -> statuses.put(((Number) row.get("sequence")).longValue(), (String) row.get("status")));
        return statuses;
    }

    private AgentSession open(AgentRun.Role role, String binding) {
        return service.openOrResume(request(role, binding), ROLE_SPEC, Map.of(), NOW);
    }

    private static SessionRequest request(AgentRun.Role role, String binding) {
        return new SessionRequest(TENANT_ID, PROJECT_ID, WORKFLOW_ID, role, "M6 验收", binding);
    }
}
