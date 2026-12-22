package io.throughline.application.security;

/**
 * 权限不足：命令被拒绝，状态不变（技术方案 §14.1、§15）。
 */
public final class PermissionDeniedException extends RuntimeException {

    private final String projectId;
    private final String actorId;
    private final String requiredRoles;

    public PermissionDeniedException(String projectId, String actorId, String requiredRoles) {
        super("项目 " + projectId + " 中身份 " + actorId + " 缺少所需角色：" + requiredRoles);
        this.projectId = projectId;
        this.actorId = actorId;
        this.requiredRoles = requiredRoles;
    }

    public String projectId() {
        return projectId;
    }

    public String actorId() {
        return actorId;
    }

    public String requiredRoles() {
        return requiredRoles;
    }
}
