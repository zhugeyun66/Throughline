package io.throughline.agentcontext;

import io.throughline.artifact.AgentRun;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Agent 会话元数据（技术方案 §9.4）。
 *
 * <p>每个会话绑定租户、项目、工作流、角色与会话目的；输入产物版本记录会话建立时的依据。
 * {@code version} 是乐观锁版本，用于检测并发追加冲突。
 *
 * @param sessionId          会话标识
 * @param tenantId           租户标识
 * @param projectId          项目标识
 * @param workflowId         工作流标识
 * @param role               Agent 角色
 * @param purpose            会话目的
 * @param roleSpecVersion    角色规范版本
 * @param inputVersions      会话建立时的输入产物版本
 * @param status             生命周期状态
 * @param externalSessionId  外部 Agent 侧会话标识
 * @param connectorType      连接器类型
 * @param lastSequence       已追加的最大条目序号
 * @param checkpointSequence 最近一次检查点序号
 * @param version            乐观锁版本
 * @param createdAt          创建时间
 * @param updatedAt          更新时间
 * @param closedAt           关闭时间
 * @param expiresAt          过期时间
 */
public record AgentSession(
        String sessionId,
        String tenantId,
        String projectId,
        UUID workflowId,
        AgentRun.Role role,
        String purpose,
        String roleSpecVersion,
        Map<String, String> inputVersions,
        SessionStatus status,
        String externalSessionId,
        String connectorType,
        long lastSequence,
        long checkpointSequence,
        long version,
        Instant createdAt,
        Instant updatedAt,
        Instant closedAt,
        Instant expiresAt) {

    public AgentSession {
        requireText(sessionId, "sessionId");
        requireText(tenantId, "tenantId");
        requireText(projectId, "projectId");
        Objects.requireNonNull(workflowId, "workflowId");
        Objects.requireNonNull(role, "role");
        requireText(purpose, "purpose");
        requireText(roleSpecVersion, "roleSpecVersion");
        inputVersions = inputVersions == null ? Map.of() : Map.copyOf(inputVersions);
        Objects.requireNonNull(status, "status");
        if (lastSequence < 0 || checkpointSequence < 0 || version < 0) {
            throw new IllegalArgumentException("序号与版本不能为负数");
        }
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
