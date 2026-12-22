package io.throughline.agentcontext;

import io.throughline.artifact.AgentRun;
import java.util.Objects;
import java.util.UUID;

/**
 * 会话请求：决定会话身份与复用边界（技术方案 §9.4 会话边界）。
 *
 * @param tenantId  租户标识
 * @param projectId 项目标识
 * @param workflowId 工作流标识
 * @param role      Agent 角色
 * @param purpose   会话目的
 * @param binding   复用绑定键，取值规则见 {@link SessionPolicy}
 */
public record SessionRequest(
        String tenantId,
        String projectId,
        UUID workflowId,
        AgentRun.Role role,
        String purpose,
        String binding) {

    public SessionRequest {
        requireText(tenantId, "tenantId");
        requireText(projectId, "projectId");
        Objects.requireNonNull(workflowId, "workflowId");
        Objects.requireNonNull(role, "role");
        requireText(purpose, "purpose");
        requireText(binding, "binding");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
