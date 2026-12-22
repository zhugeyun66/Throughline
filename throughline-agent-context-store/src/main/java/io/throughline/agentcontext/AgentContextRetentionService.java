package io.throughline.agentcontext;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 上下文保留与归档：对超过保留期的已关闭会话以及已过期的会话执行归档。
 *
 * <p>归档时把上下文条目载荷替换为占位摘要（保留序号、类型、哈希与时间等审计信息），
 * 会话状态置为 {@link SessionStatus#ARCHIVED}，后续不可读写、不可恢复。
 */
@Service
public class AgentContextRetentionService {

    private final AgentSessionRepository sessions;
    private final ContextEntryRepository entries;
    private final AgentContextRetentionProperties properties;

    public AgentContextRetentionService(
            AgentSessionRepository sessions,
            ContextEntryRepository entries,
            AgentContextRetentionProperties properties) {
        this.sessions = Objects.requireNonNull(sessions, "sessions");
        this.entries = Objects.requireNonNull(entries, "entries");
        this.properties = Objects.requireNonNull(properties, "properties");
    }

    /**
     * 归档到期会话。
     *
     * @return 本次归档的会话数量
     */
    @Transactional
    public int archiveDue(Instant now) {
        Objects.requireNonNull(now, "now");
        Instant closedBefore = now.minus(Duration.ofDays(properties.retentionDays()));
        List<AgentSession> candidates =
                sessions.findArchivable(closedBefore, now, properties.batchSize());
        for (AgentSession session : candidates) {
            entries.redactPayloads(session.sessionId());
            sessions.updateStatus(session.sessionId(), session.projectId(), SessionStatus.ARCHIVED, now);
        }
        return candidates.size();
    }
}
