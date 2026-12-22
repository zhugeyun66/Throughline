package io.throughline.application.security;

import io.throughline.workflow.ActorRole;

/**
 * 项目权限端口（技术方案 §14.1、§15）。
 *
 * <p>命令用例在改变任何状态之前校验项目权限；实现由接入层提供（M7 提供基于配置的骨架实现，
 * 生产化阶段对接企业 SSO / OIDC）。
 */
@FunctionalInterface
public interface ProjectPermissionChecker {

    /**
     * 校验身份在项目内具备允许角色之一。
     *
     * @throws PermissionDeniedException 权限不足
     */
    void requireRole(String projectId, String actorId, ActorRole... allowedRoles);
}
