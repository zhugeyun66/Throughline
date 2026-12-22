package io.throughline.application.agent;

import io.throughline.artifact.AgentRun;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 一次 Agent 调用的任务描述（技术方案 §11.1）。
 *
 * <p>输入带任务编号、角色、产物版本和超时；幂等键用于去重与运行记录串联。
 * Agent 只接收任务与最小必要输入包，不接收整个聊天记录。
 *
 * @param taskId           任务编号
 * @param role             Agent 角色
 * @param roleSpecVersion  角色规范版本
 * @param workflowId       所属工作流
 * @param projectId        所属项目
 * @param inputVersions    输入产物版本引用
 * @param timeout          本次调用超时
 * @param idempotencyKey   运行幂等键
 * @param attempt          当前步骤内的第几次尝试（从 1 开始）
 */
public record AgentTask(
        String taskId,
        AgentRun.Role role,
        String roleSpecVersion,
        UUID workflowId,
        String projectId,
        Map<String, String> inputVersions,
        Duration timeout,
        String idempotencyKey,
        int attempt) {

    public AgentTask {
        requireText(taskId, "taskId");
        Objects.requireNonNull(role, "role");
        requireText(roleSpecVersion, "roleSpecVersion");
        Objects.requireNonNull(workflowId, "workflowId");
        requireText(projectId, "projectId");
        inputVersions = inputVersions == null ? Map.of() : Map.copyOf(inputVersions);
        Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("timeout 必须为正数");
        }
        requireText(idempotencyKey, "idempotencyKey");
        if (attempt < 1) {
            throw new IllegalArgumentException("attempt 必须 >= 1");
        }
    }

    /** 下一次尝试：任务不变，尝试序号加一。 */
    public AgentTask nextAttempt() {
        return new AgentTask(
                taskId, role, roleSpecVersion, workflowId, projectId, inputVersions, timeout, idempotencyKey, attempt + 1);
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
