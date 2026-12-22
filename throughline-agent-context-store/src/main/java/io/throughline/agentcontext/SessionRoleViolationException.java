package io.throughline.agentcontext;

import io.throughline.artifact.AgentRun;

/**
 * 角色隔离被破坏：例如评审会话试图恢复作者、分析师或专家的会话（技术方案 §2.6、§9.4）。
 */
public final class SessionRoleViolationException extends RuntimeException {

    private final String sessionId;
    private final AgentRun.Role ownerRole;
    private final AgentRun.Role requestedRole;

    public SessionRoleViolationException(String sessionId, AgentRun.Role ownerRole, AgentRun.Role requestedRole) {
        super("禁止以 " + requestedRole + " 身份访问会话 " + sessionId + "：该会话属于 " + ownerRole);
        this.sessionId = sessionId;
        this.ownerRole = ownerRole;
        this.requestedRole = requestedRole;
    }

    public String sessionId() {
        return sessionId;
    }

    public AgentRun.Role ownerRole() {
        return ownerRole;
    }

    public AgentRun.Role requestedRole() {
        return requestedRole;
    }
}
