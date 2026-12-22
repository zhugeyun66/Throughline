package io.throughline.external;

import io.throughline.artifact.AgentRun;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * 半自动交接包：没有稳定接口时，平台导出标准输入包，由人工在外部完成交互后导入结果
 * （技术方案 §11.3）。
 *
 * @param packageId      交接包编号
 * @param connectorId    连接器标识
 * @param projectId      项目标识
 * @param workflowId     工作流标识
 * @param role           Agent 角色
 * @param taskId         任务编号
 * @param idempotencyKey 幂等键
 * @param inputDigest    输入包 sha256，用于导入时核对输入未被替换
 * @param inputPackage   输入包（JSON）
 * @param instructions   人工操作说明
 * @param exportedAt     导出时间
 */
public record HandoffPackage(
        String packageId,
        String connectorId,
        String projectId,
        UUID workflowId,
        AgentRun.Role role,
        String taskId,
        String idempotencyKey,
        String inputDigest,
        String inputPackage,
        String instructions,
        Instant exportedAt) {

    public HandoffPackage {
        requireText(packageId, "packageId");
        requireText(connectorId, "connectorId");
        requireText(projectId, "projectId");
        Objects.requireNonNull(workflowId, "workflowId");
        Objects.requireNonNull(role, "role");
        requireText(taskId, "taskId");
        requireText(idempotencyKey, "idempotencyKey");
        requireText(inputDigest, "inputDigest");
        requireText(inputPackage, "inputPackage");
        Objects.requireNonNull(exportedAt, "exportedAt");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
