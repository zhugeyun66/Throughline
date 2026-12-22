package io.throughline.application.security;

import io.throughline.workflow.ActorRole;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 高权限动作审计记录（技术方案 §15）。
 *
 * <p>记录谁在何时基于哪个版本做出了什么决定，不保存完整业务正文。
 *
 * @param projectId       项目标识
 * @param workflowId      工作流标识
 * @param action          动作编码
 * @param actorId         发起人
 * @param actorRole       发起角色
 * @param resourceVersion 命令基于的资源版本
 * @param idempotencyKey  命令幂等键
 * @param occurredAt      发生时间
 */
public record AuditEntry(
        String projectId,
        UUID workflowId,
        String action,
        String actorId,
        ActorRole actorRole,
        String resourceVersion,
        String idempotencyKey,
        Instant occurredAt) {

    public AuditEntry {
        requireText(projectId, "projectId");
        Objects.requireNonNull(workflowId, "workflowId");
        requireText(action, "action");
        requireText(actorId, "actorId");
        Objects.requireNonNull(actorRole, "actorRole");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
