package io.throughline.agentcontext;

/**
 * 并发追加冲突：两个 Worker 基于同一乐观锁版本追加上下文（技术方案 §9.4）。
 */
public final class ConcurrentAppendException extends RuntimeException {

    private final String sessionId;
    private final long expectedVersion;

    public ConcurrentAppendException(String sessionId, long expectedVersion) {
        super("会话 " + sessionId + " 发生并发追加冲突，期望版本 " + expectedVersion);
        this.sessionId = sessionId;
        this.expectedVersion = expectedVersion;
    }

    public String sessionId() {
        return sessionId;
    }

    public long expectedVersion() {
        return expectedVersion;
    }
}
