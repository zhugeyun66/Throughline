package io.throughline.workflow;

import java.util.UUID;

/**
 * 命令携带的期望版本与实例当前版本不一致（乐观锁冲突）。
 */
public final class VersionConflictException extends WorkflowException {

    private final long currentVersion;
    private final long expectedVersion;

    public VersionConflictException(UUID workflowId, long currentVersion, long expectedVersion) {
        super(workflowId, "工作流版本冲突：当前版本 " + currentVersion + "，命令期望版本 " + expectedVersion);
        this.currentVersion = currentVersion;
        this.expectedVersion = expectedVersion;
    }

    public long currentVersion() {
        return currentVersion;
    }

    public long expectedVersion() {
        return expectedVersion;
    }
}