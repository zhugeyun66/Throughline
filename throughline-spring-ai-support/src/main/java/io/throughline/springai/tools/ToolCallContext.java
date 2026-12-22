package io.throughline.springai.tools;

import io.throughline.workflow.ActorRole;
import java.util.Objects;

/**
 * 工具调用上下文：由接入层从已认证请求头解析，不接受工具参数覆盖。
 *
 * @param actorId     调用人身份
 * @param actorRole   调用人角色
 * @param projectId   项目范围
 * @param requestId   请求追踪编号
 */
public record ToolCallContext(String actorId, ActorRole actorRole, String projectId, String requestId) {

    public ToolCallContext {
        requireText(actorId, "actorId");
        Objects.requireNonNull(actorRole, "actorRole");
        if (actorRole == ActorRole.SYSTEM) {
            throw new IllegalArgumentException("SYSTEM 不能作为工具调用身份");
        }
        requireText(projectId, "projectId");
        requireText(requestId, "requestId");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
