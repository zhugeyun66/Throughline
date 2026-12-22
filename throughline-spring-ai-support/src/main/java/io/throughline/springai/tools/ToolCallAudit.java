package io.throughline.springai.tools;

import io.throughline.workflow.ActorRole;
import java.time.Instant;
import java.util.Objects;

/**
 * 一次工具调用审计记录（技术方案 §10.3、§15）。
 */
public record ToolCallAudit(
        String actorId,
        ActorRole actorRole,
        String projectId,
        String toolName,
        String argumentsDigest,
        String outcome,
        String errorCode,
        long latencyMs,
        Instant calledAt) {

    public ToolCallAudit {
        requireText(actorId, "actorId");
        Objects.requireNonNull(actorRole, "actorRole");
        requireText(projectId, "projectId");
        requireText(toolName, "toolName");
        requireText(argumentsDigest, "argumentsDigest");
        requireText(outcome, "outcome");
        if (latencyMs < 0) {
            throw new IllegalArgumentException("latencyMs 不能为负数");
        }
        Objects.requireNonNull(calledAt, "calledAt");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
