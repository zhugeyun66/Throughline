package io.throughline.agentscope.adapter;

import io.agentscope.core.state.AgentStateStore;
import io.agentscope.core.state.State;
import io.agentscope.core.state.VersionedState;
import io.throughline.agentcontext.AgentSessionService;
import io.throughline.agentcontext.CrossProjectAccessException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 项目作用域的 AgentScope 状态存储（技术方案 §9.4 存储隔离）。
 *
 * <p>官方 {@code AgentStateStore} 以 {@code userId + sessionId} 作为命名空间。这里把 {@code userId}
 * 约定为项目标识，并在每次读写前用平台会话注册表校验归属：跨项目读取一律拒绝，
 * 归档会话不可读写。项目内的角色隔离由会话编排层保证（评审会话不继承作者上下文）。
 */
public final class ProjectScopedAgentStateStore implements AgentStateStore {

    private final AgentStateStore delegate;
    private final AgentSessionService sessions;

    public ProjectScopedAgentStateStore(AgentStateStore delegate, AgentSessionService sessions) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.sessions = Objects.requireNonNull(sessions, "sessions");
    }

    @Override
    public void save(String userId, String sessionId, String key, State value) {
        verify(userId, sessionId);
        delegate.save(userId, sessionId, key, value);
    }

    @Override
    public void save(String userId, String sessionId, String key, List<? extends State> values) {
        verify(userId, sessionId);
        delegate.save(userId, sessionId, key, values);
    }

    @Override
    public boolean supportsVersioning() {
        return delegate.supportsVersioning();
    }

    @Override
    public <T extends State> VersionedState<T> getVersioned(
            String userId, String sessionId, String key, Class<T> type) {
        verify(userId, sessionId);
        return delegate.getVersioned(userId, sessionId, key, type);
    }

    @Override
    public long saveIfVersion(String userId, String sessionId, String key, State value, long expectedVersion) {
        verify(userId, sessionId);
        return delegate.saveIfVersion(userId, sessionId, key, value, expectedVersion);
    }

    @Override
    public <T extends State> Optional<T> get(String userId, String sessionId, String key, Class<T> type) {
        verify(userId, sessionId);
        return delegate.get(userId, sessionId, key, type);
    }

    @Override
    public <T extends State> List<T> getList(String userId, String sessionId, String key, Class<T> itemType) {
        verify(userId, sessionId);
        return delegate.getList(userId, sessionId, key, itemType);
    }

    @Override
    public boolean exists(String userId, String sessionId) {
        verify(userId, sessionId);
        return delegate.exists(userId, sessionId);
    }

    @Override
    public void delete(String userId, String sessionId) {
        verify(userId, sessionId);
        delegate.delete(userId, sessionId);
    }

    @Override
    public void delete(String userId, String sessionId, String key) {
        verify(userId, sessionId);
        delegate.delete(userId, sessionId, key);
    }

    /** 只列出该项目自己的会话，不透传底层跨命名空间视图。 */
    @Override
    public Set<String> listSessionIds(String userId) {
        requireProject(userId);
        return sessions.sessionIdsOf(userId);
    }

    @Override
    public void close() {
        delegate.close();
    }

    private void verify(String userId, String sessionId) {
        requireProject(userId);
        sessions.requireProject(sessionId, userId);
    }

    private static void requireProject(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new CrossProjectAccessException("<unknown>", "<unknown>", "<anonymous>");
        }
    }
}
