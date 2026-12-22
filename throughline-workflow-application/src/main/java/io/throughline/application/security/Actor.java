package io.throughline.application.security;

import io.throughline.workflow.ActorRole;
import java.util.Objects;

/**
 * 命令发起人：身份标识 + 角色（技术方案 §15）。
 *
 * <p>M7 的权限骨架把身份来源留给接入层（SSO / OIDC 在生产化阶段接入），
 * 应用层只关心「谁」以「什么角色」发起动作。
 *
 * @param actorId 身份标识
 * @param role    角色
 */
public record Actor(String actorId, ActorRole role) {

    public Actor {
        if (actorId == null || actorId.isBlank()) {
            throw new IllegalArgumentException("actorId 不能为空");
        }
        Objects.requireNonNull(role, "role");
        if (role == ActorRole.SYSTEM) {
            throw new IllegalArgumentException("用户命令不能以 SYSTEM 身份发起");
        }
    }
}
