package io.throughline.agentcontext;

import io.throughline.artifact.AgentRun;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 会话生命周期、上下文追加、检查点与恢复（技术方案 §9.4）。
 *
 * <p>不变量：
 * <ul>
 *   <li>上下文不得领先于正式产物：只有绑定到已提交产物版本的条目才属于安全上下文，
 *       其余条目在产物未提交时作废（{@link #invalidateOrphans}）。</li>
 *   <li>跨项目与跨角色访问一律拒绝：评审会话无法恢复作者、分析师或专家的会话。</li>
 *   <li>追加带幂等键与乐观锁版本：重试不重复写入，并发追加冲突被检测。</li>
 *   <li>检查点幂等：同一幂等键重复提交返回同一检查点。</li>
 * </ul>
 */
@Service
public class AgentSessionService {

    private final AgentSessionRepository sessions;
    private final ContextEntryRepository entries;
    private final SessionCheckpointRepository checkpoints;

    public AgentSessionService(
            AgentSessionRepository sessions,
            ContextEntryRepository entries,
            SessionCheckpointRepository checkpoints) {
        this.sessions = sessions;
        this.entries = entries;
        this.checkpoints = checkpoints;
    }

    /** 按会话复用规则创建或恢复会话。 */
    @Transactional
    public AgentSession openOrResume(
            SessionRequest request, String roleSpecVersion, Map<String, String> inputVersions, Instant now) {
        Objects.requireNonNull(request, "request");
        String sessionId = SessionPolicy.sessionId(request);
        Optional<AgentSession> existing = sessions.findById(sessionId);
        if (existing.isPresent()) {
            AgentSession session = existing.get();
            if (!session.projectId().equals(request.projectId())) {
                throw new CrossProjectAccessException(sessionId, session.projectId(), request.projectId());
            }
            if (session.role() != request.role()) {
                throw new SessionRoleViolationException(sessionId, session.role(), request.role());
            }
            if (session.status() == SessionStatus.ARCHIVED) {
                throw new SessionClosedException(sessionId, session.status());
            }
            return session;
        }
        sessions.insertIfAbsent(new AgentSession(
                sessionId,
                request.tenantId(),
                request.projectId(),
                request.workflowId(),
                request.role(),
                request.purpose(),
                roleSpecVersion,
                inputVersions,
                SessionStatus.OPEN,
                null,
                null,
                0,
                0,
                0,
                now,
                now,
                null,
                null));
        return sessions.findById(sessionId).orElseThrow(() -> new SessionNotFoundException(sessionId));
    }

    /** 校验项目与角色隔离后返回会话。 */
    @Transactional(readOnly = true)
    public AgentSession require(String sessionId, String projectId, AgentRun.Role role) {
        AgentSession session = requireProject(sessionId, projectId);
        if (session.role() != role) {
            throw new SessionRoleViolationException(sessionId, session.role(), role);
        }
        return session;
    }

    /** 只校验项目归属：AgentScope 状态存储层不带角色，角色隔离由上层会话编排保证。 */
    @Transactional(readOnly = true)
    public AgentSession requireProject(String sessionId, String projectId) {
        AgentSession session = sessions.findById(sessionId)
                .orElseThrow(() -> new SessionNotFoundException(sessionId));
        if (!session.projectId().equals(projectId)) {
            throw new CrossProjectAccessException(sessionId, session.projectId(), projectId);
        }
        if (session.status() == SessionStatus.ARCHIVED) {
            throw new SessionClosedException(sessionId, session.status());
        }
        return session;
    }

    /** 指定项目下的全部会话标识。 */
    @Transactional(readOnly = true)
    public java.util.Set<String> sessionIdsOf(String projectId) {
        return sessions.findByProject(projectId).stream()
                .map(AgentSession::sessionId)
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    /** 追加一条上下文；同一幂等键重复追加返回已有条目。 */
    @Transactional
    public ContextEntry append(
            String sessionId,
            String projectId,
            AgentRun.Role role,
            EntryType type,
            String payload,
            String idempotencyKey,
            Instant now) {
        AgentSession session = require(sessionId, projectId, role);
        if (session.status() != SessionStatus.OPEN) {
            throw new SessionClosedException(sessionId, session.status());
        }
        Optional<ContextEntry> existing = entries.findByIdempotencyKey(sessionId, idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }
        long sequence = sessions.nextSequence(sessionId, projectId, session.version(), now)
                .orElseThrow(() -> new ConcurrentAppendException(sessionId, session.version()));
        ContextEntry entry = ContextEntry.active(sessionId, sequence, type, payload, idempotencyKey, now);
        entries.insert(entry);
        return entry;
    }

    /** 记录检查点：当前已追加的末尾即安全恢复位置；同一幂等键幂等。 */
    @Transactional
    public SessionCheckpoint checkpoint(
            String sessionId,
            String projectId,
            AgentRun.Role role,
            Map<String, String> artifactVersions,
            String idempotencyKey,
            Instant now) {
        AgentSession session = require(sessionId, projectId, role);
        Optional<SessionCheckpoint> existing = checkpoints.findByIdempotencyKey(sessionId, idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }
        long checkpointSequence = session.checkpointSequence() + 1;
        SessionCheckpoint checkpoint = new SessionCheckpoint(
                sessionId, checkpointSequence, session.lastSequence(), null, artifactVersions, idempotencyKey, now);
        if (checkpoints.insertIfAbsent(checkpoint)) {
            sessions.advanceCheckpoint(sessionId, projectId, checkpointSequence, now);
        }
        return checkpoints.findByIdempotencyKey(sessionId, idempotencyKey)
                .orElseThrow(() -> new IllegalStateException("检查点写入失败：" + sessionId));
    }

    /** 把指定序号及之前的条目与正式产物版本绑定。 */
    @Transactional
    public int commitEntries(
            String sessionId, String projectId, AgentRun.Role role, long upToSequence, String artifactVersion) {
        require(sessionId, projectId, role);
        return entries.markCommitted(sessionId, upToSequence, artifactVersion);
    }

    /** 产物未提交时，把安全检查点之后的条目作废。 */
    @Transactional
    public int invalidateOrphans(String sessionId, String projectId, AgentRun.Role role) {
        require(sessionId, projectId, role);
        return entries.markOrphanedAfter(sessionId, safeSequence(sessionId));
    }

    /** 从最近一次安全检查点恢复上下文；孤立轮次不参与恢复。 */
    @Transactional(readOnly = true)
    public List<ContextEntry> restore(String sessionId, String projectId, AgentRun.Role role) {
        require(sessionId, projectId, role);
        return entries.findUpTo(sessionId, safeSequence(sessionId)).stream()
                .filter(entry -> entry.status() != EntryStatus.ORPHANED)
                .toList();
    }

    /** 最近一次检查点；没有检查点时返回空。 */
    @Transactional(readOnly = true)
    public Optional<SessionCheckpoint> latestCheckpoint(String sessionId, String projectId, AgentRun.Role role) {
        require(sessionId, projectId, role);
        return checkpoints.findLatest(sessionId);
    }

    /** 关闭会话：不再追加，仍可按检查点恢复。 */
    @Transactional
    public void close(String sessionId, String projectId, AgentRun.Role role, Instant now) {
        require(sessionId, projectId, role);
        sessions.updateStatus(sessionId, projectId, SessionStatus.CLOSED, now);
    }

    /** 归档会话：清理敏感内容，只保留条目序号、类型与时间等审计信息。 */
    @Transactional
    public void archive(String sessionId, String projectId, AgentRun.Role role, Instant now) {
        require(sessionId, projectId, role);
        entries.redactPayloads(sessionId);
        sessions.updateStatus(sessionId, projectId, SessionStatus.ARCHIVED, now);
    }

    /** 记录外部 Agent 侧会话标识与连接器类型。 */
    @Transactional
    public void bindExternalSession(
            String sessionId, String projectId, AgentRun.Role role, String externalSessionId, String connectorType, Instant now) {
        require(sessionId, projectId, role);
        sessions.bindExternalSession(sessionId, projectId, externalSessionId, connectorType, now);
    }

    private long safeSequence(String sessionId) {
        return checkpoints.findLatest(sessionId).map(SessionCheckpoint::safeSequence).orElse(0L);
    }
}
