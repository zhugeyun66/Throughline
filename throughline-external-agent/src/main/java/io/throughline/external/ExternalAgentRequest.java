package io.throughline.external;

import io.throughline.artifact.AgentRun;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 一次外部 Agent 调用请求（技术方案 §11.1）。
 *
 * <p>输入带任务编号、角色、项目与工作流归属、幂等键和超时；
 * 只携带最小必要输入包，不携带数据库凭据或内部状态。
 *
 * @param connectorId    连接器标识
 * @param projectId      项目标识
 * @param workflowId     工作流标识
 * @param role           Agent 角色
 * @param taskId         任务编号
 * @param idempotencyKey 幂等键
 * @param timeout        本次调用超时
 * @param inputPackage   最小必要输入包（JSON）
 * @param runConfig      运行配置，例如运行配置档案与评审隔离标记
 */
public record ExternalAgentRequest(
        String connectorId,
        String projectId,
        UUID workflowId,
        AgentRun.Role role,
        String taskId,
        String idempotencyKey,
        Duration timeout,
        String inputPackage,
        Map<String, String> runConfig) {

    public ExternalAgentRequest {
        requireText(connectorId, "connectorId");
        requireText(projectId, "projectId");
        Objects.requireNonNull(workflowId, "workflowId");
        Objects.requireNonNull(role, "role");
        requireText(taskId, "taskId");
        requireText(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("timeout 必须为正数");
        }
        requireText(inputPackage, "inputPackage");
        runConfig = runConfig == null ? Map.of() : Map.copyOf(runConfig);
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
