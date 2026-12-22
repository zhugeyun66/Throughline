package io.throughline.agentcontext;

/**
 * 跨项目读取或写入被拒绝（技术方案 §9.4 存储隔离）。
 */
public final class CrossProjectAccessException extends RuntimeException {

    private final String sessionId;
    private final String ownerProjectId;
    private final String requestedProjectId;

    public CrossProjectAccessException(String sessionId, String ownerProjectId, String requestedProjectId) {
        super("禁止跨项目访问会话 " + sessionId + "：归属项目 " + ownerProjectId + "，请求项目 " + requestedProjectId);
        this.sessionId = sessionId;
        this.ownerProjectId = ownerProjectId;
        this.requestedProjectId = requestedProjectId;
    }

    public String sessionId() {
        return sessionId;
    }

    public String ownerProjectId() {
        return ownerProjectId;
    }

    public String requestedProjectId() {
        return requestedProjectId;
    }
}
