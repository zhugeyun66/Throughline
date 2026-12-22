package io.throughline.agentcontext;

import static org.assertj.core.api.Assertions.assertThat;

import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ContentHash;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * M11 上下文归档与保留：超期关闭/过期会话归档脱敏，活跃会话保持不变，批量归档幂等。
 */
class AgentContextRetentionIT extends AbstractAgentContextIT {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final String PROJECT_ID = "project-1";
    private static final String ROLE_SPEC = "role-spec/1.0.0";

    @Autowired
    private AgentContextRetentionService retention;

    @Test
    void archivesExpiredSessionsAndRedactsPayloadsWithoutTouchingActiveOnes() {
        AgentSession closedOld = open("closed-old");
        service.append(closedOld.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                EntryType.AGENT_OUTPUT, "{\"text\":\"敏感旧内容\"}", "turn-1", NOW.minus(Duration.ofDays(45)));
        service.close(closedOld.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR, NOW.minus(Duration.ofDays(40)));

        AgentSession closedRecent = open("closed-recent");
        service.append(closedRecent.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                EntryType.AGENT_OUTPUT, "{\"text\":\"保留内容\"}", "turn-1", NOW.minus(Duration.ofDays(2)));
        service.close(closedRecent.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR, NOW.minus(Duration.ofDays(1)));

        AgentSession expiredOpen = open("expired-open");
        service.append(expiredOpen.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR,
                EntryType.AGENT_OUTPUT, "{\"text\":\"过期内容\"}", "turn-1", NOW.minus(Duration.ofDays(3)));
        jdbcTemplate.update(
                "UPDATE agentscope_runtime.agent_session SET expires_at = ? WHERE session_id = ?",
                java.sql.Timestamp.from(NOW.minus(Duration.ofDays(1))), expiredOpen.sessionId());

        AgentSession active = open("active");

        int archived = retention.archiveDue(NOW);

        assertThat(archived).isEqualTo(2);
        assertThat(status(closedOld.sessionId())).isEqualTo(SessionStatus.ARCHIVED);
        assertThat(status(expiredOpen.sessionId())).isEqualTo(SessionStatus.ARCHIVED);
        assertThat(status(closedRecent.sessionId())).isEqualTo(SessionStatus.CLOSED);
        assertThat(status(active.sessionId())).isEqualTo(SessionStatus.OPEN);

        String redactedPayload = jdbcTemplate.queryForObject(
                "SELECT payload FROM agentscope_runtime.agent_context_entry WHERE session_id = ?",
                String.class, closedOld.sessionId());
        assertThat(redactedPayload).isEqualTo("{\"archived\":true}");
        String redactedHash = jdbcTemplate.queryForObject(
                "SELECT content_hash FROM agentscope_runtime.agent_context_entry WHERE session_id = ?",
                String.class, closedOld.sessionId());
        assertThat(redactedHash.trim()).isEqualTo(ContentHash.of(redactedPayload).hex());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT payload FROM agentscope_runtime.agent_context_entry WHERE session_id = ?",
                String.class, closedRecent.sessionId())).contains("保留内容");
        // 审计信息（序号、类型、时间）保留，不删除记录
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM agentscope_runtime.agent_context_entry WHERE session_id = ?",
                Integer.class, closedOld.sessionId())).isEqualTo(1);

        // 已归档会话不可恢复或追加
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.restore(
                        closedOld.sessionId(), PROJECT_ID, AgentRun.Role.PRD_AUTHOR))
                .isInstanceOf(SessionClosedException.class);

        // 重复执行幂等
        assertThat(retention.archiveDue(NOW)).isZero();
    }

    private AgentSession open(String purpose) {
        return service.openOrResume(
                new SessionRequest(PROJECT_ID, PROJECT_ID, UUID.randomUUID(), AgentRun.Role.PRD_AUTHOR, purpose,
                        "REQ-v1.0--TPL-v1.0"),
                ROLE_SPEC, java.util.Map.of(), NOW.minus(Duration.ofDays(50)));
    }

    private SessionStatus status(String sessionId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM agentscope_runtime.agent_session WHERE session_id = ?",
                String.class, sessionId).transform(SessionStatus::valueOf);
    }
}
